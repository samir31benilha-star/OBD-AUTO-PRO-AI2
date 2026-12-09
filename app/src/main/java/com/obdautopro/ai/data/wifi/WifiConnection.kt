package com.obdautopro.ai.data.wifi

import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.utils.DispatcherProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

class WifiConnection(
    private val config: WifiConfig,
    private val dispatchers: DispatcherProvider
) : ObdConnection {

    override val adapterType: AdapterType = AdapterType.WIFI

    private var socket: Socket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    @Volatile
    private var connected: Boolean = false
    private val transactionMutex = Mutex()

    override suspend fun executeTransaction(command: String, timeoutMs: Long): Result<String> = transactionMutex.withLock {
        val sendRes = sendCommand(command)
        if (sendRes.isFailure) {
            return@withLock Result.failure(sendRes.exceptionOrNull() ?: IllegalStateException("Wi-Fi send failed"))
        }
        readResponse(timeoutMs)
    }

    override suspend fun connect(): Result<Unit> = withContext(dispatchers.io) {
        val host = config.host.trim()
        if (host.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Wi-Fi adapter IP/host cannot be empty"))
        }
        if (config.port !in 1..65535) {
            return@withContext Result.failure(IllegalArgumentException("Wi-Fi port must be between 1 and 65535"))
        }

        disconnect()

        return@withContext try {
            val tcpSocket = Socket()
            tcpSocket.tcpNoDelay = true
            tcpSocket.soTimeout = config.readTimeoutMs
            tcpSocket.connect(InetSocketAddress(host, config.port), config.connectTimeoutMs)

            socket = tcpSocket
            inputStream = tcpSocket.getInputStream()
            outputStream = tcpSocket.getOutputStream()
            connected = tcpSocket.isConnected && !tcpSocket.isClosed
            Result.success(Unit)
        } catch (e: SocketTimeoutException) {
            disconnect()
            Result.failure(IOException("Wi-Fi connection to $host:${config.port} timed out", e))
        } catch (e: IOException) {
            disconnect()
            Result.failure(IOException("Wi-Fi connection to $host:${config.port} failed: ${e.message}", e))
        }
    }

    override suspend fun disconnect() = withContext(dispatchers.io) {
        connected = false
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        inputStream = null
        outputStream = null
        socket = null
    }

    override suspend fun sendCommand(command: String): Result<Unit> = withContext(dispatchers.io) {
        val out = outputStream
        if (!isConnected() || out == null) {
            return@withContext Result.failure(IllegalStateException("Wi-Fi adapter is not connected"))
        }

        return@withContext try {
            inputStream?.let { stream ->
                while (stream.available() > 0) {
                    stream.read()
                }
            }
            out.write(command.toByteArray(Charsets.US_ASCII))
            out.flush()
            Result.success(Unit)
        } catch (e: IOException) {
            connected = false
            Result.failure(IOException("Wi-Fi write failed: ${e.message}", e))
        }
    }

    override suspend fun readResponse(timeoutMs: Long): Result<String> = withContext(dispatchers.io) {
        val stream = inputStream
        if (!isConnected() || stream == null) {
            return@withContext Result.failure(IllegalStateException("Wi-Fi adapter is not connected"))
        }

        val buffer = StringBuilder()
        val temp = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs

        return@withContext try {
            while (System.currentTimeMillis() < deadline) {
                val available = stream.available()
                if (available > 0) {
                    val count = stream.read(temp, 0, minOf(available, temp.size))
                    if (count > 0) {
                        buffer.append(String(temp, 0, count, Charsets.US_ASCII))
                        if (Elm327Parser.containsPrompt(buffer)) {
                            return@withContext Result.success(buffer.toString())
                        }
                    } else if (count == -1) {
                        connected = false
                        return@withContext Result.failure(IOException("Wi-Fi adapter closed TCP socket"))
                    }
                } else {
                    if (socket?.isClosed == true || socket?.isConnected == false) {
                        connected = false
                        return@withContext Result.failure(IOException("Wi-Fi socket disconnected"))
                    }
                    delay(15)
                }
            }

            val partial = buffer.toString()
            Result.failure(
                SocketTimeoutException(
                    "Wi-Fi adapter timed out waiting for '>' prompt (${timeoutMs}ms); partial='${partial.replace("\r", "\\r").take(80)}'"
                )
            )
        } catch (e: IOException) {
            connected = false
            Result.failure(IOException("Wi-Fi read failed: ${e.message}", e))
        }
    }

    override fun isConnected(): Boolean {
        val s = socket ?: return false
        return connected && s.isConnected && !s.isClosed
    }
}
