package com.obdautopro.ai.data.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.permissions.PermissionManager
import com.obdautopro.ai.utils.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

internal interface ClassicStreamTransport {
    val inputStream: InputStream
    val outputStream: OutputStream
    val isConnected: Boolean
    fun close()
}

internal fun interface ClassicStreamConnector {
    suspend fun open(): Result<ClassicStreamTransport>
}

class BluetoothClassicConnection private constructor(
    private val dispatchers: DispatcherProvider,
    private val connectTimeoutMs: Long,
    private val connector: ClassicStreamConnector
) : ObdConnection {

    constructor(
        context: Context,
        deviceAddress: String,
        dispatchers: DispatcherProvider,
        connectTimeoutMs: Long = 8000L
    ) : this(
        dispatchers = dispatchers,
        connectTimeoutMs = connectTimeoutMs,
        connector = AndroidBluetoothConnector(
            context = context,
            deviceAddress = deviceAddress,
            connectTimeoutMs = connectTimeoutMs
        )
    )

    internal constructor(
        dispatchers: DispatcherProvider,
        connectTimeoutMs: Long = 8000L,
        transportFactory: suspend () -> Result<ClassicStreamTransport>
    ) : this(
        dispatchers = dispatchers,
        connectTimeoutMs = connectTimeoutMs,
        connector = ClassicStreamConnector { transportFactory() }
    )

    override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC

    private val lifecycleMutex = Mutex()
    private val transactionMutex = Mutex()
    private val bufferLock = Any()

    private val readerScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private var readerJob: Job? = null
    private var transport: ClassicStreamTransport? = null

    private val rxBuffer = StringBuilder()
    private var waitSignal: CompletableDeferred<Unit>? = null
    private var streamFailure: Throwable? = null
    private var staleTimeoutResidue: Boolean = false
    private var transactionLockHeldBySend: Boolean = false

    @Volatile
    private var connected: Boolean = false

    val activeReaderCount = AtomicInteger(0)
    val maxObservedReaders = AtomicInteger(0)

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    override suspend fun connect(): Result<Unit> = withContext(dispatchers.io) {
        lifecycleMutex.withLock {
            disconnectInternalLocked()
            val openResult = connector.open()
            if (openResult.isFailure) {
                return@withContext Result.failure(
                    openResult.exceptionOrNull() ?: IOException("Bluetooth Classic connection failed")
                )
            }
            val newTransport = openResult.getOrThrow()
            attachTransportLocked(newTransport)
            Result.success(Unit)
        }
    }

    private fun attachTransportLocked(newTransport: ClassicStreamTransport) {
        synchronized(bufferLock) {
            rxBuffer.clear()
            streamFailure = null
            staleTimeoutResidue = false
            waitSignal = null
        }
        transport = newTransport
        connected = newTransport.isConnected
        startSingleReaderLocked(newTransport)
    }

    private fun startSingleReaderLocked(activeTransport: ClassicStreamTransport) {
        val stream = activeTransport.inputStream
        readerJob = readerScope.launch {
            val count = activeReaderCount.incrementAndGet()
            maxObservedReaders.accumulateAndGet(count, ::maxOf)
            val temp = ByteArray(512)
            try {
                while (isActive) {
                    val readCount = stream.read(temp)
                    if (readCount == -1) {
                        signalStreamClosed(IOException("Bluetooth Classic stream closed"))
                        break
                    }
                    if (readCount > 0) {
                        val chunk = String(temp, 0, readCount, Charsets.US_ASCII)
                        synchronized(bufferLock) {
                            rxBuffer.append(chunk)
                            notifyWaiterLocked()
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                if (connected) {
                    signalStreamClosed(IOException("Bluetooth Classic read failed: ${io.message}", io))
                } else {
                    signalStreamClosed(io)
                }
            } finally {
                activeReaderCount.decrementAndGet()
                synchronized(bufferLock) {
                    notifyWaiterLocked()
                }
            }
        }
    }

    private fun signalStreamClosed(error: Throwable) {
        connected = false
        synchronized(bufferLock) {
            if (streamFailure == null) {
                streamFailure = error
            }
            notifyWaiterLocked()
        }
    }

    private fun notifyWaiterLocked() {
        waitSignal?.complete(Unit)
        waitSignal = null
    }

    override suspend fun disconnect() = withContext(dispatchers.io) {
        lifecycleMutex.withLock {
            disconnectInternalLocked()
        }
    }

    private suspend fun disconnectInternalLocked() {
        val existingTransport = transport
        val existingReader = readerJob
        transport = null
        readerJob = null
        connected = false
        synchronized(bufferLock) {
            if (streamFailure == null) {
                streamFailure = IOException("Bluetooth Classic adapter disconnected")
            }
            notifyWaiterLocked()
            rxBuffer.clear()
            staleTimeoutResidue = false
        }
        runCatching { existingTransport?.close() }
        if (existingReader != null) {
            runCatching { existingReader.cancelAndJoin() }
        }
    }

    override suspend fun executeTransaction(command: String, timeoutMs: Long): Result<String> =
        withContext(dispatchers.io) {
            transactionMutex.withLock {
                val sendRes = sendCommandInternal(command)
                if (sendRes.isFailure) {
                    return@withContext Result.failure(
                        sendRes.exceptionOrNull() ?: IOException("Bluetooth Classic send failed")
                    )
                }
                readResponseInternal(timeoutMs)
            }
        }

    override suspend fun sendCommand(command: String): Result<Unit> = withContext(dispatchers.io) {
        transactionMutex.lock()
        val result = try {
            sendCommandInternal(command)
        } catch (t: Throwable) {
            transactionLockHeldBySend = false
            transactionMutex.unlock()
            throw t
        }
        if (result.isSuccess) {
            transactionLockHeldBySend = true
        } else {
            transactionLockHeldBySend = false
            transactionMutex.unlock()
        }
        result
    }

    override suspend fun readResponse(timeoutMs: Long): Result<String> = withContext(dispatchers.io) {
        if (transactionLockHeldBySend) {
            return@withContext try {
                readResponseInternal(timeoutMs)
            } finally {
                transactionLockHeldBySend = false
                transactionMutex.unlock()
            }
        }
        transactionMutex.withLock {
            readResponseInternal(timeoutMs)
        }
    }

    private fun sendCommandInternal(command: String): Result<Unit> {
        val activeTransport = transport
        if (!isConnected() || activeTransport == null) {
            return Result.failure(IllegalStateException("Bluetooth Classic adapter is not connected"))
        }
        return try {
            // Only purge pre-existing buffer bytes if the *previous* command timed out without '>' prompt.
            // Never read from InputStream here and never delete bytes from active/subsequent responses.
            synchronized(bufferLock) {
                if (staleTimeoutResidue) {
                    rxBuffer.clear()
                    staleTimeoutResidue = false
                }
            }
            val out = activeTransport.outputStream
            out.write(command.toByteArray(Charsets.US_ASCII))
            out.flush()
            Result.success(Unit)
        } catch (e: IOException) {
            signalStreamClosed(IOException("Bluetooth Classic write failed: ${e.message}", e))
            Result.failure(IOException("Bluetooth Classic write failed: ${e.message}", e))
        }
    }

    private suspend fun readResponseInternal(timeoutMs: Long): Result<String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            var signalToAwait: CompletableDeferred<Unit>? = null
            var immediateResult: Result<String>? = null

            synchronized(bufferLock) {
                val promptIndex = rxBuffer.indexOf('>')
                if (promptIndex >= 0) {
                    val complete = rxBuffer.substring(0, promptIndex + 1)
                    rxBuffer.delete(0, promptIndex + 1)
                    staleTimeoutResidue = false
                    immediateResult = Result.success(complete)
                } else {
                    val failure = streamFailure
                    if (failure != null) {
                        immediateResult = Result.failure(failure)
                    } else if (!isConnected()) {
                        immediateResult = Result.failure(
                            IllegalStateException("Bluetooth Classic adapter disconnected")
                        )
                    } else {
                        val remaining = deadline - System.currentTimeMillis()
                        if (remaining <= 0L) {
                            val partial = rxBuffer.toString()
                            staleTimeoutResidue = true
                            immediateResult = Result.failure(
                                SocketTimeoutException(
                                    "Timed out waiting for ELM327 '>' prompt (${timeoutMs}ms); partial='${partial.replace("\r", "\\r").take(80)}'"
                                )
                            )
                        } else {
                            val existing = waitSignal
                            signalToAwait = if (existing != null && !existing.isCompleted) {
                                existing
                            } else {
                                CompletableDeferred<Unit>().also { waitSignal = it }
                            }
                        }
                    }
                }
            }

            immediateResult?.let { return it }

            val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
            withTimeoutOrNull(remaining) {
                signalToAwait?.await()
            }
        }
    }

    override fun isConnected(): Boolean {
        val t = transport
        return connected && t != null && t.isConnected
    }

    private class AndroidBluetoothConnector(
        private val context: Context,
        private val deviceAddress: String,
        private val connectTimeoutMs: Long
    ) : ClassicStreamConnector {
        @SuppressLint("MissingPermission")
        override suspend fun open(): Result<ClassicStreamTransport> {
            val required = PermissionManager.requiredBluetoothClassicPermissions()
            if (!PermissionManager.hasPermissions(context, required)) {
                return Result.failure(SecurityException("Missing Bluetooth Connect permission"))
            }

            val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter = bluetoothManager?.adapter
                ?: return Result.failure(IllegalStateException("Bluetooth hardware unavailable"))

            if (!adapter.isEnabled) {
                return Result.failure(IllegalStateException("Bluetooth is turned off"))
            }

            val device: BluetoothDevice = try {
                adapter.getRemoteDevice(deviceAddress)
            } catch (e: IllegalArgumentException) {
                return Result.failure(
                    IllegalArgumentException("Invalid Bluetooth MAC address: $deviceAddress", e)
                )
            }

            runCatching {
                if (PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothScanPermissions())) {
                    if (adapter.isDiscovering) adapter.cancelDiscovery()
                }
            }

            val result = withTimeoutOrNull(connectTimeoutMs) {
                try {
                    val primarySocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                    try {
                        primarySocket.connect()
                        Result.success<ClassicStreamTransport>(AndroidSocketTransport(primarySocket))
                    } catch (primaryEx: IOException) {
                        runCatching { primarySocket.close() }
                        try {
                            val fallbackMethod = device.javaClass.getMethod(
                                "createRfcommSocket",
                                Int::class.javaPrimitiveType
                            )
                            val fallbackSocket = fallbackMethod.invoke(device, 1) as BluetoothSocket
                            fallbackSocket.connect()
                            Result.success<ClassicStreamTransport>(AndroidSocketTransport(fallbackSocket))
                        } catch (_: Exception) {
                            Result.failure(
                                IOException("Bluetooth Classic SPP connection failed: ${primaryEx.message}", primaryEx)
                            )
                        }
                    }
                } catch (sec: SecurityException) {
                    Result.failure(sec)
                }
            }

            return result ?: Result.failure(
                IOException("Bluetooth Classic connection timed out after ${connectTimeoutMs}ms")
            )
        }
    }

    private class AndroidSocketTransport(
        private val btSocket: BluetoothSocket
    ) : ClassicStreamTransport {
        override val inputStream: InputStream = btSocket.inputStream
        override val outputStream: OutputStream = btSocket.outputStream
        override val isConnected: Boolean
            get() = btSocket.isConnected

        override fun close() {
            runCatching { btSocket.inputStream.close() }
            runCatching { btSocket.outputStream.close() }
            runCatching { btSocket.close() }
        }
    }
}
