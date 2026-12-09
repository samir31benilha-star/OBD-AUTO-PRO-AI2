package com.obdautopro.ai.services

import com.obdautopro.ai.data.obd.AutoOEMProfileSelector
import com.obdautopro.ai.data.obd.DtcDatabase
import com.obdautopro.ai.data.obd.DtcDecoder
import com.obdautopro.ai.data.obd.EcuInputOutputMonitor
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.FreezeFrameDecoder
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.Mode06Decoder
import com.obdautopro.ai.data.obd.OEMFullSystemScanner
import com.obdautopro.ai.data.obd.ObdPollingService
import com.obdautopro.ai.data.obd.OemProfileSelectionOutcome
import com.obdautopro.ai.data.obd.ReadinessDecoder
import com.obdautopro.ai.data.obd.SmartPIDDiscoveryEngine
import com.obdautopro.ai.data.obd.UniversalVehicleIdentificationEngine
import com.obdautopro.ai.data.repository.DemoTelemetryGenerator
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.EcuIoParameter
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.ReportHealthStatus
import com.obdautopro.ai.domain.models.ScanStep
import com.obdautopro.ai.domain.models.ScanStepStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.domain.models.VehicleProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.UUID

data class SmartAutoScanOutcome(
    val vehicleProfile: VehicleProfile,
    val oemSelection: OemProfileSelectionOutcome,
    val requiresManualVehicleInput: Boolean,
    val supportedMode01Codes: Set<String>,
    val supportedMode09Codes: Set<String>,
    val moduleResults: List<EcuModuleScanResult>,
    val storedDtcs: List<DetectedDtc>,
    val pendingDtcs: List<DetectedDtc>,
    val permanentDtcs: List<DetectedDtc>,
    val checkEngineStatus: CheckEngineStatus,
    val freezeFrameData: FreezeFrameData,
    val mode06Results: List<Mode06TestResult>,
    val ecuIoParameters: List<EcuIoParameter>,
    val ecuVoltage: String,
    val report: VehicleHealthReport
)

/**
 * Coordinates the 15-stage Smart Auto Scan workflow with real progress reporting,
 * OEM auto profile loading, Layer A + Layer B sensor discovery, and honest coverage reporting.
 */
class SmartAutoScanCoordinator(
    private val smartDiscovery: SmartPIDDiscoveryEngine = SmartPIDDiscoveryEngine(),
    private val universalVehicleId: UniversalVehicleIdentificationEngine = UniversalVehicleIdentificationEngine(),
    private val oemSelector: AutoOEMProfileSelector = AutoOEMProfileSelector(),
    private val oemScanner: OEMFullSystemScanner = OEMFullSystemScanner(),
    private val ioMonitor: EcuInputOutputMonitor = EcuInputOutputMonitor()
) {
    companion object {
        val INITIAL_STEPS: List<ScanStep> = listOf(
            ScanStep(1, "Verify adapter connection & capabilities"),
            ScanStep(2, "Initialize ELM327"),
            ScanStep(3, "Detect vehicle ECU & protocol"),
            ScanStep(4, "Read VIN (Mode 09 PID 02 / UDS F190)"),
            ScanStep(5, "Identify vehicle & match OEM profile"),
            ScanStep(6, "Discover Layer A + Layer B OEM PIDs"),
            ScanStep(7, "Scan accessible OEM ECU modules"),
            ScanStep(8, "Read stored DTCs (Mode 03)"),
            ScanStep(9, "Read pending DTCs (Mode 07)"),
            ScanStep(10, "Read permanent DTCs (Mode 0A)"),
            ScanStep(11, "Read freeze frame (Mode 02)"),
            ScanStep(12, "Read Mode 06 on-board monitors"),
            ScanStep(13, "Sample live supported sensors"),
            ScanStep(14, "Check emissions readiness & MIL (0101)"),
            ScanStep(15, "Build vehicle health report")
        )
    }

    suspend fun runDemoScan(
        existingProfile: VehicleProfile,
        currentReadings: Map<String, SensorReading>,
        onStepsUpdated: (List<ScanStep>, Int) -> Unit
    ): SmartAutoScanOutcome {
        val steps = INITIAL_STEPS.toMutableList()
        fun setStep(idx: Int, status: ScanStepStatus, detail: String = "") {
            steps[idx] = steps[idx].copy(status = status, detail = detail)
            onStepsUpdated(steps.toList(), idx + 1)
        }

        for (i in steps.indices) {
            setStep(i, ScanStepStatus.RUNNING, "Simulated stage ${i + 1}/15")
            delay(100L)
            setStep(i, ScanStepStatus.COMPLETED, "Demo simulated data")
        }

        val profile = DemoTelemetryGenerator.buildDemoVehicleProfile()
        val oemSelection = oemSelector.selectProfile(
            vehicleProfile = profile,
            detectedProtocol = DiagnosticProtocol.UDS_ISO_14229
        )
        val modules = DemoTelemetryGenerator.buildDemoEcuModules()
        val stored = DemoTelemetryGenerator.buildDemoStoredDtcs()
        val pending = DemoTelemetryGenerator.buildDemoPendingDtcs()
        val permanent = emptyList<DetectedDtc>()
        val ceStatus = DemoTelemetryGenerator.buildDemoCheckEngineStatus()
        val freeze = DemoTelemetryGenerator.buildDemoFreezeFrame()
        val mode06 = DemoTelemetryGenerator.buildDemoMode06()
        val ioParams = ioMonitor.monitorReadOnlyInputs(
            engine = null,
            readings = currentReadings,
            checkEngineStatus = ceStatus,
            protocol = DiagnosticProtocol.UDS_ISO_14229,
            manufacturerProfile = ManufacturerProfile.GENERIC_OBD,
            isDemoMode = true
        )

        val report = buildHealthReport(
            vehicleProfile = profile,
            adapterInfo = "Simulated ELM327 v2.1 (Demo)",
            moduleResults = modules,
            storedDtcs = stored,
            pendingDtcs = pending,
            permanentDtcs = permanent,
            checkEngineStatus = ceStatus,
            freezeFrameData = freeze,
            mode06Results = mode06,
            sensorSnapshot = currentReadings.values.toList(),
            isDemo = true
        )

        return SmartAutoScanOutcome(
            vehicleProfile = profile,
            oemSelection = oemSelection,
            requiresManualVehicleInput = false,
            supportedMode01Codes = currentReadings.filterValues { it.availability == SensorAvailability.SUPPORTED }.keys,
            supportedMode09Codes = setOf("0902", "0904", "090A"),
            moduleResults = modules,
            storedDtcs = stored,
            pendingDtcs = pending,
            permanentDtcs = permanent,
            checkEngineStatus = ceStatus,
            freezeFrameData = freeze,
            mode06Results = mode06,
            ecuIoParameters = ioParams,
            ecuVoltage = "14.2 V",
            report = report
        )
    }

    suspend fun runFullRealScan(
        engine: Elm327Engine,
        pollingService: ObdPollingService,
        sessionKey: String,
        adapterInfo: String,
        adapterCapabilities: AdapterCapabilities?,
        protocolString: String,
        initial0100Raw: String?,
        existingProfile: VehicleProfile,
        manualOemProfileId: String?,
        legacyFallbackProfile: ManufacturerProfile,
        ecuTimeoutMs: Long,
        onStepsUpdated: (List<ScanStep>, Int) -> Unit
    ): SmartAutoScanOutcome {
        val steps = INITIAL_STEPS.toMutableList()
        fun mark(idx: Int, status: ScanStepStatus, detail: String = "") {
            steps[idx] = steps[idx].copy(status = status, detail = detail)
            onStepsUpdated(steps.toList(), idx + 1)
        }

        mark(0, ScanStepStatus.COMPLETED, adapterCapabilities?.tier?.label ?: "Adapter link active")
        mark(1, ScanStepStatus.COMPLETED, adapterInfo)
        val voltage = engine.readAdapterVoltage() ?: "--"
        mark(2, ScanStepStatus.COMPLETED, "$protocolString ($voltage)")

        mark(3, ScanStepStatus.RUNNING, "Querying VIN (0902 / UDS F190)...")
        mark(4, ScanStepStatus.RUNNING, "Matching OEM diagnostic profile...")
        val wasPaused = pollingService.isPaused.value
        pollingService.setPaused(true)

        try {
            val protoEnum = oemScanner.detectProtocolEnum(protocolString)

            // Layer A: Standard OBD-II chained bitmap discovery
            mark(5, ScanStepStatus.RUNNING, "Scanning Mode 01 bitmaps (0100..01C0)...")
            val layerA = smartDiscovery.discoverLayerAStandardPids(
                engine = engine,
                sessionKey = sessionKey,
                initial0100Raw = initial0100Raw
            )

            // Vehicle Identification
            val idResult = universalVehicleId.identifyVehicle(
                engine = engine,
                protocolName = protocolString,
                supportedMode01Pids = layerA.supportedMode01Codes,
                existingProfile = existingProfile
            )
            if (idResult.profile.vin.isNotBlank()) {
                mark(3, ScanStepStatus.COMPLETED, "VIN: ${idResult.profile.vin}")
            } else {
                mark(3, ScanStepStatus.UNSUPPORTED, "VIN unavailable — manual confirmation offered")
            }

            // OEM Profile Selection
            val oemSelection = oemSelector.selectProfile(
                vehicleProfile = idResult.profile,
                detectedProtocol = protoEnum,
                manualOverrideProfileId = manualOemProfileId,
                legacyFallbackProfile = legacyFallbackProfile
            )
            val resolvedOem: OemManufacturerProfile = oemSelection.selectedProfile
            val enrichedProfile = idResult.profile.copy(
                matchedOemProfileId = resolvedOem.id,
                confidence = oemSelection.confidence
            )
            mark(4, ScanStepStatus.COMPLETED, "${resolvedOem.manufacturerName} (${oemSelection.confidence.label})")

            // Layer B: Matched OEM UDS 0x22 sensor discovery
            val fullDiscovery = smartDiscovery.discoverLayerBOemSensors(
                engine = engine,
                oemProfile = resolvedOem,
                protocol = protoEnum,
                adapterCapabilities = adapterCapabilities,
                baseResult = layerA,
                timeoutMs = ecuTimeoutMs
            )
            pollingService.seedSmartDiscovery(fullDiscovery)
            mark(
                5,
                ScanStepStatus.COMPLETED,
                "${fullDiscovery.discoveredStandardPids.size} Std + ${fullDiscovery.discoveredOemSensors.size} OEM sensors verified"
            )

            // Step 7: OEM-aware Multi-ECU scan
            mark(6, ScanStepStatus.RUNNING, "Scanning ${resolvedOem.manufacturerName} ECUs...")
            val moduleResults = oemScanner.scanAllModules(
                engine = engine,
                protocolString = protocolString,
                oemProfile = resolvedOem,
                adapterCapabilities = adapterCapabilities,
                timeoutMs = ecuTimeoutMs
            )
            val scannedCount = moduleResults.count { it.status == EcuModuleStatus.FOUND_AND_SCANNED }
            mark(6, ScanStepStatus.COMPLETED, "$scannedCount/${moduleResults.size} modules scanned")

            // Step 14 preview: MIL & Readiness (0101)
            mark(13, ScanStepStatus.RUNNING, "Reading MIL & Readiness (0101)...")
            val res0101 = engine.executeCommand("0101", timeoutMs = ecuTimeoutMs).getOrNull()
            val ceDecoded = if (res0101 is ElmResponseParseResult.Success) {
                ReadinessDecoder.decodePid0101(res0101.cleanedPayload)
            } else {
                null
            }
            var ceStatus = ceDecoded ?: CheckEngineStatus(
                emissionsReadyVerdict = "Unavailable — ECU did not respond to 0101"
            )

            // Step 8: Stored DTCs (03)
            mark(7, ScanStepStatus.RUNNING, "Reading Mode 03...")
            val res03 = engine.executeCommand("03", timeoutMs = ecuTimeoutMs).getOrNull()
            val stored03 = if (res03 is ElmResponseParseResult.Success) {
                DtcDecoder.decodeObdDtcResponse(res03.lines, 0x43, DtcStatusType.STORED, ceStatus.milOn)
                    .map { it.copy(info = DtcDatabase.lookup(it.code, resolvedOem)) }
            } else emptyList()
            val kwpDtcs = if (protoEnum == DiagnosticProtocol.KWP2000 &&
                resolvedOem.id == com.obdautopro.ai.data.obd.ChevroletSiriusD42Profile.PROFILE_ID
            ) {
                val res18 = engine.executeCommand("1800FF00", timeoutMs = ecuTimeoutMs).getOrNull()
                if (res18 is ElmResponseParseResult.Success) {
                    com.obdautopro.ai.data.obd.ChevroletSiriusD42Profile.decodeKwp18Dtcs(res18.lines, resolvedOem)
                } else emptyList()
            } else emptyList()
            val storedDtcs = (stored03 + kwpDtcs).distinctBy { it.code }
            mark(
                7,
                if (res03 is ElmResponseParseResult.Success || kwpDtcs.isNotEmpty()) ScanStepStatus.COMPLETED else ScanStepStatus.FAILED,
                if (res03 is ElmResponseParseResult.Success || kwpDtcs.isNotEmpty()) "${storedDtcs.size} stored DTC(s)" else "Mode 03 unavailable (ECU did not respond)"
            )

            // Step 9: Pending DTCs (07)
            mark(8, ScanStepStatus.RUNNING, "Reading Mode 07...")
            val res07 = engine.executeCommand("07", timeoutMs = ecuTimeoutMs).getOrNull()
            val pendingDtcs = if (res07 is ElmResponseParseResult.Success) {
                DtcDecoder.decodeObdDtcResponse(res07.lines, 0x47, DtcStatusType.PENDING)
                    .map { it.copy(info = DtcDatabase.lookup(it.code, resolvedOem)) }
            } else emptyList()
            mark(
                8,
                if (res07 is ElmResponseParseResult.Success) ScanStepStatus.COMPLETED else ScanStepStatus.UNSUPPORTED,
                if (res07 is ElmResponseParseResult.Success) "${pendingDtcs.size} pending DTC(s)" else "Mode 07 unavailable"
            )

            // Step 10: Permanent DTCs (0A)
            mark(9, ScanStepStatus.RUNNING, "Reading Mode 0A...")
            val res0A = engine.executeCommand("0A", timeoutMs = ecuTimeoutMs).getOrNull()
            val permanentDtcs = if (res0A is ElmResponseParseResult.Success) {
                DtcDecoder.decodeObdDtcResponse(res0A.lines, 0x4A, DtcStatusType.PERMANENT)
                    .map { it.copy(info = DtcDatabase.lookup(it.code, resolvedOem)) }
            } else emptyList()
            mark(
                9,
                if (res0A is ElmResponseParseResult.Success) ScanStepStatus.COMPLETED else ScanStepStatus.UNSUPPORTED,
                if (res0A is ElmResponseParseResult.Success) "${permanentDtcs.size} permanent DTC(s)" else "Mode 0A unavailable"
            )
            val dtcScanSucceeded = res03 is ElmResponseParseResult.Success ||
                res07 is ElmResponseParseResult.Success ||
                res0A is ElmResponseParseResult.Success ||
                kwpDtcs.isNotEmpty()

            // Step 11: Freeze Frame (02)
            mark(10, ScanStepStatus.RUNNING, "Reading Mode 02...")
            val freezeFrame = FreezeFrameDecoder.readFreezeFrame(engine)
            mark(
                10,
                if (freezeFrame.available) ScanStepStatus.COMPLETED else ScanStepStatus.UNSUPPORTED,
                freezeFrame.note
            )

            // Step 12: Mode 06
            mark(11, ScanStepStatus.RUNNING, "Querying Mode 06 monitors...")
            val mode06Results = Mode06Decoder.readSupportedTests(engine)
            mark(
                11,
                if (mode06Results.isNotEmpty()) ScanStepStatus.COMPLETED else ScanStepStatus.UNSUPPORTED,
                if (mode06Results.isNotEmpty()) "${mode06Results.size} test(s) read" else "Mode 06 unavailable on ECU"
            )

            // Step 13: Sample supported live sensors
            mark(12, ScanStepStatus.RUNNING, "Sampling supported live sensors...")
            pollingService.scanAllSupportedOnce(engine, fullDiscovery.supportedMode01Codes)
            val currentReadings = pollingService.readings.value
            val sampledCount = currentReadings.values.count { it.availability == SensorAvailability.SUPPORTED }
            mark(12, ScanStepStatus.COMPLETED, "$sampledCount sensor(s) active")

            ceStatus = ceStatus.copy(
                storedCount = storedDtcs.size,
                pendingCount = pendingDtcs.size,
                permanentCount = permanentDtcs.size,
                freezeFrameAvailable = freezeFrame.available
            )
            mark(13, ScanStepStatus.COMPLETED, ceStatus.emissionsReadyVerdict)

            val ioParams = ioMonitor.monitorReadOnlyInputs(
                engine = engine,
                readings = currentReadings,
                checkEngineStatus = ceStatus,
                protocol = protoEnum,
                manufacturerProfile = resolvedOem.legacyProfile,
                isDemoMode = false
            )

            mark(14, ScanStepStatus.RUNNING, "Compiling Vehicle Health Report...")
            val report = buildHealthReport(
                vehicleProfile = enrichedProfile,
                adapterInfo = adapterInfo,
                moduleResults = moduleResults,
                storedDtcs = storedDtcs,
                pendingDtcs = pendingDtcs,
                permanentDtcs = permanentDtcs,
                checkEngineStatus = ceStatus,
                freezeFrameData = freezeFrame,
                mode06Results = mode06Results,
                sensorSnapshot = currentReadings.values.toList(),
                isDemo = false,
                dtcScanSucceeded = dtcScanSucceeded
            )
            mark(14, ScanStepStatus.COMPLETED, "Report ${report.reportId} ready")

            return SmartAutoScanOutcome(
                vehicleProfile = enrichedProfile,
                oemSelection = oemSelection,
                requiresManualVehicleInput = idResult.requiresManualVehicleInput,
                supportedMode01Codes = fullDiscovery.supportedMode01Codes,
                supportedMode09Codes = idResult.supportedMode09Pids,
                moduleResults = moduleResults,
                storedDtcs = storedDtcs,
                pendingDtcs = pendingDtcs,
                permanentDtcs = permanentDtcs,
                checkEngineStatus = ceStatus,
                freezeFrameData = freezeFrame,
                mode06Results = mode06Results,
                ecuIoParameters = ioParams,
                ecuVoltage = voltage,
                report = report
            )
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            pollingService.setPaused(wasPaused)
        }
    }

    fun buildHealthReport(
        vehicleProfile: VehicleProfile,
        adapterInfo: String,
        moduleResults: List<EcuModuleScanResult>,
        storedDtcs: List<DetectedDtc>,
        pendingDtcs: List<DetectedDtc>,
        permanentDtcs: List<DetectedDtc>,
        checkEngineStatus: CheckEngineStatus,
        freezeFrameData: FreezeFrameData,
        mode06Results: List<Mode06TestResult>,
        sensorSnapshot: List<SensorReading>,
        isDemo: Boolean,
        dtcScanSucceeded: Boolean = true
    ): VehicleHealthReport {
        val scanned = moduleResults.count { it.status == EcuModuleStatus.FOUND_AND_SCANNED }
        val unsupported = moduleResults.count { it.status == EcuModuleStatus.FOUND_UNSUPPORTED }
        val noResponse = moduleResults.count {
            it.status == EcuModuleStatus.NO_RESPONSE ||
                it.status == EcuModuleStatus.NOT_ACCESSIBLE ||
                it.status == EcuModuleStatus.SCAN_FAILED
        }
        val udsModuleDtcs = moduleResults.flatMap { it.dtcsFound }.filter { it.statusType == DtcStatusType.UDS_CURRENT }
        val totalConfirmedFaults = storedDtcs.size + permanentDtcs.size + udsModuleDtcs.size
        val supportedSensorsCount = sensorSnapshot.count { it.availability == SensorAvailability.SUPPORTED }

        val hasCommunication = isDemo ||
            scanned > 0 ||
            unsupported > 0 ||
            checkEngineStatus.lastScanMs > 0L ||
            dtcScanSucceeded ||
            supportedSensorsCount > 0

        val scanAttempted = moduleResults.isNotEmpty() ||
            !dtcScanSucceeded ||
            checkEngineStatus.emissionsReadyVerdict.startsWith("Unavailable", ignoreCase = true)

        val healthStatus = when {
            !scanAttempted && !hasCommunication -> ReportHealthStatus.GRAY
            !hasCommunication -> ReportHealthStatus.NO_COMMUNICATION
            totalConfirmedFaults > 0 || checkEngineStatus.milOn -> ReportHealthStatus.RED
            pendingDtcs.isNotEmpty() || noResponse > 0 || !checkEngineStatus.isEmissionsReady -> ReportHealthStatus.ORANGE
            else -> ReportHealthStatus.GREEN
        }

        return VehicleHealthReport(
            reportId = "RPT-${UUID.randomUUID().toString().take(6).uppercase()}",
            generatedAtMs = System.currentTimeMillis(),
            vehicleProfile = vehicleProfile,
            adapterInfo = adapterInfo,
            healthStatus = healthStatus,
            totalModulesTarget = moduleResults.size,
            modulesScannedCount = scanned,
            modulesUnsupportedCount = unsupported,
            modulesNoResponseCount = noResponse,
            moduleResults = moduleResults,
            totalSupportedSensors = supportedSensorsCount,
            sensorSnapshot = sensorSnapshot.sortedBy { it.pid.code },
            storedDtcs = storedDtcs,
            pendingDtcs = pendingDtcs,
            permanentDtcs = permanentDtcs,
            checkEngineStatus = checkEngineStatus,
            freezeFrameData = freezeFrameData,
            mode06Results = mode06Results,
            isDemo = isDemo,
            hasCommunication = hasCommunication,
            dtcScanSucceeded = hasCommunication && dtcScanSucceeded
        )
    }
}
