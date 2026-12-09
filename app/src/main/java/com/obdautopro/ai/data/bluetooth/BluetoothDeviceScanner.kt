package com.obdautopro.ai.data.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.permissions.PermissionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BluetoothDeviceScanner(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _pairedClassicDevices = MutableStateFlow<List<AdapterDevice>>(emptyList())
    val pairedClassicDevices: StateFlow<List<AdapterDevice>> = _pairedClassicDevices.asStateFlow()

    private val _bleDevices = MutableStateFlow<List<AdapterDevice>>(emptyList())
    val bleDevices: StateFlow<List<AdapterDevice>> = _bleDevices.asStateFlow()

    private val _isScanningBle = MutableStateFlow(false)
    val isScanningBle: StateFlow<Boolean> = _isScanningBle.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    private var activeScanner: BluetoothLeScanner? = null
    private var scanTimeoutJob: Job? = null
    private val discoveredMap = linkedMapOf<String, AdapterDevice>()

    @SuppressLint("MissingPermission")
    fun refreshPairedClassicDevices(): Result<List<AdapterDevice>> {
        val required = PermissionManager.requiredBluetoothClassicPermissions()
        if (!PermissionManager.hasPermissions(context, required)) {
            val msg = "Bluetooth Connect permission required to read paired adapters."
            _scanError.value = msg
            return Result.failure(SecurityException(msg))
        }

        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            val msg = "Bluetooth is not supported on this device."
            _scanError.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        if (!adapter.isEnabled) {
            val msg = "Bluetooth is turned off. Enable Bluetooth to list paired ELM327 adapters."
            _scanError.value = msg
            return Result.failure(IllegalStateException(msg))
        }

        _scanError.value = null
        val devices = adapter.bondedDevices
            .orEmpty()
            .map { device ->
                AdapterDevice(
                    id = device.address,
                    name = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Adapter",
                    address = device.address,
                    type = AdapterType.BLUETOOTH_CLASSIC,
                    isPaired = true
                )
            }
            .sortedBy { it.name }

        _pairedClassicDevices.value = devices
        return Result.success(devices)
    }

    @SuppressLint("MissingPermission")
    fun startBleScan(durationMs: Long = 10000L): Result<Unit> {
        val required = PermissionManager.requiredBluetoothScanPermissions()
        if (!PermissionManager.hasPermissions(context, required)) {
            val msg = PermissionManager.permissionExplanationText()
            _scanError.value = msg
            return Result.failure(SecurityException(msg))
        }

        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            val msg = "Enable Bluetooth before scanning for BLE OBD-II adapters."
            _scanError.value = msg
            return Result.failure(IllegalStateException(msg))
        }

        if (!PermissionManager.isLocationEnabledForLegacyBleScan(context)) {
            val msg = "Enable Location Services for BLE scanning on Android 8–11."
            _scanError.value = msg
            return Result.failure(IllegalStateException(msg))
        }

        stopBleScan()
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            val msg = "BLE scanner unavailable on this hardware."
            _scanError.value = msg
            return Result.failure(IllegalStateException(msg))
        }

        _scanError.value = null
        discoveredMap.clear()
        _bleDevices.value = emptyList()
        activeScanner = scanner
        _isScanningBle.value = true

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(null, settings, bleScanCallback)

        scanTimeoutJob = scope.launch {
            delay(durationMs)
            stopBleScan()
        }

        return Result.success(Unit)
    }

    fun hasRequiredAutoConnectPermissions(): Boolean {
        val classicOk = PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothClassicPermissions())
        val scanOk = PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothScanPermissions())
        return classicOk && scanOk && PermissionManager.isBluetoothEnabled(context)
    }

    fun getCompatibleBondedAdapters(trustedAddress: String?): List<AdapterDevice> {
        val res = refreshPairedClassicDevices().getOrNull() ?: return emptyList()
        return res.filter { com.obdautopro.ai.utils.AdapterFilter.isCompatibleObdAdapter(it, trustedAddress) }
    }

    fun getCompatibleBleAdapters(trustedAddress: String?): List<AdapterDevice> {
        return _bleDevices.value.filter {
            com.obdautopro.ai.utils.AdapterFilter.isCompatibleObdAdapter(it, trustedAddress)
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null

        if (_isScanningBle.value) {
            runCatching {
                if (PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothScanPermissions())) {
                    activeScanner?.stopScan(bleScanCallback)
                }
            }
        }
        _isScanningBle.value = false
    }

    private val bleScanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = runCatching {
                result.scanRecord?.deviceName ?: device.name
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "BLE Device ($address)"

            val entry = AdapterDevice(
                id = address,
                name = name,
                address = address,
                type = AdapterType.BLUETOOTH_LE,
                rssi = result.rssi,
                isPaired = false
            )
            discoveredMap[address] = entry
            _bleDevices.value = discoveredMap.values.sortedByDescending { it.rssi ?: -127 }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanningBle.value = false
            _scanError.value = "BLE scan failed (error code $errorCode)"
        }
    }
}
