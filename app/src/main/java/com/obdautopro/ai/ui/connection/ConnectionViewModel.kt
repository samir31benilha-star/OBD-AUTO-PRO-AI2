package com.obdautopro.ai.ui.connection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.repository.AppSettings
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.AutoConnectState
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.domain.models.ConnectionLogEntry
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.domain.usecases.ConnectAdapterUseCase
import com.obdautopro.ai.domain.usecases.DisconnectAdapterUseCase
import com.obdautopro.ai.domain.usecases.RetryConnectionUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ConnectionUiState(
    val selectedTab: AdapterType = AdapterType.BLUETOOTH_CLASSIC,
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val ecuState: EcuState = EcuState.Disconnected,
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val autoConnectState: AutoConnectState = AutoConnectState(),
    val adapterCapabilities: AdapterCapabilities? = null,
    val pairedClassicDevices: List<AdapterDevice> = emptyList(),
    val bleDevices: List<AdapterDevice> = emptyList(),
    val isScanningBle: Boolean = false,
    val scanError: String? = null,
    val wifiHost: String = WifiConfig.DEFAULT_HOST,
    val wifiPort: String = WifiConfig.DEFAULT_PORT.toString(),
    val bleConfig: BleAdapterConfig = BleAdapterConfig(),
    val autoReconnect: Boolean = true,
    val logs: List<ConnectionLogEntry> = emptyList()
)

private data class ConnectionLinkBundle(
    val selectedTab: AdapterType,
    val connectionState: ConnectionState,
    val ecuState: EcuState,
    val linkPhase: VehicleLinkPhase,
    val autoConnectState: AutoConnectState,
    val adapterCapabilities: AdapterCapabilities?
)

private data class ConnectionDevicesBundle(
    val classic: List<AdapterDevice>,
    val ble: List<AdapterDevice>,
    val scanning: Boolean,
    val scanError: String?,
    val wifiHost: String,
    val wifiPort: String
)

class ConnectionViewModel(
    private val repository: ObdRepository,
    private val settingsRepository: SettingsRepository,
    private val connectUseCase: ConnectAdapterUseCase,
    private val disconnectUseCase: DisconnectAdapterUseCase,
    private val retryUseCase: RetryConnectionUseCase
) : ViewModel() {

    private val selectedTab = MutableStateFlow(AdapterType.BLUETOOTH_CLASSIC)
    private val wifiHostInput = MutableStateFlow(WifiConfig.DEFAULT_HOST)
    private val wifiPortInput = MutableStateFlow(WifiConfig.DEFAULT_PORT.toString())

    init {
        viewModelScope.launch {
            val initial = settingsRepository.settings.first()
            wifiHostInput.value = initial.wifiConfig.host
            wifiPortInput.value = initial.wifiConfig.port.toString()
        }
    }

    private val linkBundleFlow = combine(
        selectedTab,
        repository.connectionState,
        repository.ecuState,
        repository.vehicleLinkPhase,
        repository.autoConnectState,
        repository.adapterCapabilities
    ) { values ->
        ConnectionLinkBundle(
            selectedTab = values[0] as AdapterType,
            connectionState = values[1] as ConnectionState,
            ecuState = values[2] as EcuState,
            linkPhase = values[3] as VehicleLinkPhase,
            autoConnectState = values[4] as AutoConnectState,
            adapterCapabilities = values[5] as AdapterCapabilities?
        )
    }

    private val devicesBundleFlow = combine(
        repository.pairedClassicDevices,
        repository.bleDevices,
        repository.isScanningBle,
        repository.scanError,
        wifiHostInput,
        wifiPortInput
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val classic = values[0] as List<AdapterDevice>
        @Suppress("UNCHECKED_CAST")
        val ble = values[1] as List<AdapterDevice>
        ConnectionDevicesBundle(
            classic = classic,
            ble = ble,
            scanning = values[2] as Boolean,
            scanError = values[3] as String?,
            wifiHost = values[4] as String,
            wifiPort = values[5] as String
        )
    }

    val uiState: StateFlow<ConnectionUiState> = combine(
        linkBundleFlow,
        devicesBundleFlow,
        settingsRepository.settings,
        repository.connectionLogs
    ) { link, devices, settings, logs ->
        ConnectionUiState(
            selectedTab = link.selectedTab,
            connectionState = link.connectionState,
            ecuState = link.ecuState,
            linkPhase = link.linkPhase,
            autoConnectState = link.autoConnectState,
            adapterCapabilities = link.adapterCapabilities,
            pairedClassicDevices = devices.classic,
            bleDevices = devices.ble,
            isScanningBle = devices.scanning,
            scanError = devices.scanError,
            wifiHost = devices.wifiHost,
            wifiPort = devices.wifiPort,
            bleConfig = settings.bleConfig,
            autoReconnect = settings.autoReconnect,
            logs = logs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ConnectionUiState()
    )

    fun selectTab(type: AdapterType) {
        selectedTab.value = type
    }

    fun updateWifiHost(host: String) {
        wifiHostInput.value = host
    }

    fun updateWifiPort(port: String) {
        wifiPortInput.value = port.filter { it.isDigit() }
    }

    fun refreshPairedClassicDevices() {
        repository.refreshPairedClassicDevices()
    }

    fun startBleScan() {
        repository.startBleScan()
    }

    fun stopBleScan() {
        repository.stopBleScan()
    }

    fun runAutoConnect() {
        repository.runAutoConnect(force = true)
    }

    fun selectTrustedAdapterCandidate(device: AdapterDevice) {
        repository.selectTrustedAdapterCandidate(device)
    }

    fun forgetTrustedAdapter() {
        viewModelScope.launch {
            settingsRepository.clearTrustedAdapter()
            repository.forgetTrustedAdapter()
        }
    }

    fun connectBluetoothDevice(device: AdapterDevice) {
        stopBleScan()
        val state = uiState.value
        connectUseCase(
            device = device,
            wifiConfig = WifiConfig(),
            bleConfig = state.bleConfig
        )
    }

    fun connectWifiAdapter() {
        val host = wifiHostInput.value.trim().ifEmpty { WifiConfig.DEFAULT_HOST }
        val port = wifiPortInput.value.toIntOrNull()?.coerceIn(1, 65535) ?: WifiConfig.DEFAULT_PORT
        viewModelScope.launch {
            settingsRepository.updateWifiConfig(host, port)
        }
        val wifiDevice = AdapterDevice(
            id = "$host:$port",
            name = "Wi-Fi ELM327 ($host:$port)",
            address = "$host:$port",
            type = AdapterType.WIFI
        )
        connectUseCase(
            device = wifiDevice,
            wifiConfig = WifiConfig(host = host, port = port),
            bleConfig = uiState.value.bleConfig
        )
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAutoReconnect(enabled)
        }
    }

    fun disconnect() = disconnectUseCase()

    fun retry() = retryUseCase()

    fun clearLogs() = repository.clearLogs()
}
