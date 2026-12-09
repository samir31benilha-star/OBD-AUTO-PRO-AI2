package com.obdautopro.ai.domain.models

import java.util.UUID

enum class AdapterType(val label: String, val shortLabel: String) {
    BLUETOOTH_CLASSIC("Bluetooth Classic (SPP)", "BT Classic"),
    BLUETOOTH_LE("Bluetooth Low Energy (BLE)", "BLE"),
    WIFI("Wi-Fi TCP Adapter", "Wi-Fi")
}

data class AdapterDevice(
    val id: String,
    val name: String,
    val address: String,
    val type: AdapterType,
    val rssi: Int? = null,
    val isPaired: Boolean = false
)

data class BleAdapterConfig(
    val serviceUuid: String = DEFAULT_SERVICE_UUID,
    val writeCharacteristicUuid: String = DEFAULT_WRITE_UUID,
    val notifyCharacteristicUuid: String = DEFAULT_NOTIFY_UUID,
    val autoDiscoverCharacteristics: Boolean = true
) {
    fun parsedServiceUuid(): UUID? = runCatching { UUID.fromString(serviceUuid.trim()) }.getOrNull()
    fun parsedWriteUuid(): UUID? = runCatching { UUID.fromString(writeCharacteristicUuid.trim()) }.getOrNull()
    fun parsedNotifyUuid(): UUID? = runCatching { UUID.fromString(notifyCharacteristicUuid.trim()) }.getOrNull()

    companion object {
        const val DEFAULT_SERVICE_UUID = "0000fff0-0000-1000-8000-00805f9b34fb"
        const val DEFAULT_WRITE_UUID = "0000fff2-0000-1000-8000-00805f9b34fb"
        const val DEFAULT_NOTIFY_UUID = "0000fff1-0000-1000-8000-00805f9b34fb"
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}

data class WifiConfig(
    val host: String = DEFAULT_HOST,
    val port: Int = DEFAULT_PORT,
    val connectTimeoutMs: Int = 5000,
    val readTimeoutMs: Int = 3000
) {
    companion object {
        const val DEFAULT_HOST = "192.168.0.10"
        const val DEFAULT_PORT = 35000
    }
}

enum class LogSeverity {
    INFO,
    TX,
    RX,
    SUCCESS,
    WARNING,
    ERROR
}

data class ConnectionLogEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val severity: LogSeverity,
    val source: String,
    val message: String
)
