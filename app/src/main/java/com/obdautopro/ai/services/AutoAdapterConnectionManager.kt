package com.obdautopro.ai.services

import com.obdautopro.ai.data.bluetooth.BluetoothDeviceScanner
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.AutoConnectState
import com.obdautopro.ai.domain.models.AutoConnectStatus
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.TrustedAdapterRecord
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.utils.AdapterFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

interface AdapterDiscoveryPort {
    fun hasBluetoothPermissionsAndEnabled(): Boolean
    fun getPairedClassicDevices(): List<AdapterDevice>
    suspend fun scanCompatibleBleAdapters(durationMs: Long = 3000L): List<AdapterDevice>
    fun stopScanning()
    suspend fun isWifiAdapterReachable(config: WifiConfig): Boolean
}

class AndroidAdapterDiscoveryPort(
    private val scanner: BluetoothDeviceScanner
) : AdapterDiscoveryPort {
    override fun hasBluetoothPermissionsAndEnabled(): Boolean =
        scanner.hasRequiredAutoConnectPermissions()

    override fun getPairedClassicDevices(): List<AdapterDevice> =
        scanner.refreshPairedClassicDevices().getOrElse { emptyList() }

    override suspend fun scanCompatibleBleAdapters(durationMs: Long): List<AdapterDevice> {
        val started = scanner.startBleScan(durationMs)
        if (started.isFailure) return emptyList()
        delay(durationMs.coerceAtMost(3500L))
        scanner.stopBleScan()
        return scanner.bleDevices.value
    }

    override fun stopScanning() {
        scanner.stopBleScan()
    }

    override suspend fun isWifiAdapterReachable(config: WifiConfig): Boolean {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(config.host, config.port), 900)
                true
            }
        }.getOrDefault(false)
    }
}

/**
 * Automated Bluetooth Classic / BLE / Wi-Fi OBD Adapter Connection Manager.
 * Priority:
 *   1. Previously successful trusted adapter
 *   2. Previously bonded compatible Classic ELM327 adapter
 *   3. Compatible discovered BLE OBD adapter
 *   4. Reachable Wi-Fi ELM327 adapter
 * Never connects to arbitrary consumer Bluetooth devices, stops scanning while connected,
 * asks the user once when multiple unknown compatible adapters are present, and runs a watchdog.
 */
class AutoAdapterConnectionManager(
    private val scope: CoroutineScope,
    private val discoveryPort: AdapterDiscoveryPort,
    private val isAlreadyConnected: () -> Boolean,
    private val onConnectAdapter: (AdapterDevice) -> Unit,
    private val onSaveTrustedAdapter: suspend (TrustedAdapterRecord) -> Unit,
    private val onClearTrustedAdapter: suspend () -> Unit,
    private val currentConnectionState: () -> ConnectionState,
    private val isDemoMode: () -> Boolean
) {
    private val _state = MutableStateFlow(AutoConnectState())
    val state: StateFlow<AutoConnectState> = _state.asStateFlow()

    private var trustedRecord: TrustedAdapterRecord? = null
    private var autoReconnectEnabled: Boolean = true
    private var wifiConfig: WifiConfig = WifiConfig()
    private var watchdogJob: Job? = null
    private var manualOverrideActive: Boolean = false
    private var autoConnectRunning: Boolean = false

    fun updatePreferences(
        trustedAdapter: TrustedAdapterRecord?,
        autoReconnect: Boolean,
        wifiConfig: WifiConfig
    ) {
        this.trustedRecord = trustedAdapter
        this.autoReconnectEnabled = autoReconnect
        this.wifiConfig = wifiConfig
        _state.value = _state.value.copy(trustedAdapter = trustedAdapter)
    }

    fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(15000L)
                if (isDemoMode() || manualOverrideActive || !autoReconnectEnabled) continue
                val conn = currentConnectionState()
                if (isAlreadyConnected() || conn is ConnectionState.Connecting) {
                    discoveryPort.stopScanning()
                    continue
                }
                val trusted = trustedRecord
                if (trusted != null && conn is ConnectionState.Error && conn.canRetry && !autoConnectRunning) {
                    _state.value = _state.value.copy(
                        status = AutoConnectStatus.WATCHDOG_RECONNECTING,
                        statusMessage = "Watchdog reconnecting to ${trusted.name}..."
                    )
                    val device = AdapterDevice(
                        id = trusted.id,
                        name = trusted.name,
                        address = trusted.address,
                        type = trusted.type,
                        isPaired = trusted.type == AdapterType.BLUETOOTH_CLASSIC
                    )
                    onConnectAdapter(device)
                }
            }
        }
    }

    fun stopWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    suspend fun attemptAutoConnect(forceEvenIfManualOverride: Boolean = false) {
        if (isDemoMode()) return
        if (isAlreadyConnected()) {
            discoveryPort.stopScanning()
            _state.value = _state.value.copy(
                status = AutoConnectStatus.CONNECTED,
                statusMessage = "Already connected — Bluetooth scanning paused"
            )
            return
        }
        if (manualOverrideActive && !forceEvenIfManualOverride) return
        if (autoConnectRunning) return

        autoConnectRunning = true
        try {
            val trusted = trustedRecord
            // Priority 1: Previously trusted Wi-Fi adapter (no Bluetooth permission needed)
            if (trusted != null && trusted.type == AdapterType.WIFI) {
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.CONNECTING_TRUSTED,
                    statusMessage = "Connecting to trusted Wi-Fi adapter ${trusted.name}...",
                    trustedAdapter = trusted
                )
                onConnectAdapter(trusted.toAdapterDevice())
                return
            }

            if (!discoveryPort.hasBluetoothPermissionsAndEnabled()) {
                // Check Wi-Fi OBD availability even if Bluetooth permission/radio isn't available
                if (discoveryPort.isWifiAdapterReachable(wifiConfig)) {
                    val wifiDev = AdapterDevice(
                        id = "wifi_${wifiConfig.host}",
                        name = "Wi-Fi ELM327 (${wifiConfig.host})",
                        address = "${wifiConfig.host}:${wifiConfig.port}",
                        type = AdapterType.WIFI
                    )
                    _state.value = _state.value.copy(
                        status = AutoConnectStatus.CONNECTING_DISCOVERED,
                        statusMessage = "Detected Wi-Fi OBD adapter at ${wifiConfig.host}"
                    )
                    onConnectAdapter(wifiDev)
                    return
                }
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.PERMISSION_REQUIRED,
                    statusMessage = "Enable Bluetooth & grant Nearby Devices permission for auto-connect."
                )
                return
            }

            _state.value = _state.value.copy(
                status = AutoConnectStatus.SCANNING,
                statusMessage = "Checking paired & trusted OBD-II adapters..."
            )

            val paired = discoveryPort.getPairedClassicDevices()
            val compatiblePaired = paired.filter {
                AdapterFilter.isCompatibleObdAdapter(it, trusted?.address)
            }

            // Priority 1 (BT Classic or known paired): Trusted adapter matched directly
            if (trusted != null && trusted.type == AdapterType.BLUETOOTH_CLASSIC) {
                val matchedPaired = compatiblePaired.firstOrNull {
                    it.address.equals(trusted.address, ignoreCase = true)
                }
                val target = matchedPaired ?: trusted.toAdapterDevice()
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.CONNECTING_TRUSTED,
                    statusMessage = "Reconnecting to trusted adapter ${target.name}...",
                    trustedAdapter = trusted
                )
                discoveryPort.stopScanning()
                onConnectAdapter(target)
                return
            }

            // Priority 1 (BLE): Trusted BLE adapter must take precedence over Priority 2 bonded Classic
            var cachedDiscoveredBle: List<AdapterDevice>? = null
            if (trusted != null && trusted.type == AdapterType.BLUETOOTH_LE) {
                val matchedPairedBle = compatiblePaired.firstOrNull {
                    it.address.equals(trusted.address, ignoreCase = true)
                }
                if (matchedPairedBle != null) {
                    _state.value = _state.value.copy(
                        status = AutoConnectStatus.CONNECTING_TRUSTED,
                        statusMessage = "Reconnecting to trusted BLE adapter ${matchedPairedBle.name}...",
                        trustedAdapter = trusted
                    )
                    discoveryPort.stopScanning()
                    onConnectAdapter(matchedPairedBle)
                    return
                }
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.SCANNING,
                    statusMessage = "Scanning BLE for trusted adapter ${trusted.name}..."
                )
                val bleScan = discoveryPort.scanCompatibleBleAdapters(durationMs = 2800L)
                    .filter { AdapterFilter.isCompatibleObdAdapter(it, trusted.address) }
                cachedDiscoveredBle = bleScan
                val matchedBle = bleScan.firstOrNull {
                    it.address.equals(trusted.address, ignoreCase = true)
                }
                if (matchedBle != null) {
                    _state.value = _state.value.copy(
                        status = AutoConnectStatus.CONNECTING_TRUSTED,
                        statusMessage = "Reconnecting to trusted BLE adapter ${matchedBle.name}...",
                        trustedAdapter = trusted
                    )
                    discoveryPort.stopScanning()
                    onConnectAdapter(matchedBle)
                    return
                }
            }

            // Priority 2: Previously bonded compatible Classic OBD adapter
            if (compatiblePaired.size == 1) {
                val chosen = compatiblePaired.first()
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.CONNECTING_BONDED,
                    statusMessage = "Connecting to paired OBD adapter ${chosen.name}..."
                )
                discoveryPort.stopScanning()
                onConnectAdapter(chosen)
                return
            } else if (compatiblePaired.size > 1) {
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.AWAITING_USER_CHOICE,
                    statusMessage = "Multiple paired OBD adapters found — choose once to remember.",
                    candidateDevices = compatiblePaired
                )
                return
            }

            // Priority 3: Scan compatible BLE OBD adapters (if not connected yet)
            if (isAlreadyConnected()) {
                discoveryPort.stopScanning()
                return
            }

            val discoveredBle = cachedDiscoveredBle ?: run {
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.SCANNING,
                    statusMessage = "Scanning BLE for compatible OBD-II adapters..."
                )
                discoveryPort.scanCompatibleBleAdapters(durationMs = 2800L)
                    .filter { AdapterFilter.isCompatibleObdAdapter(it, trusted?.address) }
            }

            if (discoveredBle.size == 1) {
                val bleTarget = discoveredBle.first()
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.CONNECTING_DISCOVERED,
                    statusMessage = "Connecting to BLE adapter ${bleTarget.name}..."
                )
                discoveryPort.stopScanning()
                onConnectAdapter(bleTarget)
                return
            } else if (discoveredBle.size > 1) {
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.AWAITING_USER_CHOICE,
                    statusMessage = "Multiple BLE OBD adapters detected — select one to trust.",
                    candidateDevices = discoveredBle
                )
                return
            }

            // Priority 4: Wi-Fi adapter check
            if (discoveryPort.isWifiAdapterReachable(wifiConfig)) {
                val wifiDev = AdapterDevice(
                    id = "wifi_${wifiConfig.host}",
                    name = "Wi-Fi ELM327 (${wifiConfig.host})",
                    address = "${wifiConfig.host}:${wifiConfig.port}",
                    type = AdapterType.WIFI
                )
                _state.value = _state.value.copy(
                    status = AutoConnectStatus.CONNECTING_DISCOVERED,
                    statusMessage = "Connecting to Wi-Fi OBD adapter (${wifiConfig.host})..."
                )
                onConnectAdapter(wifiDev)
                return
            }

            _state.value = _state.value.copy(
                status = AutoConnectStatus.FAILED,
                statusMessage = "No compatible OBD-II adapter found. Pair/plug in ELM327 or pick manually.",
                candidateDevices = emptyList()
            )
        } finally {
            autoConnectRunning = false
        }
    }

    fun selectCandidateAndRemember(device: AdapterDevice) {
        manualOverrideActive = false
        discoveryPort.stopScanning()
        val record = TrustedAdapterRecord(
            id = device.id,
            name = device.name,
            address = device.address,
            type = device.type,
            lastConnectedMs = System.currentTimeMillis()
        )
        trustedRecord = record
        scope.launch { onSaveTrustedAdapter(record) }
        _state.value = _state.value.copy(
            status = AutoConnectStatus.CONNECTING_TRUSTED,
            statusMessage = "Connecting & saving ${device.name} as trusted adapter...",
            candidateDevices = emptyList(),
            trustedAdapter = record
        )
        onConnectAdapter(device)
    }

    fun markManualOverride(active: Boolean) {
        manualOverrideActive = active
        if (active) {
            discoveryPort.stopScanning()
        }
        _state.value = _state.value.copy(manualOverrideActive = active)
    }

    fun notifyConnectedSuccess(device: AdapterDevice) {
        discoveryPort.stopScanning()
        val record = TrustedAdapterRecord(
            id = device.id,
            name = device.name,
            address = device.address,
            type = device.type,
            lastConnectedMs = System.currentTimeMillis()
        )
        trustedRecord = record
        scope.launch { onSaveTrustedAdapter(record) }
        _state.value = _state.value.copy(
            status = AutoConnectStatus.CONNECTED,
            statusMessage = "Connected to ${device.name}",
            candidateDevices = emptyList(),
            trustedAdapter = record
        )
    }

    fun notifyDisconnectedByUser() {
        manualOverrideActive = true
        discoveryPort.stopScanning()
        _state.value = _state.value.copy(
            status = AutoConnectStatus.IDLE,
            statusMessage = "Disconnected by user (auto-connect paused)",
            manualOverrideActive = true
        )
    }

    fun forgetTrustedAdapter() {
        trustedRecord = null
        scope.launch { onClearTrustedAdapter() }
        _state.value = _state.value.copy(
            trustedAdapter = null,
            statusMessage = "Trusted adapter cleared"
        )
    }

    private fun TrustedAdapterRecord.toAdapterDevice(): AdapterDevice = AdapterDevice(
        id = id,
        name = name,
        address = address,
        type = type,
        isPaired = type == AdapterType.BLUETOOTH_CLASSIC
    )
}
