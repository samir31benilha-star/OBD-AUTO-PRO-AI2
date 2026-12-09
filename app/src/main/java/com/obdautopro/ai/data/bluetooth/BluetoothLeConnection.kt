package com.obdautopro.ai.data.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.permissions.PermissionManager
import com.obdautopro.ai.utils.DispatcherProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

class BluetoothLeConnection(
    private val context: Context,
    private val deviceAddress: String,
    private val bleConfig: BleAdapterConfig,
    private val dispatchers: DispatcherProvider,
    private val connectTimeoutMs: Long = 10000L
) : ObdConnection {

    override val adapterType: AdapterType = AdapterType.BLUETOOTH_LE

    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    private var gattConnected = false

    @Volatile
    private var negotiatedPayloadLimit = 20

    private var connectionDeferred: CompletableDeferred<Result<Unit>>? = null
    private var writeDeferred: CompletableDeferred<Result<Unit>>? = null
    private var descriptorDeferred: CompletableDeferred<Result<Unit>>? = null
    private val incomingChunks = Channel<ByteArray>(capacity = Channel.UNLIMITED)
    private val transactionMutex = Mutex()

    companion object {
        // Common ELM327 BLE adapter GATT profiles (Vgate, Veepeak, OBDLink, Nordic UART)
        private val KNOWN_PROFILES = listOf(
            Triple(
                UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb"),
                UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb"),
                UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
            ),
            Triple(
                UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb"),
                UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb"),
                UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
            ),
            Triple(
                UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e"),
                UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e"),
                UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
            )
        )
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(): Result<Unit> = withContext(dispatchers.io) {
        val required = PermissionManager.requiredBleConnectPermissions()
        if (!PermissionManager.hasPermissions(context, required)) {
            return@withContext Result.failure(SecurityException("Missing BLE permissions"))
        }

        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter
            ?: return@withContext Result.failure(IllegalStateException("Bluetooth hardware unavailable"))

        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Bluetooth is turned off"))
        }

        disconnect()

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(deviceAddress)
        } catch (e: IllegalArgumentException) {
            return@withContext Result.failure(IllegalArgumentException("Invalid BLE MAC address: $deviceAddress", e))
        }

        val deferred = CompletableDeferred<Result<Unit>>()
        connectionDeferred = deferred

        bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)

        val result = withTimeoutOrNull(connectTimeoutMs) {
            deferred.await()
        }

        return@withContext if (result == null) {
            disconnect()
            Result.failure(IOException("BLE GATT connection timed out after ${connectTimeoutMs}ms"))
        } else {
            result
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect() = withContext(dispatchers.io) {
        gattConnected = false
        writeCharacteristic = null
        notifyCharacteristic = null
        connectionDeferred?.cancel()
        writeDeferred?.cancel()
        descriptorDeferred?.cancel()

        while (incomingChunks.tryReceive().isSuccess) {
            // Drain buffered packets
        }

        runCatching {
            if (PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothClassicPermissions())) {
                bluetoothGatt?.disconnect()
                bluetoothGatt?.close()
            }
        }
        bluetoothGatt = null
    }

    override suspend fun executeTransaction(command: String, timeoutMs: Long): Result<String> = transactionMutex.withLock {
        val sendRes = sendCommand(command)
        if (sendRes.isFailure) {
            return@withLock Result.failure(sendRes.exceptionOrNull() ?: IllegalStateException("BLE send failed"))
        }
        readResponse(timeoutMs)
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(command: String): Result<Unit> = withContext(dispatchers.io) {
        val gatt = bluetoothGatt
        val charac = writeCharacteristic
        if (!isConnected() || gatt == null || charac == null) {
            return@withContext Result.failure(IllegalStateException("BLE adapter is not connected"))
        }

        // Drain stale notifications before transmitting
        while (incomingChunks.tryReceive().isSuccess) {
            // Drain
        }

        val bytes = command.toByteArray(Charsets.US_ASCII)
        val chunkSize = negotiatedPayloadLimit.coerceAtLeast(20)
        var offset = 0

        while (offset < bytes.size) {
            val end = minOf(offset + chunkSize, bytes.size)
            val chunk = bytes.copyOfRange(offset, end)

            val writeResult = writeChunk(gatt, charac, chunk)
            if (writeResult.isFailure) {
                return@withContext writeResult
            }
            offset = end
        }

        Result.success(Unit)
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeChunk(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        chunk: ByteArray
    ): Result<Unit> {
        val deferred = CompletableDeferred<Result<Unit>>()
        writeDeferred = deferred

        val writeType = if (
            (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 &&
            (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) == 0
        ) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        val initiated: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, chunk, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.writeType = writeType
            @Suppress("DEPRECATION")
            characteristic.value = chunk
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }

        if (!initiated) {
            return Result.failure(IOException("BLE writeCharacteristic failed to initiate"))
        }

        return withTimeoutOrNull(2500L) { deferred.await() }
            ?: Result.failure(IOException("BLE characteristic write timed out"))
    }

    override suspend fun readResponse(timeoutMs: Long): Result<String> = withContext(dispatchers.io) {
        if (!isConnected()) {
            return@withContext Result.failure(IllegalStateException("BLE adapter is not connected"))
        }

        val buffer = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs

        while (true) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break

            val chunk = withTimeoutOrNull(remaining) {
                incomingChunks.receiveCatching().getOrNull()
            } ?: break

            buffer.append(String(chunk, Charsets.US_ASCII))
            if (Elm327Parser.containsPrompt(buffer)) {
                return@withContext Result.success(buffer.toString())
            }
        }

        val partial = buffer.toString()
        return@withContext Result.failure(
            java.net.SocketTimeoutException(
                "BLE timed out waiting for '>' prompt (${timeoutMs}ms); partial='${partial.replace("\r", "\\r").take(80)}'"
            )
        )
    }

    override fun isConnected(): Boolean {
        return gattConnected && writeCharacteristic != null && notifyCharacteristic != null
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_DISCONNECTED) {
                gattConnected = false
                connectionDeferred?.complete(
                    Result.failure(IOException("BLE GATT connection failed (status=$status)"))
                )
                return
            }

            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatt.requestMtu(185)
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                gattConnected = false
                connectionDeferred?.complete(
                    Result.failure(IOException("BLE adapter disconnected"))
                )
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                negotiatedPayloadLimit = (mtu - 3).coerceAtMost(512)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                connectionDeferred?.complete(
                    Result.failure(IOException("BLE service discovery failed (status=$status)"))
                )
                return
            }

            val resolved = resolveCharacteristics(gatt.services)
            if (resolved == null) {
                connectionDeferred?.complete(
                    Result.failure(
                        IllegalStateException(
                            "No compatible ELM327 GATT write/notify characteristics found. Configure custom UUIDs in Settings."
                        )
                    )
                )
                return
            }

            writeCharacteristic = resolved.first
            notifyCharacteristic = resolved.second

            val notifEnabled = enableNotifications(gatt, resolved.second)
            if (!notifEnabled) {
                connectionDeferred?.complete(
                    Result.failure(IOException("Failed to subscribe to BLE ELM327 notifications"))
                )
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                gattConnected = true
                connectionDeferred?.complete(Result.success(Unit))
                descriptorDeferred?.complete(Result.success(Unit))
            } else {
                val err = IOException("BLE CCCD descriptor write failed (status=$status)")
                connectionDeferred?.complete(Result.failure(err))
                descriptorDeferred?.complete(Result.failure(err))
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                writeDeferred?.complete(Result.success(Unit))
            } else {
                writeDeferred?.complete(Result.failure(IOException("BLE write error status=$status")))
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            incomingChunks.trySend(value)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val bytes = characteristic.value ?: return
            incomingChunks.trySend(bytes)
        }
    }

    private fun resolveCharacteristics(
        services: List<BluetoothGattService>
    ): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        // 1. Try user-configured UUIDs first
        val customSvcUuid = bleConfig.parsedServiceUuid()
        val customWriteUuid = bleConfig.parsedWriteUuid()
        val customNotifyUuid = bleConfig.parsedNotifyUuid()

        if (customSvcUuid != null && customWriteUuid != null && customNotifyUuid != null) {
            val svc = services.firstOrNull { it.uuid == customSvcUuid }
            val w = svc?.getCharacteristic(customWriteUuid)
            val n = svc?.getCharacteristic(customNotifyUuid)
            if (w != null && n != null) {
                return w to n
            }
        }

        if (!bleConfig.autoDiscoverCharacteristics) {
            return null
        }

        // 2. Try known ELM327 BLE adapter profiles
        for ((svcUuid, wUuid, nUuid) in KNOWN_PROFILES) {
            val svc = services.firstOrNull { it.uuid == svcUuid } ?: continue
            val w = svc.getCharacteristic(wUuid)
            val n = svc.getCharacteristic(nUuid)
            if (w != null && n != null) {
                return w to n
            }
        }

        // 3. Fallback: inspect any non-standard service that provides both writable and notifiable characteristics
        for (service in services) {
            val writable = service.characteristics.firstOrNull { char ->
                (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                    (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            }
            val notifiable = service.characteristics.firstOrNull { char ->
                (char.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                    (char.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            }
            if (writable != null && notifiable != null) {
                return writable to notifiable
            }
        }

        return null
    }

    @SuppressLint("MissingPermission")
    private fun enableNotifications(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic
    ): Boolean {
        if (!gatt.setCharacteristicNotification(characteristic, true)) {
            return false
        }

        val cccd = characteristic.getDescriptor(BleAdapterConfig.CCCD_UUID)
        if (cccd == null) {
            // Some custom BLE peripherals omit CCCD and stream automatically once setCharacteristicNotification is called
            gattConnected = true
            connectionDeferred?.complete(Result.success(Unit))
            return true
        }

        val enableValue = if ((characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, enableValue) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            cccd.value = enableValue
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(cccd)
        }
    }
}
