package com.obdautopro.ai.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.OemProfileSelectionOutcome
import com.obdautopro.ai.data.repository.AppSettings
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AutoConnectState
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.DiagnosticSession
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.ScanStep
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.domain.usecases.DisconnectAdapterUseCase
import com.obdautopro.ai.domain.usecases.RetryConnectionUseCase
import com.obdautopro.ai.domain.usecases.ToggleDemoModeUseCase
import com.obdautopro.ai.services.SmartAutoScanCoordinator
import com.obdautopro.ai.utils.UnitSystem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val ecuState: EcuState = EcuState.Disconnected,
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val activeAdapter: AdapterDevice? = null,
    val diagnosticSession: DiagnosticSession = DiagnosticSession(),
    val sensorReadings: Map<String, SensorReading> = emptyMap(),
    val vehicleProfile: VehicleProfile = VehicleProfile(),
    val matchedOemProfile: OemManufacturerProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
    val oemSelectionOutcome: OemProfileSelectionOutcome? = null,
    val adapterCapabilities: AdapterCapabilities? = null,
    val autoConnectState: AutoConnectState = AutoConnectState(),
    val requiresManualVehicleInput: Boolean = false,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val isDemoMode: Boolean = false,
    val autoScanSteps: List<ScanStep> = SmartAutoScanCoordinator.INITIAL_STEPS,
    val isAutoScanRunning: Boolean = false,
    val checkEngineStatus: CheckEngineStatus = CheckEngineStatus(),
    val latestHealthReport: VehicleHealthReport? = null,
    val supportedSensorsCount: Int = 0,
    val dashboardPids: Set<String> = AppSettings.DEFAULT_DASHBOARD_PIDS,
    val actionStatus: String? = null
)

private data class DashboardLinkBundle(
    val connectionState: ConnectionState,
    val ecuState: EcuState,
    val linkPhase: VehicleLinkPhase,
    val activeAdapter: AdapterDevice?,
    val diagnosticSession: DiagnosticSession
)

private data class DashboardVehicleOemBundle(
    val identifiedProfile: VehicleProfile,
    val matchedOemProfile: OemManufacturerProfile,
    val oemOutcome: OemProfileSelectionOutcome?,
    val adapterCaps: AdapterCapabilities?,
    val autoConnectState: AutoConnectState
)

private data class DashboardDiagBundle(
    val requiresManual: Boolean,
    val autoScanSteps: List<ScanStep>,
    val isAutoScanRunning: Boolean,
    val checkEngineStatus: CheckEngineStatus,
    val latestHealthReport: VehicleHealthReport?
)

class DashboardViewModel(
    private val repository: ObdRepository,
    private val settingsRepository: SettingsRepository,
    private val disconnectUseCase: DisconnectAdapterUseCase,
    private val retryUseCase: RetryConnectionUseCase,
    private val toggleDemoModeUseCase: ToggleDemoModeUseCase
) : ViewModel() {

    private val linkBundleFlow = combine(
        repository.connectionState,
        repository.ecuState,
        repository.vehicleLinkPhase,
        repository.activeAdapter,
        repository.diagnosticSession
    ) { conn, ecu, phase, adapter, diag ->
        DashboardLinkBundle(conn, ecu, phase, adapter, diag)
    }

    private val vehicleOemBundleFlow = combine(
        repository.identifiedVehicleProfile,
        repository.matchedOemProfile,
        repository.oemSelectionOutcome,
        repository.adapterCapabilities,
        repository.autoConnectState
    ) { identified, oem, outcome, caps, autoConn ->
        DashboardVehicleOemBundle(identified, oem, outcome, caps, autoConn)
    }

    private val diagBundleFlow = combine(
        repository.requiresManualVehicleInput,
        repository.autoScanSteps,
        repository.isAutoScanRunning,
        repository.checkEngineStatus,
        repository.latestHealthReport
    ) { manual, steps, running, ceStatus, report ->
        DashboardDiagBundle(manual, steps, running, ceStatus, report)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        linkBundleFlow,
        vehicleOemBundleFlow,
        diagBundleFlow,
        repository.sensorReadings,
        settingsRepository.settings,
        repository.isDemoMode,
        repository.diagnosticActionStatus
    ) { values ->
        val link = values[0] as DashboardLinkBundle
        val oem = values[1] as DashboardVehicleOemBundle
        val diag = values[2] as DashboardDiagBundle
        @Suppress("UNCHECKED_CAST")
        val readings = values[3] as Map<String, SensorReading>
        val settings = values[4] as AppSettings
        val demo = values[5] as Boolean
        val statusMsg = values[6] as String?

        val effectiveProfile = if (oem.identifiedProfile.vin.isNotBlank() || oem.identifiedProfile.lastIdentifiedMs > 0L) {
            oem.identifiedProfile
        } else {
            settings.vehicleProfile
        }

        val supportedCount = readings.values.count { it.availability == SensorAvailability.SUPPORTED }

        DashboardUiState(
            connectionState = link.connectionState,
            ecuState = link.ecuState,
            linkPhase = link.linkPhase,
            activeAdapter = link.activeAdapter,
            diagnosticSession = link.diagnosticSession,
            sensorReadings = readings,
            vehicleProfile = effectiveProfile,
            matchedOemProfile = oem.matchedOemProfile,
            oemSelectionOutcome = oem.oemOutcome,
            adapterCapabilities = oem.adapterCaps,
            autoConnectState = oem.autoConnectState,
            requiresManualVehicleInput = diag.requiresManual,
            unitSystem = settings.unitSystem,
            isDemoMode = demo,
            autoScanSteps = diag.autoScanSteps,
            isAutoScanRunning = diag.isAutoScanRunning,
            checkEngineStatus = diag.checkEngineStatus,
            latestHealthReport = diag.latestHealthReport,
            supportedSensorsCount = supportedCount,
            dashboardPids = settings.dashboardPids,
            actionStatus = statusMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    fun runAutoConnect() = repository.runAutoConnect(force = true)

    fun selectTrustedAdapterCandidate(device: AdapterDevice) = repository.selectTrustedAdapterCandidate(device)

    fun triggerAutoIdentify() = repository.triggerAutoIdentify()

    fun triggerOemSensorDiscovery() = repository.triggerOemSensorDiscovery()

    fun selectManualOemProfile(profileId: String) {
        viewModelScope.launch {
            settingsRepository.updateMatchedOemProfileId(profileId)
            repository.selectManualOemProfile(profileId)
        }
    }

    fun runFullEcuScan() = repository.runFullEcuScan()

    fun readAllDtcs() = repository.readAllDtcsAndCheckEngine()

    fun disconnect() = disconnectUseCase()

    fun retry() = retryUseCase()

    fun setDemoMode(enabled: Boolean) = toggleDemoModeUseCase(enabled)

    fun runAutoScanAll() = repository.runAutoScanAll()

    fun cancelAutoScan() = repository.cancelAutoScan()

    fun saveManualVehicleInfo(name: String, makeModelYear: String, fuelType: String, vin: String) {
        viewModelScope.launch {
            settingsRepository.updateVehicleProfile(name, makeModelYear, fuelType, vin)
            repository.updateManualVehicleProfile(
                uiState.value.vehicleProfile.copy(
                    name = name.ifBlank { "Manual Vehicle" },
                    makeModelYear = makeModelYear.ifBlank { "OBD-II Vehicle" },
                    fuelType = fuelType.ifBlank { "Unknown" },
                    vin = vin.trim().uppercase(),
                    isManualOverride = true
                )
            )
        }
    }

    fun dismissStatus() = repository.dismissDiagnosticStatus()
}
