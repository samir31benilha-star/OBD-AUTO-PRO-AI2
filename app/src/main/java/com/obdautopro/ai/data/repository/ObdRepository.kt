package com.obdautopro.ai.data.repository

import com.obdautopro.ai.data.bluetooth.BluetoothDeviceScanner
import com.obdautopro.ai.data.obd.OemProfileSelectionOutcome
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
import com.obdautopro.ai.domain.models.DiagnosticSession
import com.obdautopro.ai.domain.models.DtcHistoryEntry
import com.obdautopro.ai.domain.models.EcuIoParameter
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.FuelLevelDiagnosticSnapshot
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.ScanStep
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.TripSession
import com.obdautopro.ai.domain.models.TrustedAdapterRecord
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.services.ObdConnectionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

class ObdRepository(
    private val connectionManager: ObdConnectionManager,
    private val scanner: BluetoothDeviceScanner,
    private val vehicleProfileStore: VehicleProfileStore? = null,
    private val diagnosticHistoryStore: DiagnosticHistoryStore? = null
) {
    val connectionState: StateFlow<ConnectionState> = connectionManager.connectionState
    val ecuState: StateFlow<EcuState> = connectionManager.ecuState
    val vehicleLinkPhase: StateFlow<VehicleLinkPhase> = connectionManager.vehicleLinkPhase
    val activeAdapter: StateFlow<AdapterDevice?> = connectionManager.activeAdapter
    val isDemoMode: StateFlow<Boolean> = connectionManager.isDemoMode
    val diagnosticSession: StateFlow<DiagnosticSession> = connectionManager.diagnosticSession
    val identifiedVehicleProfile: StateFlow<VehicleProfile> = connectionManager.identifiedVehicleProfile
    val matchedOemProfile: StateFlow<OemManufacturerProfile> = connectionManager.matchedOemProfile
    val oemSelectionOutcome: StateFlow<OemProfileSelectionOutcome?> = connectionManager.oemSelectionOutcome
    val adapterCapabilities: StateFlow<AdapterCapabilities?> = connectionManager.adapterCapabilities
    val autoConnectState: StateFlow<AutoConnectState> = connectionManager.autoConnectState
    val requiresManualVehicleInput: StateFlow<Boolean> = connectionManager.requiresManualVehicleInput
    val sensorReadings: StateFlow<Map<String, SensorReading>> = connectionManager.sensorReadings
    val fuelLevelDiagnostic: StateFlow<FuelLevelDiagnosticSnapshot> = connectionManager.fuelLevelDiagnostic
    val catalogPids: StateFlow<List<ObdPid>> = connectionManager.catalogPids
    val isPollingPaused: StateFlow<Boolean> = connectionManager.isPollingPaused
    val tripSession: StateFlow<TripSession> = connectionManager.tripSession
    val connectionLogs: StateFlow<List<ConnectionLogEntry>> = connectionManager.connectionLogs

    // Phase 2/3 Diagnostic States
    val storedDtcs: StateFlow<List<DetectedDtc>> = connectionManager.storedDtcs
    val pendingDtcs: StateFlow<List<DetectedDtc>> = connectionManager.pendingDtcs
    val permanentDtcs: StateFlow<List<DetectedDtc>> = connectionManager.permanentDtcs
    val checkEngineStatus: StateFlow<CheckEngineStatus> = connectionManager.checkEngineStatus
    val freezeFrameData: StateFlow<FreezeFrameData> = connectionManager.freezeFrameData
    val mode06Results: StateFlow<List<Mode06TestResult>> = connectionManager.mode06Results
    val ecuModuleResults: StateFlow<List<EcuModuleScanResult>> = connectionManager.ecuModuleResults
    val ecuIoParameters: StateFlow<List<EcuIoParameter>> = connectionManager.ecuIoParameters
    val latestHealthReport: StateFlow<VehicleHealthReport?> = connectionManager.latestHealthReport
    val aiAnalysis: StateFlow<AiDiagnosticAnalysis?> = connectionManager.aiAnalysis
    val isAnalyzingAi: StateFlow<Boolean> = connectionManager.isAnalyzingAi
    val autoScanSteps: StateFlow<List<ScanStep>> = connectionManager.autoScanSteps
    val isAutoScanRunning: StateFlow<Boolean> = connectionManager.isAutoScanRunning
    val diagnosticActionStatus: StateFlow<String?> = connectionManager.diagnosticActionStatus
    val clearDtcStatus: StateFlow<ClearDtcStatus> = connectionManager.clearDtcStatus
    val lastClearDtcResult: StateFlow<ClearDtcResult?> = connectionManager.lastClearDtcResult

    val savedProfiles: Flow<List<VehicleProfile>> = vehicleProfileStore?.savedProfiles ?: emptyFlow()
    val dtcHistory: Flow<List<DtcHistoryEntry>> = diagnosticHistoryStore?.dtcHistory ?: emptyFlow()
    val savedReportSummaries: Flow<List<VehicleHealthReport>> = diagnosticHistoryStore?.savedReportSummaries ?: emptyFlow()

    val pairedClassicDevices: StateFlow<List<AdapterDevice>> = scanner.pairedClassicDevices
    val bleDevices: StateFlow<List<AdapterDevice>> = scanner.bleDevices
    val isScanningBle: StateFlow<Boolean> = scanner.isScanningBle
    val scanError: StateFlow<String?> = scanner.scanError

    fun connect(device: AdapterDevice, wifiConfig: WifiConfig, bleConfig: BleAdapterConfig) {
        connectionManager.connect(device, wifiConfig, bleConfig)
    }

    fun runAutoConnect(force: Boolean = true) = connectionManager.runAutoConnect(force)

    fun selectTrustedAdapterCandidate(device: AdapterDevice) = connectionManager.selectTrustedAdapterCandidate(device)

    fun forgetTrustedAdapter() = connectionManager.forgetTrustedAdapter()

    fun disconnect() = connectionManager.disconnect()

    fun retry() = connectionManager.retry()

    fun setDemoMode(enabled: Boolean) = connectionManager.setDemoMode(enabled)

    fun resetTrip() = connectionManager.resetTrip()

    fun clearLogs() = connectionManager.clearLogs()

    suspend fun sendDiagnosticCommand(command: String): Result<String> {
        return connectionManager.sendDiagnosticCommand(command)
    }

    fun refreshPairedClassicDevices() = scanner.refreshPairedClassicDevices()

    fun startBleScan() = scanner.startBleScan()

    fun stopBleScan() = scanner.stopBleScan()

    fun updateSettings(
        pollingIntervalMs: Long,
        autoReconnect: Boolean,
        ecuTimeoutMs: Long = 2500L,
        manufacturerProfile: ManufacturerProfile = ManufacturerProfile.GENERIC_OBD,
        matchedOemProfileId: String? = null,
        trustedAdapter: TrustedAdapterRecord? = null,
        wifiConfig: WifiConfig = WifiConfig(),
        bleConfig: BleAdapterConfig = BleAdapterConfig()
    ) {
        connectionManager.updateSettings(
            pollingIntervalMs = pollingIntervalMs,
            autoReconnect = autoReconnect,
            ecuTimeoutMs = ecuTimeoutMs,
            manufacturerProfile = manufacturerProfile,
            matchedOemProfileId = matchedOemProfileId,
            trustedAdapter = trustedAdapter,
            wifiConfig = wifiConfig,
            bleConfig = bleConfig
        )
    }

    // Phase 2/3 Commands
    fun selectManualOemProfile(profileId: String) = connectionManager.selectManualOemProfile(profileId)

    fun triggerAutoIdentify() = connectionManager.triggerAutoIdentify()

    fun triggerOemSensorDiscovery() = connectionManager.triggerOemSensorDiscovery()

    fun toggleLivePollingPause() = connectionManager.toggleLivePollingPause()

    fun setLivePriorityPids(pids: List<ObdPid>) = connectionManager.setLivePriorityPids(pids)

    fun scanAllAvailableSensors() = connectionManager.scanAllAvailableSensors()

    fun rediscoverSensors() = connectionManager.rediscoverSensors()

    fun verifyFuelLevelNow() = connectionManager.verifyFuelLevelNow()

    fun runAutoScanAll() = connectionManager.runAutoScanAll()

    fun cancelAutoScan() = connectionManager.cancelAutoScan()

    fun runFullEcuScan() = connectionManager.runFullEcuScan()

    fun refreshEcuIoMonitor() = connectionManager.refreshEcuIoMonitor()

    fun readAllDtcsAndCheckEngine() = connectionManager.readAllDtcsAndCheckEngine()

    fun clearStoredAndPendingDtcs() = connectionManager.clearStoredAndPendingDtcs()

    fun readFreezeFrame() = connectionManager.readFreezeFrame()

    fun readMode06() = connectionManager.readMode06()

    fun runAiAnalysis(language: AiLanguage) = connectionManager.runAiAnalysis(language)

    fun updateManualVehicleProfile(profile: VehicleProfile) = connectionManager.updateManualVehicleProfile(profile)

    fun dismissDiagnosticStatus() = connectionManager.dismissDiagnosticStatus()
}
