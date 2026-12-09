package com.obdautopro.ai.services

import com.obdautopro.ai.data.bluetooth.BluetoothDeviceScanner
import com.obdautopro.ai.data.obd.AdapterCapabilityManager
import com.obdautopro.ai.data.obd.AutoOEMProfileSelector
import com.obdautopro.ai.data.obd.ClearDtcCoordinator
import com.obdautopro.ai.data.obd.DtcDatabase
import com.obdautopro.ai.data.obd.DtcDecoder
import com.obdautopro.ai.data.obd.EcuInputOutputMonitor
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.FreezeFrameDecoder
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.Mode06Decoder
import com.obdautopro.ai.data.obd.OEMFullSystemScanner
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.ObdPollingService
import com.obdautopro.ai.data.obd.OemProfileSelectionOutcome
import com.obdautopro.ai.data.obd.ReadinessDecoder
import com.obdautopro.ai.data.obd.SmartDiscoveryResult
import com.obdautopro.ai.data.obd.SmartPIDDiscoveryEngine
import com.obdautopro.ai.data.obd.UniversalVehicleIdentificationEngine
import com.obdautopro.ai.data.repository.AiAnalysisRepository
import com.obdautopro.ai.data.repository.DemoTelemetryGenerator
import com.obdautopro.ai.data.repository.DiagnosticAnalysisInput
import com.obdautopro.ai.data.repository.DiagnosticHistoryStore
import com.obdautopro.ai.data.repository.PlaceholderAiAnalysisRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.data.repository.VehicleProfileStore
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AiDiagnosticAnalysis
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.AutoConnectState
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.ClearDtcResult
import com.obdautopro.ai.domain.models.ClearDtcStatus
import com.obdautopro.ai.domain.models.ConnectionLogEntry
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DiagnosticSession
import com.obdautopro.ai.domain.models.DtcHistoryEntry
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.EcuIoParameter
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.FuelLevelDiagnosticSnapshot
import com.obdautopro.ai.domain.models.LogSeverity
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.ScanStep
import com.obdautopro.ai.domain.models.ScanStepStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.TripSession
import com.obdautopro.ai.domain.models.TrustedAdapterRecord
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.utils.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class ObdConnectionManager(
    private val dispatchers: DispatcherProvider,
    private val connectionFactory: (AdapterDevice, WifiConfig, BleAdapterConfig) -> ObdConnection,
    private val vehicleProfileStore: VehicleProfileStore? = null,
    private val diagnosticHistoryStore: DiagnosticHistoryStore? = null,
    private val aiAnalysisRepository: AiAnalysisRepository = PlaceholderAiAnalysisRepository(),
    private val settingsRepository: SettingsRepository? = null,
    private val bluetoothScanner: BluetoothDeviceScanner? = null
) {
    private val managerScope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val pollingService = ObdPollingService(managerScope)
    private val demoGenerator = DemoTelemetryGenerator(managerScope)
    private val smartDiscovery = SmartPIDDiscoveryEngine()
    private val universalVehicleId = UniversalVehicleIdentificationEngine()
    private val oemSelector = AutoOEMProfileSelector()
    private val oemScanner = OEMFullSystemScanner()
    private val capabilityManager = AdapterCapabilityManager()
    private val ioMonitor = EcuInputOutputMonitor()
    private val clearDtcCoordinator = ClearDtcCoordinator(postClearDelayMs = 600L)
    private val diagnosticOperationMutex = Mutex()
    private val autoScanCoordinator = SmartAutoScanCoordinator(
        smartDiscovery = smartDiscovery,
        universalVehicleId = universalVehicleId,
        oemSelector = oemSelector,
        oemScanner = oemScanner,
        ioMonitor = ioMonitor
    )

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _ecuState = MutableStateFlow<EcuState>(EcuState.Disconnected)
    val ecuState: StateFlow<EcuState> = _ecuState.asStateFlow()

    val vehicleLinkPhase: StateFlow<VehicleLinkPhase> = combine(
        _connectionState,
        _ecuState
    ) { conn, ecu ->
        VehicleLinkPhase.resolve(conn, ecu)
    }.stateIn(managerScope, SharingStarted.Eagerly, VehicleLinkPhase.DISCONNECTED)

    private val _activeAdapter = MutableStateFlow<AdapterDevice?>(null)
    val activeAdapter: StateFlow<AdapterDevice?> = _activeAdapter.asStateFlow()

    private val _isDemoMode = MutableStateFlow(false)
    val isDemoMode: StateFlow<Boolean> = _isDemoMode.asStateFlow()

    private val _diagnosticSession = MutableStateFlow(DiagnosticSession())
    val diagnosticSession: StateFlow<DiagnosticSession> = _diagnosticSession.asStateFlow()

    private val _identifiedVehicleProfile = MutableStateFlow(VehicleProfile())
    val identifiedVehicleProfile: StateFlow<VehicleProfile> = _identifiedVehicleProfile.asStateFlow()

    private val _matchedOemProfile = MutableStateFlow(ManufacturerProfileDatabase.GENERIC_OBD_PROFILE)
    val matchedOemProfile: StateFlow<OemManufacturerProfile> = _matchedOemProfile.asStateFlow()

    private val _oemSelectionOutcome = MutableStateFlow<OemProfileSelectionOutcome?>(null)
    val oemSelectionOutcome: StateFlow<OemProfileSelectionOutcome?> = _oemSelectionOutcome.asStateFlow()

    private val _adapterCapabilities = MutableStateFlow<AdapterCapabilities?>(null)
    val adapterCapabilities: StateFlow<AdapterCapabilities?> = _adapterCapabilities.asStateFlow()

    private val _requiresManualVehicleInput = MutableStateFlow(false)
    val requiresManualVehicleInput: StateFlow<Boolean> = _requiresManualVehicleInput.asStateFlow()

    private val _tripSession = MutableStateFlow(TripSession())
    val tripSession: StateFlow<TripSession> = _tripSession.asStateFlow()

    private val _connectionLogs = MutableStateFlow<List<ConnectionLogEntry>>(emptyList())
    val connectionLogs: StateFlow<List<ConnectionLogEntry>> = _connectionLogs.asStateFlow()

    val isPollingPaused: StateFlow<Boolean> = pollingService.isPaused
    val catalogPids: StateFlow<List<ObdPid>> = pollingService.catalogPids

    private val _isManualFuelVerificationInProgress = MutableStateFlow(false)

    val sensorReadings: StateFlow<Map<String, SensorReading>> = combine(
        _isDemoMode,
        demoGenerator.readings,
        pollingService.readings
    ) { demo, demoMap, realMap ->
        if (demo) demoMap else realMap
    }.stateIn(
        managerScope,
        SharingStarted.Eagerly,
        ObdPidRegistry.ALL_EXTENSIBLE_PIDS.associate {
            it.code to SensorReading(
                pid = it,
                availability = if (it.isManufacturerSpecific) SensorAvailability.OEM_DATA_REQUIRED else SensorAvailability.NOT_YET_TESTED
            )
        }
    )

    val fuelLevelDiagnostic: StateFlow<FuelLevelDiagnosticSnapshot> = combine(
        vehicleLinkPhase,
        _diagnosticSession,
        _isDemoMode,
        pollingService.fuelDiagnostic,
        _isManualFuelVerificationInProgress
    ) { phase, session, demo, snap, verifying ->
        if (demo) {
            val demoFuel = demoGenerator.readings.value[ObdPidRegistry.FUEL_LEVEL.code]?.value
            FuelLevelDiagnosticSnapshot(
                connectionStateLabel = "Demo Simulation Mode",
                detectedProtocol = session.activeProtocol.ifBlank { "Simulated ISO 15765-4 CAN" },
                ecuResponseHeader = "7E8 (Demo)",
                raw0100Response = "Simulated 0100 bitmap",
                raw0120Response = "Simulated 0120 bitmap",
                parsed0120To013FPids = listOf("0120", "0121", "012C", "012E", "012F", "0133"),
                pid2FSupportedByBitmap = true,
                raw012FResponse = "Simulated 41 2F",
                parsedByteA012F = demoFuel?.let { ((it * 255.0) / 100.0).toInt().coerceIn(0, 255) },
                calculatedFuelPercent = demoFuel,
                availability = SensorAvailability.SUPPORTED,
                failureReason = null,
                lastUpdatedMs = System.currentTimeMillis(),
                isManualVerificationInProgress = false
            )
        } else {
            val connLabel = when (val cs = _connectionState.value) {
                is ConnectionState.Connected -> "${cs.adapterLabel} (${phase.label})"
                is ConnectionState.Connecting -> "Connecting (${cs.adapterLabel})"
                is ConnectionState.Error -> "Error: ${cs.message}"
                ConnectionState.Disconnected -> phase.label
            }
            snap.copy(
                connectionStateLabel = connLabel,
                detectedProtocol = session.activeProtocol.ifBlank { "Not detected" },
                isManualVerificationInProgress = verifying
            )
        }
    }.stateIn(managerScope, SharingStarted.Eagerly, FuelLevelDiagnosticSnapshot())

    // Phase 2/3 Diagnostic Flows
    private val _storedDtcs = MutableStateFlow<List<DetectedDtc>>(emptyList())
    val storedDtcs: StateFlow<List<DetectedDtc>> = _storedDtcs.asStateFlow()

    private val _pendingDtcs = MutableStateFlow<List<DetectedDtc>>(emptyList())
    val pendingDtcs: StateFlow<List<DetectedDtc>> = _pendingDtcs.asStateFlow()

    private val _permanentDtcs = MutableStateFlow<List<DetectedDtc>>(emptyList())
    val permanentDtcs: StateFlow<List<DetectedDtc>> = _permanentDtcs.asStateFlow()

    private val _checkEngineStatus = MutableStateFlow(CheckEngineStatus())
    val checkEngineStatus: StateFlow<CheckEngineStatus> = _checkEngineStatus.asStateFlow()

    private val _freezeFrameData = MutableStateFlow(FreezeFrameData())
    val freezeFrameData: StateFlow<FreezeFrameData> = _freezeFrameData.asStateFlow()

    private val _mode06Results = MutableStateFlow<List<Mode06TestResult>>(emptyList())
    val mode06Results: StateFlow<List<Mode06TestResult>> = _mode06Results.asStateFlow()

    private val _ecuModuleResults = MutableStateFlow<List<EcuModuleScanResult>>(emptyList())
    val ecuModuleResults: StateFlow<List<EcuModuleScanResult>> = _ecuModuleResults.asStateFlow()

    private val _ecuIoParameters = MutableStateFlow<List<EcuIoParameter>>(emptyList())
    val ecuIoParameters: StateFlow<List<EcuIoParameter>> = _ecuIoParameters.asStateFlow()

    private val _latestHealthReport = MutableStateFlow<VehicleHealthReport?>(null)
    val latestHealthReport: StateFlow<VehicleHealthReport?> = _latestHealthReport.asStateFlow()

    private val _aiAnalysis = MutableStateFlow<AiDiagnosticAnalysis?>(null)
    val aiAnalysis: StateFlow<AiDiagnosticAnalysis?> = _aiAnalysis.asStateFlow()

    private val _isAnalyzingAi = MutableStateFlow(false)
    val isAnalyzingAi: StateFlow<Boolean> = _isAnalyzingAi.asStateFlow()

    private val _autoScanSteps = MutableStateFlow<List<ScanStep>>(SmartAutoScanCoordinator.INITIAL_STEPS)
    val autoScanSteps: StateFlow<List<ScanStep>> = _autoScanSteps.asStateFlow()

    private val _isAutoScanRunning = MutableStateFlow(false)
    val isAutoScanRunning: StateFlow<Boolean> = _isAutoScanRunning.asStateFlow()

    private val _diagnosticActionStatus = MutableStateFlow<String?>(null)
    val diagnosticActionStatus: StateFlow<String?> = _diagnosticActionStatus.asStateFlow()

    private val _clearDtcStatus = MutableStateFlow(ClearDtcStatus.IDLE)
    val clearDtcStatus: StateFlow<ClearDtcStatus> = _clearDtcStatus.asStateFlow()

    private val _lastClearDtcResult = MutableStateFlow<ClearDtcResult?>(null)
    val lastClearDtcResult: StateFlow<ClearDtcResult?> = _lastClearDtcResult.asStateFlow()

    private val autoConnectManager: AutoAdapterConnectionManager? = bluetoothScanner?.let { scanner ->
        AutoAdapterConnectionManager(
            scope = managerScope,
            discoveryPort = AndroidAdapterDiscoveryPort(scanner),
            isAlreadyConnected = {
                _connectionState.value is ConnectionState.Connected || _ecuState.value is EcuState.EcuConnected
            },
            onConnectAdapter = { device ->
                connectInternal(device, lastWifiConfig, lastBleConfig, isManualAction = false)
            },
            onSaveTrustedAdapter = { record ->
                settingsRepository?.saveTrustedAdapter(record)
            },
            onClearTrustedAdapter = {
                settingsRepository?.clearTrustedAdapter()
            },
            currentConnectionState = { _connectionState.value },
            isDemoMode = { _isDemoMode.value }
        ).also { it.startWatchdog() }
    }

    val autoConnectState: StateFlow<AutoConnectState> = autoConnectManager?.state
        ?: MutableStateFlow(AutoConnectState()).asStateFlow()

    @Volatile
    private var pollingIntervalMs: Long = 500L

    @Volatile
    private var ecuTimeoutMs: Long = 2500L

    @Volatile
    private var autoReconnectEnabled: Boolean = true

    @Volatile
    private var manufacturerProfile: ManufacturerProfile = ManufacturerProfile.GENERIC_OBD

    @Volatile
    private var manualOemProfileId: String? = null

    private var lastAttemptedDevice: AdapterDevice? = null
    private var lastWifiConfig: WifiConfig = WifiConfig()
    private var lastBleConfig: BleAdapterConfig = BleAdapterConfig()
    private var lastProbe0100Raw: String? = null
    private var lastSmartDiscovery: SmartDiscoveryResult? = null
    @Volatile
    private var lastDtcScanSucceeded: Boolean = true

    private var activeConnection: ObdConnection? = null
    private var activeEngine: Elm327Engine? = null
    private var connectJob: Job? = null
    private var autoScanJob: Job? = null
    private var tripJob: Job? = null
    private var userInitiatedDisconnect = false
    private var hasAttemptedInitialAutoConnect = false

    fun updateSettings(
        pollingIntervalMs: Long,
        autoReconnect: Boolean,
        ecuTimeoutMs: Long = this.ecuTimeoutMs,
        manufacturerProfile: ManufacturerProfile = this.manufacturerProfile,
        matchedOemProfileId: String? = this.manualOemProfileId,
        trustedAdapter: TrustedAdapterRecord? = null,
        wifiConfig: WifiConfig = this.lastWifiConfig,
        bleConfig: BleAdapterConfig = this.lastBleConfig
    ) {
        this.pollingIntervalMs = pollingIntervalMs
        this.autoReconnectEnabled = autoReconnect
        this.ecuTimeoutMs = ecuTimeoutMs
        this.manufacturerProfile = manufacturerProfile
        this.manualOemProfileId = matchedOemProfileId
        this.lastWifiConfig = wifiConfig
        this.lastBleConfig = bleConfig
        autoConnectManager?.updatePreferences(trustedAdapter, autoReconnect, wifiConfig)

        if (!hasAttemptedInitialAutoConnect && trustedAdapter != null && autoReconnect && !_isDemoMode.value) {
            hasAttemptedInitialAutoConnect = true
            runAutoConnect(force = false)
        }
    }

    fun runAutoConnect(force: Boolean = true) {
        if (autoConnectManager == null) {
            _diagnosticActionStatus.value = "Bluetooth Auto-Connect manager unavailable."
            return
        }
        if (force) {
            autoConnectManager.markManualOverride(false)
            userInitiatedDisconnect = false
        }
        managerScope.launch {
            autoConnectManager.attemptAutoConnect(forceEvenIfManualOverride = force)
        }
    }

    fun selectTrustedAdapterCandidate(device: AdapterDevice) {
        userInitiatedDisconnect = false
        autoConnectManager?.selectCandidateAndRemember(device)
            ?: connect(device, lastWifiConfig, lastBleConfig)
    }

    fun forgetTrustedAdapter() {
        autoConnectManager?.forgetTrustedAdapter()
        _diagnosticActionStatus.value = "Trusted OBD adapter cleared."
    }

    fun selectManualOemProfile(profileId: String) {
        val profile = ManufacturerProfileDatabase.findById(profileId) ?: ManufacturerProfileDatabase.GENERIC_OBD_PROFILE
        manualOemProfileId = profile.id
        manufacturerProfile = profile.legacyProfile
        _matchedOemProfile.value = profile
        val updatedVehicle = _identifiedVehicleProfile.value.copy(
            manufacturer = profile.manufacturerName,
            make = profile.manufacturerName,
            matchedOemProfileId = profile.id,
            isManualOverride = true
        )
        _identifiedVehicleProfile.value = updatedVehicle
        _requiresManualVehicleInput.value = false

        val protoEnum = oemScanner.detectProtocolEnum(_diagnosticSession.value.activeProtocol)
        _oemSelectionOutcome.value = oemSelector.selectProfile(
            vehicleProfile = updatedVehicle,
            detectedProtocol = protoEnum,
            manualOverrideProfileId = profile.id,
            legacyFallbackProfile = profile.legacyProfile
        )
        _diagnosticSession.value = _diagnosticSession.value.copy(
            matchedOemProfileName = profile.manufacturerName
        )

        managerScope.launch {
            settingsRepository?.updateMatchedOemProfileId(profile.id)
            settingsRepository?.updateManufacturerProfile(profile.legacyProfile)
            vehicleProfileStore?.saveProfile(updatedVehicle, makeActive = true)
            // Trigger Layer B discovery immediately if ECU connected
            val engine = activeEngine
            val baseDiscovery = lastSmartDiscovery
            if (engine != null && baseDiscovery != null && !_isDemoMode.value) {
                runLayerBOemDiscoveryInternal(engine, baseDiscovery, profile)
            }
        }
        _diagnosticActionStatus.value = "Loaded OEM diagnostic profile: ${profile.manufacturerName}"
    }

    fun triggerAutoIdentify() {
        val engine = activeEngine ?: run {
            _diagnosticActionStatus.value = if (_isDemoMode.value) {
                "Demo Honda Accord profile already identified."
            } else {
                "Connect to a vehicle ECU to identify VIN & OEM profile."
            }
            return
        }
        managerScope.launch {
            _diagnosticActionStatus.value = "Querying VIN (Mode 09 02 / UDS F190) & OEM profile..."
            val wasPaused = pollingService.isPaused.value
            pollingService.setPaused(true)
            try {
                val codes = lastSmartDiscovery?.supportedMode01Codes ?: _diagnosticSession.value.supportedStandardPids
                val idRes = universalVehicleId.identifyVehicle(
                    engine = engine,
                    protocolName = _diagnosticSession.value.activeProtocol,
                    supportedMode01Pids = codes,
                    existingProfile = _identifiedVehicleProfile.value
                )
                val protoEnum = oemScanner.detectProtocolEnum(_diagnosticSession.value.activeProtocol)
                val oemOutcome = oemSelector.selectProfile(
                    vehicleProfile = idRes.profile,
                    detectedProtocol = protoEnum,
                    manualOverrideProfileId = manualOemProfileId,
                    legacyFallbackProfile = manufacturerProfile
                )
                val resolvedOem = oemOutcome.selectedProfile
                val finalProfile = idRes.profile.copy(
                    matchedOemProfileId = resolvedOem.id,
                    confidence = oemOutcome.confidence
                )
                _identifiedVehicleProfile.value = finalProfile
                _matchedOemProfile.value = resolvedOem
                _oemSelectionOutcome.value = oemOutcome
                _requiresManualVehicleInput.value = idRes.requiresManualVehicleInput
                _diagnosticSession.value = _diagnosticSession.value.copy(
                    matchedOemProfileName = resolvedOem.manufacturerName,
                    supportedMode09Pids = idRes.supportedMode09Pids
                )
                vehicleProfileStore?.saveProfile(finalProfile, makeActive = true)
                _diagnosticActionStatus.value = "Identified: ${finalProfile.makeModelYear} → ${resolvedOem.manufacturerName} (${oemOutcome.confidence.label})"
            } finally {
                pollingService.setPaused(wasPaused)
            }
        }
    }

    fun triggerOemSensorDiscovery() {
        if (_isDemoMode.value) {
            _diagnosticActionStatus.value = "Demo simulation sensors are already active."
            return
        }
        val engine = activeEngine ?: run {
            _diagnosticActionStatus.value = "Connect adapter & ECU to discover OEM UDS sensors."
            return
        }
        managerScope.launch {
            _diagnosticActionStatus.value = "Running Layer A + Layer B (${_matchedOemProfile.value.manufacturerName}) sensor discovery..."
            val wasPaused = pollingService.isPaused.value
            pollingService.setPaused(true)
            try {
                val sessionId = _diagnosticSession.value.sessionId.ifBlank { "SESSION" }
                val layerA = smartDiscovery.discoverLayerAStandardPids(engine, sessionId, lastProbe0100Raw)
                val full = runLayerBOemDiscoveryInternal(engine, layerA, _matchedOemProfile.value)
                _diagnosticActionStatus.value = "Discovery complete: ${full.discoveredStandardPids.size} Std + ${full.discoveredOemSensors.size} OEM sensors active."
            } finally {
                pollingService.setPaused(wasPaused)
            }
        }
    }

    fun connect(
        device: AdapterDevice,
        wifiConfig: WifiConfig = WifiConfig(),
        bleConfig: BleAdapterConfig = BleAdapterConfig()
    ) {
        autoConnectManager?.markManualOverride(true)
        connectInternal(device, wifiConfig, bleConfig, isManualAction = true)
    }

    private fun connectInternal(
        device: AdapterDevice,
        wifiConfig: WifiConfig,
        bleConfig: BleAdapterConfig,
        isManualAction: Boolean
    ) {
        if (_isDemoMode.value) {
            appendLog(LogSeverity.INFO, "System", "Exiting Demo Mode to connect to real adapter ${device.name}")
            setDemoMode(false)
        }

        bluetoothScanner?.stopBleScan()
        userInitiatedDisconnect = false
        lastAttemptedDevice = device
        lastWifiConfig = wifiConfig
        lastBleConfig = bleConfig

        connectJob?.cancel()
        connectJob = managerScope.launch {
            performConnectionSequence(device, wifiConfig, bleConfig, isManualAction)
        }
    }

    fun retry() {
        val device = lastAttemptedDevice
        if (device == null) {
            runAutoConnect(force = true)
            return
        }
        appendLog(LogSeverity.INFO, "Manager", "Manual retry requested for ${device.name}")
        connect(device, lastWifiConfig, lastBleConfig)
    }

    fun disconnect() {
        userInitiatedDisconnect = true
        autoConnectManager?.notifyDisconnectedByUser()
        autoScanJob?.cancel()
        connectJob?.cancel()
        connectJob = null
        managerScope.launch {
            teardownActiveConnection(reason = "Disconnected by user")
        }
    }

    fun setDemoMode(enabled: Boolean) {
        if (enabled == _isDemoMode.value) return
        if (enabled) {
            userInitiatedDisconnect = true
            autoConnectManager?.markManualOverride(true)
            autoScanJob?.cancel()
            connectJob?.cancel()
            managerScope.launch {
                teardownActiveConnection(reason = "Switched to Demo Mode")
                _isDemoMode.value = true
                val demoProfile = DemoTelemetryGenerator.buildDemoVehicleProfile()
                val hondaOem = ManufacturerProfileDatabase.findById("honda") ?: ManufacturerProfileDatabase.GENERIC_OBD_PROFILE
                _matchedOemProfile.value = hondaOem
                _oemSelectionOutcome.value = oemSelector.selectProfile(
                    vehicleProfile = demoProfile,
                    detectedProtocol = DiagnosticProtocol.UDS_ISO_14229
                )
                _diagnosticSession.value = DiagnosticSession(
                    sessionId = "DEMO-${UUID.randomUUID().toString().take(6).uppercase()}",
                    startedAtMs = System.currentTimeMillis(),
                    adapterHardwareInfo = "Simulated ELM327 v2.1 (Demo)",
                    activeProtocol = "Simulated ISO 15765-4 CAN",
                    ecuVoltage = "14.2 V",
                    supportedStandardPids = ObdPidRegistry.ALL_STANDARD_PIDS.map { it.code }.toSet(),
                    supportedMode09Pids = setOf("0902", "0904", "090A"),
                    matchedOemProfileName = hondaOem.manufacturerName,
                    isDemo = true
                )
                _identifiedVehicleProfile.value = demoProfile
                _requiresManualVehicleInput.value = false
                demoGenerator.start { pollingIntervalMs }
                startTripAccumulator(isDemo = true)
                appendLog(LogSeverity.INFO, "Demo", "Demo Mode enabled — displaying simulated telemetry only.")
            }
        } else {
            _isDemoMode.value = false
            demoGenerator.stop()
            stopTripAccumulator()
            clearDiagnosticResults()
            _diagnosticSession.value = DiagnosticSession()
            _identifiedVehicleProfile.value = VehicleProfile()
            _matchedOemProfile.value = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE
            _oemSelectionOutcome.value = null
            _adapterCapabilities.value = null
            pollingService.resetReadings()
            appendLog(LogSeverity.INFO, "Demo", "Demo Mode disabled.")
        }
    }

    fun toggleLivePollingPause() {
        pollingService.setPaused(!pollingService.isPaused.value)
    }

    fun setLivePriorityPids(pids: List<ObdPid>) {
        pollingService.setPriorityPids(pids)
    }

    fun scanAllAvailableSensors() {
        rediscoverSensors()
    }

    fun rediscoverSensors() {
        if (_isDemoMode.value) {
            _diagnosticActionStatus.value = "All simulated Demo sensors are active."
            return
        }
        val engine = activeEngine
        if (engine == null) {
            _diagnosticActionStatus.value = "Connect an ELM327 adapter before discovering sensors."
            return
        }
        managerScope.launch {
            diagnosticOperationMutex.withLock {
                _diagnosticActionStatus.value = "Rediscovering Mode 01 bitmaps (0100–01E0) & OEM sensors..."
                val wasPaused = pollingService.isPaused.value
                pollingService.setPaused(true)
                try {
                    smartDiscovery.clearCache()
                    lastProbe0100Raw = null
                    val sessionId = _diagnosticSession.value.sessionId.ifBlank { "SESSION" }
                    val layerA = smartDiscovery.discoverLayerAStandardPids(engine, sessionId, initial0100Raw = null)
                    val full = runLayerBOemDiscoveryInternal(engine, layerA, _matchedOemProfile.value)
                    val sampled = pollingService.scanAllSupportedOnce(engine, full.supportedMode01Codes)
                    _diagnosticSession.value = _diagnosticSession.value.copy(
                        supportedStandardPids = full.supportedMode01Codes,
                        unsupportedStandardPids = full.unsupportedStandardPids.map { it.code }.toSet()
                    )
                    pollingService.startPolling(
                        engine = engine,
                        supportedPidHints = full.supportedMode01Codes,
                        refreshIntervalMsProvider = { pollingIntervalMs },
                        onConnectionLost = { err -> handleUnexpectedDisconnect(err) }
                    )
                    val stdSupported = sampled.count { it.availability == SensorAvailability.SUPPORTED }
                    _diagnosticActionStatus.value = "Sensor discovery complete: $stdSupported Std + ${full.discoveredOemSensors.size} OEM sensors active."
                } finally {
                    pollingService.setPaused(wasPaused)
                }
            }
        }
    }

    fun verifyFuelLevelNow() {
        if (_isManualFuelVerificationInProgress.value) return
        if (_isDemoMode.value) {
            _diagnosticActionStatus.value = "Fuel Level (012F) is active in Demo Simulation."
            return
        }
        val engine = activeEngine
        if (engine == null) {
            _diagnosticActionStatus.value = "Connect an ELM327 adapter and ECU to verify PID 012F."
            return
        }
        managerScope.launch {
            diagnosticOperationMutex.withLock {
                _isManualFuelVerificationInProgress.value = true
                _diagnosticActionStatus.value = "Sending controlled verification request 012F (Fuel Level)..."
                val wasPaused = pollingService.isPaused.value
                pollingService.setPaused(true)
                try {
                    val diag = pollingService.verifyFuelLevelOnce(engine)
                    val reading = diag.reading
                    _diagnosticActionStatus.value = if (
                        reading.availability == SensorAvailability.SUPPORTED && reading.value != null
                    ) {
                        val byteAHex = diag.byteA?.let { "0x%02X".format(it) } ?: "?"
                        "012F Verified: ${"%.1f".format(java.util.Locale.US, reading.value)}% (Byte A=$byteAHex)"
                    } else {
                        "012F Check: ${reading.discoveryMethod} (Raw: ${diag.rawResponseText})"
                    }
                } finally {
                    _isManualFuelVerificationInProgress.value = false
                    pollingService.setPaused(wasPaused)
                }
            }
        }
    }

    fun runAutoScanAll() {
        if (_isAutoScanRunning.value) return
        autoScanJob?.cancel()
        autoScanJob = managerScope.launch {
            _isAutoScanRunning.value = true
            _autoScanSteps.value = SmartAutoScanCoordinator.INITIAL_STEPS
            _diagnosticActionStatus.value = "Running 15-stage Universal OEM Smart Auto Scan..."
            try {
                if (_isDemoMode.value) {
                    val outcome = autoScanCoordinator.runDemoScan(
                        existingProfile = _identifiedVehicleProfile.value,
                        currentReadings = sensorReadings.value
                    ) { steps, _ ->
                        _autoScanSteps.value = steps
                    }
                    applyAutoScanOutcome(outcome)
                    _diagnosticActionStatus.value = "Demo Auto Scan complete — Report ${outcome.report.reportId} generated."
                } else {
                    val engine = activeEngine
                    if (engine == null) {
                        val failed = SmartAutoScanCoordinator.INITIAL_STEPS.toMutableList()
                        failed[0] = failed[0].copy(
                            status = ScanStepStatus.FAILED,
                            detail = "No adapter/ECU connected. Connect ELM327 or enable Demo Mode."
                        )
                        _autoScanSteps.value = failed
                        _diagnosticActionStatus.value = "Auto Scan halted: adapter not connected."
                        return@launch
                    }

                    val outcome = autoScanCoordinator.runFullRealScan(
                        engine = engine,
                        pollingService = pollingService,
                        sessionKey = _diagnosticSession.value.sessionId.ifBlank { "REAL" },
                        adapterInfo = _diagnosticSession.value.adapterHardwareInfo,
                        adapterCapabilities = _adapterCapabilities.value,
                        protocolString = _diagnosticSession.value.activeProtocol,
                        initial0100Raw = lastProbe0100Raw,
                        existingProfile = _identifiedVehicleProfile.value,
                        manualOemProfileId = manualOemProfileId,
                        legacyFallbackProfile = manufacturerProfile,
                        ecuTimeoutMs = ecuTimeoutMs
                    ) { steps, _ ->
                        _autoScanSteps.value = steps
                    }
                    applyAutoScanOutcome(outcome)
                    _diagnosticActionStatus.value = "Auto Scan complete (${outcome.oemSelection.selectedProfile.manufacturerName}) — ${outcome.report.modulesScannedCount}/${outcome.report.totalModulesTarget} modules scanned."
                }
            } catch (_: CancellationException) {
                _diagnosticActionStatus.value = "Auto Scan cancelled by user."
            } catch (e: Exception) {
                _diagnosticActionStatus.value = "Auto Scan failed: ${e.message}"
                appendLog(LogSeverity.ERROR, "AutoScan", e.message ?: "Unknown scan failure")
            } finally {
                _isAutoScanRunning.value = false
            }
        }
    }

    fun cancelAutoScan() {
        autoScanJob?.cancel()
        autoScanJob = null
        _isAutoScanRunning.value = false
    }

    fun runFullEcuScan() {
        if (_isDemoMode.value) {
            _ecuModuleResults.value = DemoTelemetryGenerator.buildDemoEcuModules()
            rebuildHealthReportSnapshot()
            _diagnosticActionStatus.value = "Demo Multi-ECU scan populated."
            return
        }
        val engine = activeEngine ?: run {
            _diagnosticActionStatus.value = "Connect to a vehicle ECU to scan modules."
            return
        }
        val oem = _matchedOemProfile.value
        managerScope.launch {
            _diagnosticActionStatus.value = "Scanning ${oem.manufacturerName} ECU modules..."
            val wasPaused = pollingService.isPaused.value
            pollingService.setPaused(true)
            try {
                val results = oemScanner.scanAllModules(
                    engine = engine,
                    protocolString = _diagnosticSession.value.activeProtocol,
                    oemProfile = oem,
                    adapterCapabilities = _adapterCapabilities.value,
                    timeoutMs = ecuTimeoutMs
                )
                _ecuModuleResults.value = results
                rebuildHealthReportSnapshot()
                val ok = results.count { it.status == EcuModuleStatus.FOUND_AND_SCANNED }
                _diagnosticActionStatus.value = "ECU Scan (${oem.manufacturerName}) complete: $ok/${results.size} modules scanned."
            } finally {
                pollingService.setPaused(wasPaused)
            }
        }
    }

    fun refreshEcuIoMonitor() {
        managerScope.launch {
            val proto = oemScanner.detectProtocolEnum(_diagnosticSession.value.activeProtocol)
            val legacyProf = _matchedOemProfile.value.legacyProfile
            if (_isDemoMode.value) {
                _ecuIoParameters.value = ioMonitor.monitorReadOnlyInputs(
                    engine = null,
                    readings = sensorReadings.value,
                    checkEngineStatus = _checkEngineStatus.value,
                    protocol = proto,
                    manufacturerProfile = legacyProf,
                    isDemoMode = true
                )
                return@launch
            }
            val engine = activeEngine
            val wasPaused = pollingService.isPaused.value
            if (engine != null) pollingService.setPaused(true)
            try {
                _ecuIoParameters.value = ioMonitor.monitorReadOnlyInputs(
                    engine = engine,
                    readings = sensorReadings.value,
                    checkEngineStatus = _checkEngineStatus.value,
                    protocol = proto,
                    manufacturerProfile = legacyProf,
                    isDemoMode = false
                )
            } finally {
                if (engine != null) pollingService.setPaused(wasPaused)
            }
        }
    }

    fun readAllDtcsAndCheckEngine() {
        if (_isDemoMode.value) {
            _storedDtcs.value = DemoTelemetryGenerator.buildDemoStoredDtcs()
            _pendingDtcs.value = DemoTelemetryGenerator.buildDemoPendingDtcs()
            _permanentDtcs.value = emptyList()
            _checkEngineStatus.value = DemoTelemetryGenerator.buildDemoCheckEngineStatus()
            rebuildHealthReportSnapshot()
            _diagnosticActionStatus.value = "Loaded Demo fault codes & readiness monitors."
            return
        }
        val engine = activeEngine ?: run {
            _diagnosticActionStatus.value = "Connect adapter to read vehicle DTCs."
            return
        }
        val oem = _matchedOemProfile.value
        managerScope.launch {
            _diagnosticActionStatus.value = "Reading Stored (03), Pending (07), Permanent (0A) & Readiness (0101)..."
            val wasPaused = pollingService.isPaused.value
            pollingService.setPaused(true)
            try {
                val protoEnum = oemScanner.detectProtocolEnum(_diagnosticSession.value.activeProtocol)
                val ceRes = engine.executeCommand("0101", timeoutMs = ecuTimeoutMs).getOrNull()
                val ceDecoded = if (ceRes is ElmResponseParseResult.Success) {
                    ReadinessDecoder.decodePid0101(ceRes.cleanedPayload)
                } else null
                val ce = ceDecoded ?: CheckEngineStatus(
                    emissionsReadyVerdict = "Unavailable — ECU did not respond to 0101"
                )

                val r03 = engine.executeCommand("03", timeoutMs = ecuTimeoutMs).getOrNull()
                val stored03 = if (r03 is ElmResponseParseResult.Success) {
                    DtcDecoder.decodeObdDtcResponse(r03.lines, 0x43, DtcStatusType.STORED, ce.milOn)
                        .map { it.copy(info = DtcDatabase.lookup(it.code, oem)) }
                } else emptyList()

                val kwp18Dtcs = if (protoEnum == DiagnosticProtocol.KWP2000 &&
                    oem.id == com.obdautopro.ai.data.obd.ChevroletSiriusD42Profile.PROFILE_ID
                ) {
                    val r18 = engine.executeCommand("1800FF00", timeoutMs = ecuTimeoutMs).getOrNull()
                    if (r18 is ElmResponseParseResult.Success) {
                        com.obdautopro.ai.data.obd.ChevroletSiriusD42Profile.decodeKwp18Dtcs(r18.lines, oem)
                    } else emptyList()
                } else emptyList()

                val stored = (stored03 + kwp18Dtcs).distinctBy { it.code }

                val r07 = engine.executeCommand("07", timeoutMs = ecuTimeoutMs).getOrNull()
                val pending = if (r07 is ElmResponseParseResult.Success) {
                    DtcDecoder.decodeObdDtcResponse(r07.lines, 0x47, DtcStatusType.PENDING)
                        .map { it.copy(info = DtcDatabase.lookup(it.code, oem)) }
                } else emptyList()

                val r0A = engine.executeCommand("0A", timeoutMs = ecuTimeoutMs).getOrNull()
                val permanent = if (r0A is ElmResponseParseResult.Success) {
                    DtcDecoder.decodeObdDtcResponse(r0A.lines, 0x4A, DtcStatusType.PERMANENT)
                        .map { it.copy(info = DtcDatabase.lookup(it.code, oem)) }
                } else emptyList()

                lastDtcScanSucceeded = r03 is ElmResponseParseResult.Success ||
                    r07 is ElmResponseParseResult.Success ||
                    r0A is ElmResponseParseResult.Success ||
                    kwp18Dtcs.isNotEmpty()

                _storedDtcs.value = stored
                _pendingDtcs.value = pending
                _permanentDtcs.value = permanent
                _checkEngineStatus.value = ce.copy(
                    storedCount = stored.size,
                    pendingCount = pending.size,
                    permanentCount = permanent.size,
                    freezeFrameAvailable = _freezeFrameData.value.available
                )
                recordDtcHistory(stored + pending + permanent, action = "DETECTED")
                rebuildHealthReportSnapshot()
                _diagnosticActionStatus.value = if (lastDtcScanSucceeded) {
                    "DTC Scan complete: ${stored.size} stored, ${pending.size} pending, ${permanent.size} permanent DTC(s)."
                } else {
                    "DTC Scan unavailable: ECU did not respond to Mode 03/07/0A."
                }
            } finally {
                pollingService.setPaused(wasPaused)
            }
        }
    }

    fun clearStoredAndPendingDtcs() {
        if (_clearDtcStatus.value.isInProgress) return

        if (_isDemoMode.value) {
            _clearDtcStatus.value = ClearDtcStatus.CLEARED_CONFIRMED
            _storedDtcs.value = emptyList()
            _pendingDtcs.value = emptyList()
            _checkEngineStatus.value = DemoTelemetryGenerator.buildDemoCheckEngineStatus().copy(
                milOn = false,
                ecuDtcCount = 0,
                storedCount = 0,
                pendingCount = 0,
                emissionsReadyVerdict = "Demo DTCs cleared (Mode 04 simulation) — Readiness monitors reset.",
                isEmissionsReady = false
            )
            _lastClearDtcResult.value = ClearDtcResult(
                status = ClearDtcStatus.CLEARED_CONFIRMED,
                message = "Demo Stored & Pending DTCs cleared (simulated).",
                acceptedEcus = listOf("7E8")
            )
            rebuildHealthReportSnapshot()
            _diagnosticActionStatus.value = "Demo Stored & Pending DTCs cleared."
            return
        }

        val engine = activeEngine
        if (engine == null) {
            val msg = "No adapter/ECU connection — connect to clear DTCs."
            _clearDtcStatus.value = ClearDtcStatus.NO_COMMUNICATION
            _lastClearDtcResult.value = ClearDtcResult(ClearDtcStatus.NO_COMMUNICATION, msg)
            _diagnosticActionStatus.value = msg
            return
        }

        managerScope.launch {
            val previouslyFound = _storedDtcs.value + _pendingDtcs.value
            val protoEnum = oemScanner.detectProtocolEnum(_diagnosticSession.value.activeProtocol)
            val result = clearDtcCoordinator.executeClearDtcs(
                engine = engine,
                diagnosticMutex = diagnosticOperationMutex,
                pausePolling = {
                    val prev = pollingService.isPaused.value
                    pollingService.setPaused(true)
                    prev
                },
                restorePolling = { prev -> pollingService.setPaused(prev) },
                oemProfile = _matchedOemProfile.value,
                protocol = protoEnum,
                ecuTimeoutMs = ecuTimeoutMs,
                onStatusChanged = { status, msg ->
                    _clearDtcStatus.value = status
                    _diagnosticActionStatus.value = msg
                },
                onEcuAcceptedMarkHistory = { acceptedEcus ->
                    recordDtcHistory(previouslyFound, action = "CLEARED")
                    appendLog(
                        LogSeverity.WARNING,
                        "DTC",
                        "ECU (${acceptedEcus.joinToString(", ")}) accepted Mode 04 (0x44). Verifying cleared state..."
                    )
                },
                onVerificationScanComplete = { snapshot ->
                    lastDtcScanSucceeded = snapshot.scanSucceeded
                    _storedDtcs.value = snapshot.storedDtcs
                    _pendingDtcs.value = snapshot.pendingDtcs
                    _permanentDtcs.value = snapshot.permanentDtcs
                    _checkEngineStatus.value = snapshot.checkEngineStatus.copy(
                        freezeFrameAvailable = _freezeFrameData.value.available
                    )
                    rebuildHealthReportSnapshot()
                }
            )
            _clearDtcStatus.value = result.status
            _lastClearDtcResult.value = result
            _diagnosticActionStatus.value = result.message
        }
    }

    fun readFreezeFrame() {
        if (_isDemoMode.value) {
            _freezeFrameData.value = DemoTelemetryGenerator.buildDemoFreezeFrame()
            return
        }
        val engine = activeEngine ?: run {
            _diagnosticActionStatus.value = "Connect adapter to read Freeze Frame."
            return
        }
        managerScope.launch {
            _diagnosticActionStatus.value = "Reading Freeze Frame (Mode 02)..."
            val wasPaused = pollingService.isPaused.value
            pollingService.setPaused(true)
            try {
                val ff = FreezeFrameDecoder.readFreezeFrame(engine)
                _freezeFrameData.value = ff
                _checkEngineStatus.value = _checkEngineStatus.value.copy(freezeFrameAvailable = ff.available)
                rebuildHealthReportSnapshot()
                _diagnosticActionStatus.value = ff.note
            } finally {
                pollingService.setPaused(wasPaused)
            }
        }
    }

    fun readMode06() {
        if (_isDemoMode.value) {
            _mode06Results.value = DemoTelemetryGenerator.buildDemoMode06()
            return
        }
        val engine = activeEngine ?: run {
            _diagnosticActionStatus.value = "Connect adapter to read Mode 06 monitors."
            return
        }
        managerScope.launch {
            _diagnosticActionStatus.value = "Reading Mode 06 On-Board Monitoring tests..."
            val wasPaused = pollingService.isPaused.value
            pollingService.setPaused(true)
            try {
                val results = Mode06Decoder.readSupportedTests(engine)
                _mode06Results.value = results
                rebuildHealthReportSnapshot()
                _diagnosticActionStatus.value = if (results.isEmpty()) {
                    "ECU returned no supported Mode 06 test data."
                } else {
                    "Loaded ${results.size} Mode 06 monitor test(s)."
                }
            } finally {
                pollingService.setPaused(wasPaused)
            }
        }
    }

    fun runAiAnalysis(language: AiLanguage) {
        managerScope.launch {
            _isAnalyzingAi.value = true
            try {
                val input = DiagnosticAnalysisInput(
                    vehicleProfile = _identifiedVehicleProfile.value,
                    storedDtcs = _storedDtcs.value,
                    pendingDtcs = _pendingDtcs.value,
                    permanentDtcs = _permanentDtcs.value,
                    checkEngineStatus = _checkEngineStatus.value,
                    freezeFrameData = _freezeFrameData.value,
                    mode06Results = _mode06Results.value,
                    moduleResults = _ecuModuleResults.value,
                    liveReadings = sensorReadings.value.values.toList(),
                    isDemoMode = _isDemoMode.value,
                    language = language
                )
                val analysis = aiAnalysisRepository.analyzeDiagnostics(input)
                _aiAnalysis.value = analysis
                _latestHealthReport.value = _latestHealthReport.value?.copy(
                    aiSummary = analysis.faultCombinationSummary
                )
            } finally {
                _isAnalyzingAi.value = false
            }
        }
    }

    fun updateManualVehicleProfile(profile: VehicleProfile) {
        val matched = ManufacturerProfileDatabase.findById(profile.matchedOemProfileId)
            ?: ManufacturerProfileDatabase.findByManufacturerName(profile.manufacturer)
            ?: ManufacturerProfileDatabase.findByManufacturerName(profile.make)
            ?: _matchedOemProfile.value

        val updated = profile.copy(
            isManualOverride = true,
            matchedOemProfileId = matched.id
        )
        _identifiedVehicleProfile.value = updated
        _matchedOemProfile.value = matched
        _requiresManualVehicleInput.value = false
        _diagnosticSession.value = _diagnosticSession.value.copy(matchedOemProfileName = matched.manufacturerName)

        managerScope.launch {
            settingsRepository?.updateMatchedOemProfileId(matched.id)
            vehicleProfileStore?.saveProfile(updated, makeActive = true)
            val engine = activeEngine
            val baseDiscovery = lastSmartDiscovery
            if (engine != null && baseDiscovery != null && !_isDemoMode.value) {
                runLayerBOemDiscoveryInternal(engine, baseDiscovery, matched)
            }
        }
    }

    fun dismissDiagnosticStatus() {
        _diagnosticActionStatus.value = null
    }

    suspend fun sendDiagnosticCommand(rawCommand: String): Result<String> {
        if (_isDemoMode.value) {
            return Result.failure(IllegalStateException("Raw AT/OBD commands require a real ELM327 adapter (not Demo Mode)."))
        }
        val engine = activeEngine
            ?: return Result.failure(IllegalStateException("Adapter is not initialized."))

        val result = engine.executeCommand(rawCommand, timeoutMs = 4000L)
        return result.map { parsed ->
            when (parsed) {
                is ElmResponseParseResult.Success -> parsed.cleanedPayload
                is ElmResponseParseResult.ElmError -> "ELM ERROR: ${parsed.errorCode}"
                is ElmResponseParseResult.Timeout -> "ECU TIMEOUT (${parsed.timeoutMs}ms)"
                ElmResponseParseResult.Empty -> "(No response)"
            }
        }
    }

    fun resetTrip() {
        val activeNow = _isDemoMode.value || _ecuState.value is EcuState.EcuConnected
        _tripSession.value = TripSession(
            isActive = activeNow,
            startedAtMs = if (activeNow) System.currentTimeMillis() else 0L,
            isSimulated = _isDemoMode.value
        )
    }

    fun clearLogs() {
        _connectionLogs.value = emptyList()
    }

    private suspend fun runLayerBOemDiscoveryInternal(
        engine: Elm327Engine,
        baseDiscovery: SmartDiscoveryResult,
        oemProfile: OemManufacturerProfile
    ): SmartDiscoveryResult {
        val protoEnum = oemScanner.detectProtocolEnum(_diagnosticSession.value.activeProtocol)
        val full = smartDiscovery.discoverLayerBOemSensors(
            engine = engine,
            oemProfile = oemProfile,
            protocol = protoEnum,
            adapterCapabilities = _adapterCapabilities.value,
            baseResult = baseDiscovery,
            timeoutMs = ecuTimeoutMs
        )
        lastSmartDiscovery = full
        pollingService.seedSmartDiscovery(full)
        return full
    }

    private suspend fun applyAutoScanOutcome(outcome: SmartAutoScanOutcome) {
        _identifiedVehicleProfile.value = outcome.vehicleProfile
        _matchedOemProfile.value = outcome.oemSelection.selectedProfile
        _oemSelectionOutcome.value = outcome.oemSelection
        _requiresManualVehicleInput.value = outcome.requiresManualVehicleInput
        _ecuModuleResults.value = outcome.moduleResults
        _storedDtcs.value = outcome.storedDtcs
        _pendingDtcs.value = outcome.pendingDtcs
        _permanentDtcs.value = outcome.permanentDtcs
        _checkEngineStatus.value = outcome.checkEngineStatus
        _freezeFrameData.value = outcome.freezeFrameData
        _mode06Results.value = outcome.mode06Results
        _ecuIoParameters.value = outcome.ecuIoParameters
        _latestHealthReport.value = outcome.report
        lastDtcScanSucceeded = outcome.report.dtcScanSucceeded
        _diagnosticSession.value = _diagnosticSession.value.copy(
            ecuVoltage = outcome.ecuVoltage,
            supportedStandardPids = outcome.supportedMode01Codes,
            supportedMode09Pids = outcome.supportedMode09Codes,
            matchedOemProfileName = outcome.oemSelection.selectedProfile.manufacturerName
        )

        vehicleProfileStore?.saveProfile(outcome.vehicleProfile, makeActive = true)
        recordDtcHistory(outcome.storedDtcs + outcome.pendingDtcs + outcome.permanentDtcs, action = "DETECTED")
        diagnosticHistoryStore?.saveHealthReportSummary(outcome.report)
    }

    private fun rebuildHealthReportSnapshot() {
        val adapterText = if (_isDemoMode.value) {
            "Simulated ELM327 v2.1 (Demo)"
        } else {
            _diagnosticSession.value.adapterHardwareInfo
        }
        val report = autoScanCoordinator.buildHealthReport(
            vehicleProfile = _identifiedVehicleProfile.value,
            adapterInfo = adapterText,
            moduleResults = _ecuModuleResults.value,
            storedDtcs = _storedDtcs.value,
            pendingDtcs = _pendingDtcs.value,
            permanentDtcs = _permanentDtcs.value,
            checkEngineStatus = _checkEngineStatus.value,
            freezeFrameData = _freezeFrameData.value,
            mode06Results = _mode06Results.value,
            sensorSnapshot = sensorReadings.value.values.toList(),
            isDemo = _isDemoMode.value,
            dtcScanSucceeded = if (_isDemoMode.value) true else lastDtcScanSucceeded
        ).copy(aiSummary = _aiAnalysis.value?.faultCombinationSummary.orEmpty())
        _latestHealthReport.value = report
        managerScope.launch {
            diagnosticHistoryStore?.saveHealthReportSummary(report)
        }
    }

    private fun recordDtcHistory(dtcs: List<DetectedDtc>, action: String) {
        if (dtcs.isEmpty()) return
        val now = System.currentTimeMillis()
        val entries = dtcs.map {
            DtcHistoryEntry(
                code = it.code,
                ecuSource = it.ecuSource,
                statusType = it.statusType,
                timestampMs = now,
                action = action
            )
        }
        managerScope.launch {
            diagnosticHistoryStore?.appendDtcEvents(entries)
        }
    }

    private suspend fun performConnectionSequence(
        device: AdapterDevice,
        wifiConfig: WifiConfig,
        bleConfig: BleAdapterConfig,
        isManualAction: Boolean
    ) {
        teardownActiveConnection(reason = null)

        _activeAdapter.value = device
        _connectionState.value = ConnectionState.Connecting(device.name)
        _ecuState.value = EcuState.Disconnected
        appendLog(LogSeverity.INFO, device.type.shortLabel, "Connecting to ${device.name} (${device.address})...")

        val connection = connectionFactory(device, wifiConfig, bleConfig)
        activeConnection = connection

        val linkResult = connection.connect()
        if (linkResult.isFailure) {
            val msg = linkResult.exceptionOrNull()?.message ?: "Adapter connection failed"
            _connectionState.value = ConnectionState.Error(msg)
            _ecuState.value = EcuState.Disconnected
            appendLog(LogSeverity.ERROR, device.type.shortLabel, msg)
            activeConnection = null
            return
        }

        _connectionState.value = ConnectionState.Connected(device.name, device.type)
        appendLog(LogSeverity.SUCCESS, device.type.shortLabel, "Physical adapter connected. Starting ELM327 initialization...")

        val engine = Elm327Engine(connection) { severity, msg ->
            appendLog(severity, "ELM327", msg)
        }
        activeEngine = engine

        _ecuState.value = EcuState.InitializingAdapter
        val initResult = engine.initializeAdapter()
        if (initResult.isFailure) {
            val msg = initResult.exceptionOrNull()?.message ?: "ELM327 initialization failed"
            _ecuState.value = EcuState.EcuError(msg)
            _diagnosticSession.value = DiagnosticSession(adapterType = device.type, lastError = msg)
            appendLog(LogSeverity.ERROR, "ELM327", msg)
            return
        }

        val adapterId = initResult.getOrThrow()
        // Inspect real adapter hardware capabilities
        val capabilities = capabilityManager.detectCapabilities(
            engine = engine,
            adapterName = device.name,
            firmwareVersion = adapterId,
            adapterType = device.type
        )
        _adapterCapabilities.value = capabilities
        capabilities.warnings.forEach { warn ->
            appendLog(LogSeverity.WARNING, "AdapterCap", warn)
        }

        _ecuState.value = EcuState.DetectingProtocol
        appendLog(LogSeverity.INFO, "ECU", "Probing vehicle ECU (0100) and detecting protocol...")

        val ecuResult = engine.detectVehicleEcu(adapterId)
        if (ecuResult.isFailure) {
            val msg = ecuResult.exceptionOrNull()?.message ?: "Unable to communicate with vehicle ECU"
            _ecuState.value = EcuState.EcuError(msg)
            _diagnosticSession.value = DiagnosticSession(
                adapterType = device.type,
                adapterHardwareInfo = adapterId,
                adapterCapabilities = capabilities,
                lastError = msg
            )
            appendLog(LogSeverity.ERROR, "ECU", msg)
            return
        }

        val ecuInfo = ecuResult.getOrThrow()
        lastProbe0100Raw = ecuInfo.supportedPidProbeRaw
        val sessionId = UUID.randomUUID().toString().take(8).uppercase()

        // Layer A: Automatic Standard PID discovery across 0100..01C0
        val layerA = smartDiscovery.discoverLayerAStandardPids(
            engine = engine,
            sessionKey = sessionId,
            initial0100Raw = ecuInfo.supportedPidProbeRaw
        )

        // Universal Vehicle Identification (Mode 09 + UDS F190 fallback + 0151 Fuel)
        val idResult = universalVehicleId.identifyVehicle(
            engine = engine,
            protocolName = ecuInfo.protocolDescription,
            supportedMode01Pids = layerA.supportedMode01Codes,
            existingProfile = _identifiedVehicleProfile.value
        )

        val protoEnum = oemScanner.detectProtocolEnum(ecuInfo.protocolDescription)
        val oemOutcome = oemSelector.selectProfile(
            vehicleProfile = idResult.profile,
            detectedProtocol = protoEnum,
            manualOverrideProfileId = manualOemProfileId,
            legacyFallbackProfile = manufacturerProfile
        )
        val resolvedOem = oemOutcome.selectedProfile
        val finalVehicleProfile = idResult.profile.copy(
            matchedOemProfileId = resolvedOem.id,
            confidence = oemOutcome.confidence
        )

        _identifiedVehicleProfile.value = finalVehicleProfile
        _matchedOemProfile.value = resolvedOem
        _oemSelectionOutcome.value = oemOutcome
        _requiresManualVehicleInput.value = idResult.requiresManualVehicleInput
        vehicleProfileStore?.saveProfile(finalVehicleProfile, makeActive = true)

        // Layer B: OEM UDS 0x22 sensor discovery
        val fullDiscovery = smartDiscovery.discoverLayerBOemSensors(
            engine = engine,
            oemProfile = resolvedOem,
            protocol = protoEnum,
            adapterCapabilities = capabilities,
            baseResult = layerA,
            timeoutMs = ecuTimeoutMs
        )
        lastSmartDiscovery = fullDiscovery
        pollingService.seedSmartDiscovery(fullDiscovery)

        val voltage = engine.readAdapterVoltage() ?: "--"

        _ecuState.value = EcuState.EcuConnected(
            adapterVersion = ecuInfo.adapterIdentity,
            protocolName = ecuInfo.protocolDescription
        )

        _diagnosticSession.value = DiagnosticSession(
            sessionId = sessionId,
            startedAtMs = System.currentTimeMillis(),
            adapterType = device.type,
            adapterHardwareInfo = ecuInfo.adapterIdentity,
            activeProtocol = ecuInfo.protocolDescription,
            ecuVoltage = voltage,
            supportedStandardPids = fullDiscovery.supportedMode01Codes,
            unsupportedStandardPids = fullDiscovery.unsupportedStandardPids.map { it.code }.toSet(),
            supportedMode09Pids = idResult.supportedMode09Pids,
            matchedOemProfileName = resolvedOem.manufacturerName,
            adapterCapabilities = capabilities,
            isDemo = false
        )

        // Remember successful adapter as trusted!
        autoConnectManager?.notifyConnectedSuccess(device)

        appendLog(
            LogSeverity.SUCCESS,
            "VehicleID",
            "VIN: ${finalVehicleProfile.vin.ifBlank { "Unavailable" }} | OEM: ${resolvedOem.manufacturerName} (${oemOutcome.confidence.label}) | ${fullDiscovery.discoveredStandardPids.size} Std + ${fullDiscovery.discoveredOemSensors.size} OEM sensors"
        )

        startTripAccumulator(isDemo = false)
        pollingService.startPolling(
            engine = engine,
            supportedPidHints = fullDiscovery.supportedMode01Codes,
            refreshIntervalMsProvider = { pollingIntervalMs },
            onConnectionLost = { err ->
                handleUnexpectedDisconnect(err)
            }
        )
    }

    private fun handleUnexpectedDisconnect(error: Throwable) {
        appendLog(LogSeverity.ERROR, "Link", "Adapter link lost: ${error.message}")
        managerScope.launch {
            teardownActiveConnection(reason = null)
            _connectionState.value = ConnectionState.Error(
                message = error.message ?: "Adapter connection lost",
                canRetry = true
            )

            val device = lastAttemptedDevice
            if (!userInitiatedDisconnect && autoReconnectEnabled && device != null) {
                appendLog(LogSeverity.INFO, "Reconnect", "Auto-reconnect scheduled for ${device.name} in 3s...")
                delay(3000L)
                if (!userInitiatedDisconnect && !_isDemoMode.value) {
                    performConnectionSequence(device, lastWifiConfig, lastBleConfig, isManualAction = false)
                }
            }
        }
    }

    private suspend fun teardownActiveConnection(reason: String?) {
        autoScanJob?.cancel()
        pollingService.resetReadings()
        smartDiscovery.clearCache()
        stopTripAccumulator()
        activeEngine = null
        lastProbe0100Raw = null
        lastSmartDiscovery = null
        runCatching { activeConnection?.disconnect() }
        activeConnection = null
        _ecuState.value = EcuState.Disconnected
        _connectionState.value = ConnectionState.Disconnected
        _diagnosticSession.value = DiagnosticSession()
        _clearDtcStatus.value = ClearDtcStatus.IDLE
        _lastClearDtcResult.value = null
        if (reason != null) {
            appendLog(LogSeverity.INFO, "Manager", reason)
        }
    }

    private fun clearDiagnosticResults() {
        _storedDtcs.value = emptyList()
        _pendingDtcs.value = emptyList()
        _permanentDtcs.value = emptyList()
        _checkEngineStatus.value = CheckEngineStatus()
        _freezeFrameData.value = FreezeFrameData()
        _mode06Results.value = emptyList()
        _ecuModuleResults.value = emptyList()
        _ecuIoParameters.value = emptyList()
        _latestHealthReport.value = null
        _aiAnalysis.value = null
        _autoScanSteps.value = SmartAutoScanCoordinator.INITIAL_STEPS
        _clearDtcStatus.value = ClearDtcStatus.IDLE
        _lastClearDtcResult.value = null
    }

    private fun startTripAccumulator(isDemo: Boolean) {
        stopTripAccumulator()
        val startMs = System.currentTimeMillis()
        _tripSession.value = TripSession(
            isActive = true,
            startedAtMs = startMs,
            isSimulated = isDemo
        )

        tripJob = managerScope.launch {
            var lastSampleMs = System.currentTimeMillis()
            var speedSamples = 0
            var speedSum = 0.0

            while (isActive) {
                delay(1000L)
                val now = System.currentTimeMillis()
                val deltaHours = (now - lastSampleMs) / 3_600_000.0
                lastSampleMs = now

                val readings = sensorReadings.value
                val speedReading = readings[ObdPidRegistry.SPEED.code]
                val rpmReading = readings[ObdPidRegistry.RPM.code]

                val speedKmh = if (speedReading?.availability == SensorAvailability.SUPPORTED) {
                    speedReading.value ?: 0.0
                } else {
                    0.0
                }
                val rpm = if (rpmReading?.availability == SensorAvailability.SUPPORTED) {
                    rpmReading.value ?: 0.0
                } else {
                    0.0
                }

                speedSamples++
                speedSum += speedKmh

                val prev = _tripSession.value
                val isMoving = speedKmh > 1.5
                _tripSession.value = prev.copy(
                    isActive = true,
                    elapsedSeconds = (now - prev.startedAtMs) / 1000L,
                    distanceKm = prev.distanceKm + (speedKmh * deltaHours),
                    averageSpeedKmh = speedSum / speedSamples,
                    maxSpeedKmh = maxOf(prev.maxSpeedKmh, speedKmh),
                    maxRpm = maxOf(prev.maxRpm, rpm),
                    drivingSeconds = prev.drivingSeconds + if (isMoving) 1L else 0L,
                    idleSeconds = prev.idleSeconds + if (!isMoving && rpm > 300.0) 1L else 0L,
                    isSimulated = isDemo
                )
            }
        }
    }

    private fun stopTripAccumulator() {
        tripJob?.cancel()
        tripJob = null
        _tripSession.value = _tripSession.value.copy(isActive = false)
    }

    private fun appendLog(severity: LogSeverity, source: String, message: String) {
        val entry = ConnectionLogEntry(
            timestampMs = System.currentTimeMillis(),
            severity = severity,
            source = source,
            message = message
        )
        val current = _connectionLogs.value
        val trimmed = if (current.size >= 200) current.drop(current.size - 199) else current
        _connectionLogs.value = trimmed + entry
    }
}
