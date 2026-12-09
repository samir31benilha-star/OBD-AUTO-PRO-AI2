package com.obdautopro.ai.data.repository

import com.obdautopro.ai.data.obd.DtcDatabase
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.VinDecoder
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.DataSourceType
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.FreezeFrameEntry
import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.MonitorTestStatus
import com.obdautopro.ai.domain.models.PidCategory
import com.obdautopro.ai.domain.models.ReadinessMonitor
import com.obdautopro.ai.domain.models.ReadinessStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.SensorSample
import com.obdautopro.ai.domain.models.VehicleProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

/**
 * Generates synthetic driving telemetry and sample diagnostic responses strictly for Demo Mode.
 * Never invoked when Demo Mode is disabled or when connected to a real adapter.
 */
class DemoTelemetryGenerator(
    private val scope: CoroutineScope
) {
    private val _readings = MutableStateFlow<Map<String, SensorReading>>(emptyMap())
    val readings: StateFlow<Map<String, SensorReading>> = _readings.asStateFlow()

    private var demoJob: Job? = null
    private val mins = mutableMapOf<String, Double>()
    private val maxs = mutableMapOf<String, Double>()
    private val sums = mutableMapOf<String, Double>()
    private val counts = mutableMapOf<String, Long>()
    private val histories = mutableMapOf<String, List<SensorSample>>()

    fun start(refreshIntervalMsProvider: () -> Long) {
        stop()
        mins.clear()
        maxs.clear()
        sums.clear()
        counts.clear()
        histories.clear()

        demoJob = scope.launch {
            var tick = 0
            while (currentCoroutineContext().isActive) {
                val t = tick * 0.25
                val throttleWave = ((sin(t * 0.45) + 1.0) * 0.5) * 52.0 + 10.0
                val speed = (38.0 + 42.0 * sin(t * 0.28) + 12.0 * sin(t * 0.65)).coerceIn(0.0, 132.0)
                val rpm = (820.0 + speed * 28.5 + throttleWave * 19.0 + abs(sin(t * 1.1)) * 220.0)
                    .coerceIn(720.0, 6200.0)
                val engineLoad = (18.0 + throttleWave * 0.95).coerceIn(12.0, 94.0)
                val coolantTemp = (84.0 + 6.0 * sin(t * 0.08)).coerceIn(75.0, 96.0)
                val oilTemp = (coolantTemp + 8.0 + 2.0 * sin(t * 0.1)).coerceIn(80.0, 112.0)
                val intakeTemp = (27.0 + 4.5 * sin(t * 0.12)).coerceIn(18.0, 42.0)
                val mapKpa = (32.0 + engineLoad * 0.72).coerceIn(24.0, 102.0)
                val mafGs = (2.8 + (rpm / 1000.0) * (engineLoad / 20.0) * 3.1).coerceIn(2.0, 145.0)
                val timing = (11.0 + 18.0 * sin(t * 0.35)).coerceIn(-2.0, 38.0)
                val stft1 = (2.3 * sin(t * 0.7)).coerceIn(-8.0, 8.0)
                val ltft1 = 3.9 + 0.4 * sin(t * 0.1)
                val o2b1s1 = (0.45 + 0.38 * sin(t * 2.2)).coerceIn(0.08, 0.92)
                val o2b1s2 = (0.64 + 0.04 * sin(t * 0.2)).coerceIn(0.55, 0.72)
                val lambda = (1.0 + 0.02 * sin(t * 0.9))
                val catTemp = (460.0 + engineLoad * 2.4).coerceIn(380.0, 740.0)
                val voltage = (14.18 + 0.14 * sin(t * 0.4)).coerceIn(13.6, 14.5)
                val railPress = (380.0 + engineLoad * 1.4)
                val fuelLevel = 64.5
                val runTime = (420 + tick).toDouble()
                val gear = when {
                    speed < 1.0 -> 1.0
                    speed < 25.0 -> 1.0
                    speed < 48.0 -> 2.0
                    speed < 72.0 -> 3.0
                    speed < 98.0 -> 4.0
                    else -> 5.0
                }

                val valuesByCode = mapOf(
                    ObdPidRegistry.RPM.code to rpm,
                    ObdPidRegistry.SPEED.code to speed,
                    ObdPidRegistry.COOLANT_TEMP.code to coolantTemp,
                    ObdPidRegistry.ENGINE_OIL_TEMP.code to oilTemp,
                    ObdPidRegistry.INTAKE_AIR_TEMP.code to intakeTemp,
                    ObdPidRegistry.THROTTLE_POSITION.code to throttleWave,
                    ObdPidRegistry.PEDAL_POS_D.code to (throttleWave * 0.92),
                    ObdPidRegistry.ENGINE_LOAD.code to engineLoad,
                    ObdPidRegistry.ABSOLUTE_LOAD.code to (engineLoad * 1.15),
                    ObdPidRegistry.TIMING_ADVANCE.code to timing,
                    ObdPidRegistry.MAP.code to mapKpa,
                    ObdPidRegistry.MAF.code to mafGs,
                    ObdPidRegistry.BAROMETRIC_PRESSURE.code to 101.0,
                    ObdPidRegistry.STFT_B1.code to stft1,
                    ObdPidRegistry.LTFT_B1.code to ltft1,
                    ObdPidRegistry.FUEL_PRESSURE.code to railPress,
                    ObdPidRegistry.FUEL_LEVEL.code to fuelLevel,
                    ObdPidRegistry.O2_B1S1.code to o2b1s1,
                    ObdPidRegistry.O2_B1S2.code to o2b1s2,
                    ObdPidRegistry.O2_LAMBDA_B1S1.code to lambda,
                    ObdPidRegistry.CATALYST_TEMP_B1S1.code to catTemp,
                    ObdPidRegistry.CONTROL_MODULE_VOLTAGE.code to voltage,
                    ObdPidRegistry.RUN_TIME.code to runTime,
                    ObdPidRegistry.COMMANDED_EGR.code to (14.0 + 4.0 * sin(t * 0.5)),
                    ObdPidRegistry.EGR_ERROR.code to (0.8 * sin(t * 0.4)),
                    ObdPidRegistry.COMMANDED_EVAP.code to (22.0 + 8.0 * sin(t * 0.3)),
                    ObdPidRegistry.TRANSMISSION_ACTUAL_GEAR.code to gear
                )

                val now = System.currentTimeMillis()
                val intervalMs = refreshIntervalMsProvider().coerceIn(150L, 2000L)
                val hz = 1000.0 / intervalMs

                val updated = ObdPidRegistry.ALL_EXTENSIBLE_PIDS.associate { pid ->
                    val isDieselPid = pid.category == PidCategory.DIESEL
                    val value = if (isDieselPid) null else valuesByCode[pid.code]

                    if (value != null) {
                        val prevMin = mins[pid.code]
                        val prevMax = maxs[pid.code]
                        val newMin = if (prevMin == null) value else minOf(prevMin, value)
                        val newMax = if (prevMax == null) value else maxOf(prevMax, value)
                        val newCount = (counts[pid.code] ?: 0L) + 1L
                        val newSum = (sums[pid.code] ?: 0.0) + value
                        val history = ((histories[pid.code].orEmpty()) + SensorSample(now, value)).takeLast(60)

                        mins[pid.code] = newMin
                        maxs[pid.code] = newMax
                        counts[pid.code] = newCount
                        sums[pid.code] = newSum
                        histories[pid.code] = history

                        pid.code to SensorReading(
                            pid = pid,
                            value = value,
                            minObserved = newMin,
                            maxObserved = newMax,
                            averageObserved = newSum / newCount,
                            sampleCount = newCount,
                            updateFrequencyHz = hz,
                            ecuSource = "Engine ECU (7E8) [DEMO]",
                            discoveryMethod = "Demo Simulation Stream",
                            availability = SensorAvailability.SUPPORTED,
                            dataSource = DataSourceType.DEMO,
                            rawHex = "DEMO",
                            timestampMs = now,
                            history = history,
                            isSimulated = true
                        )
                    } else {
                        pid.code to SensorReading(
                            pid = pid,
                            value = null,
                            ecuSource = "Not Supported on Demo Gasoline ECU",
                            discoveryMethod = "Absent in Demo Gasoline Profile",
                            availability = SensorAvailability.UNSUPPORTED_BY_ECU,
                            dataSource = DataSourceType.DEMO,
                            rawHex = null,
                            timestampMs = now,
                            isSimulated = true
                        )
                    }
                }

                _readings.value = updated
                tick++
                delay(intervalMs)
            }
        }
    }

    fun stop() {
        demoJob?.cancel()
        demoJob = null
        _readings.value = emptyMap()
    }

    companion object {
        fun buildDemoVehicleProfile(): VehicleProfile {
            val vin = "1HGCM82633A004352"
            val decoded = VinDecoder.decode(vin)
            return VehicleProfile(
                id = vin,
                name = "${decoded.modelYear} ${decoded.manufacturer} [DEMO]",
                vin = vin,
                manufacturer = decoded.manufacturer,
                make = decoded.make,
                model = decoded.modelHint,
                modelYear = decoded.modelYear,
                makeModelYear = "${decoded.modelYear} ${decoded.manufacturer} ${decoded.modelHint} Demo".replace(" Not identified", ""),
                engineFamily = "2.4L Gasoline i-VTEC",
                engineInfo = "2.4L DOHC i-VTEC (Simulated)",
                fuelType = "Gasoline",
                vehiclePlatform = decoded.platformHint,
                calibrationIds = listOf("CAL-DEMO-37805-RAA"),
                ecuName = "ECM-EngineControl [DEMO]",
                protocolName = "Simulated ISO 15765-4 CAN (11-bit 500k)",
                confidence = com.obdautopro.ai.domain.models.IdentificationConfidence.CONFIRMED,
                matchedOemProfileId = "honda",
                isManualOverride = false,
                lastIdentifiedMs = System.currentTimeMillis()
            )
        }

        fun buildDemoStoredDtcs(): List<DetectedDtc> = listOf(
            DetectedDtc(
                code = "P0171",
                info = DtcDatabase.lookup("P0171"),
                ecuSource = "Engine ECU (7E8) [DEMO]",
                statusType = DtcStatusType.STORED,
                milRequested = true,
                freezeFrameSummary = "Captured at 2450 RPM, 58 km/h"
            )
        )

        fun buildDemoPendingDtcs(): List<DetectedDtc> = listOf(
            DetectedDtc(
                code = "P0420",
                info = DtcDatabase.lookup("P0420"),
                ecuSource = "Engine ECU (7E8) [DEMO]",
                statusType = DtcStatusType.PENDING
            )
        )

        fun buildDemoCheckEngineStatus(): CheckEngineStatus = CheckEngineStatus(
            milOn = true,
            ecuDtcCount = 1,
            storedCount = 1,
            pendingCount = 1,
            permanentCount = 0,
            isCompressionIgnition = false,
            freezeFrameAvailable = true,
            monitors = listOf(
                ReadinessMonitor("Misfire", true, ReadinessStatus.READY),
                ReadinessMonitor("Fuel System", true, ReadinessStatus.READY),
                ReadinessMonitor("Components", true, ReadinessStatus.READY),
                ReadinessMonitor("Catalyst", false, ReadinessStatus.NOT_READY),
                ReadinessMonitor("Evaporative System", false, ReadinessStatus.READY),
                ReadinessMonitor("O2 Sensor", false, ReadinessStatus.READY),
                ReadinessMonitor("O2 Sensor Heater", false, ReadinessStatus.READY),
                ReadinessMonitor("EGR / VVT System", false, ReadinessStatus.UNSUPPORTED)
            ),
            emissionsReadyVerdict = "NOT READY — Demo MIL ON (1 Stored DTC, 1 Pending, Catalyst monitor incomplete).",
            isEmissionsReady = false,
            lastScanMs = System.currentTimeMillis()
        )

        fun buildDemoFreezeFrame(): FreezeFrameData = FreezeFrameData(
            triggerDtc = "P0171",
            available = true,
            capturedAtMs = System.currentTimeMillis(),
            entries = listOf(
                FreezeFrameEntry("020C", "Engine RPM", "2450", "rpm", "DEMO"),
                FreezeFrameEntry("020D", "Vehicle Speed", "58", "km/h", "DEMO"),
                FreezeFrameEntry("0204", "Calculated Engine Load", "44.7", "%", "DEMO"),
                FreezeFrameEntry("0205", "Coolant Temperature", "88", "°C", "DEMO"),
                FreezeFrameEntry("0206", "Short Term Fuel Trim (B1)", "+11.7", "%", "DEMO"),
                FreezeFrameEntry("0207", "Long Term Fuel Trim (B1)", "+16.4", "%", "DEMO")
            ),
            note = "Demo freeze frame snapshot associated with P0171."
        )

        fun buildDemoMode06(): List<Mode06TestResult> = listOf(
            Mode06TestResult("MID 01 / TID 01", "01", "O2 Sensor Monitor B1S1 Rich-to-Lean", 0.62, 0.35, 0.90, "V", MonitorTestStatus.PASS, "DEMO"),
            Mode06TestResult("MID 21 / TID 80", "21", "Catalyst Monitor Bank 1 Efficiency", 0.39, 0.45, 1.00, "ratio", MonitorTestStatus.FAIL, "DEMO"),
            Mode06TestResult("MID A2 / TID 0B", "A2", "Misfire Cylinder 1 EWMA Counts", 1.0, 0.0, 15.0, "counts", MonitorTestStatus.PASS, "DEMO")
        )

        fun buildDemoEcuModules(): List<EcuModuleScanResult> = listOf(
            EcuModuleScanResult(EcuModuleType.ENGINE, "7E0", "7E8", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "ECM-37820", buildDemoStoredDtcs(), "Demo Engine ECU online (1 stored DTC)", isStandardObd = true),
            EcuModuleScanResult(EcuModuleType.TRANSMISSION, "7E1", "7E9", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "TCM-28100", emptyList(), "Demo Transmission ECU clear"),
            EcuModuleScanResult(EcuModuleType.ABS_ESP, "760", "768", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "ABS-57110", emptyList(), "Demo ABS/VSA clear"),
            EcuModuleScanResult(EcuModuleType.AIRBAG_SRS, "772", "77A", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "SRS-77960", emptyList(), "Demo Airbag SRS clear"),
            EcuModuleScanResult(EcuModuleType.BODY_CONTROL, "726", "72E", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "BCM-38800", emptyList(), "Demo Body Control clear"),
            EcuModuleScanResult(EcuModuleType.INSTRUMENT_CLUSTER, "720", "728", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_UNSUPPORTED, note = "Demo Cluster present; UDS 0x19 not supported"),
            EcuModuleScanResult(EcuModuleType.POWER_STEERING, "730", "738", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "EPS-53600", emptyList(), "Demo EPS clear"),
            EcuModuleScanResult(EcuModuleType.HVAC, "733", "73B", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.NO_RESPONSE, note = "Demo module simulated as not responding"),
            EcuModuleScanResult(EcuModuleType.GATEWAY, "716", "71E", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.FOUND_AND_SCANNED, "GW-100", emptyList(), "Demo Gateway clear"),
            EcuModuleScanResult(EcuModuleType.TPMS, "751", "759", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.NO_RESPONSE, note = "Demo TPMS not equipped"),
            EcuModuleScanResult(EcuModuleType.PARKING_ASSIST, "736", "73E", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.NOT_ACCESSIBLE, note = "Demo PAM requires ignition RUN / OEM bus"),
            EcuModuleScanResult(EcuModuleType.DPF_EMISSIONS, "7E4", "7EC", DiagnosticProtocol.UDS_ISO_14229, EcuModuleStatus.NO_RESPONSE, note = "Gasoline demo vehicle (no DPF)")
        )
    }
}
