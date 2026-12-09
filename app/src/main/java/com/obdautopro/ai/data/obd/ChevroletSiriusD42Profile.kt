package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcSeverity
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.EcuAddressingSpec
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.OemDtcDefinition
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.OemRegion
import com.obdautopro.ai.domain.models.OemSensorDefinition
import com.obdautopro.ai.domain.models.PidCategory
import com.obdautopro.ai.domain.models.SupportLevel
import com.obdautopro.ai.utils.HexUtils

enum class D42SignalCategory(val displayName: String, val pidCategory: PidCategory) {
    ENGINE("ENGINE", PidCategory.ENGINE),
    AIR("AIR", PidCategory.AIR),
    FUEL("FUEL", PidCategory.FUEL),
    CHASSIS("CHASSIS", PidCategory.CHASSIS),
    TRANSMISSION("TRANSMISSION", PidCategory.TRANSMISSION),
    THERMAL("THERMAL", PidCategory.ENGINE)
}

/**
 * Strongly-typed signal metadata for Chevrolet / GM Daewoo Sirius D42 (EN).
 * Unverified OEM local PIDs have [isDefinitionVerified] = false and "DEFINITION REQUIRED"
 * for unverified protocol fields so speculative commands are NEVER sent to an ECU.
 */
data class D42SignalDefinition(
    val id: String,
    val signalName: String,
    val shortName: String,
    val d42Category: D42SignalCategory,
    val requestProtocol: String,
    val ecuAddress: String,
    val serviceIdentifier: String,
    val pidOrDid: String,
    val responseFormat: String,
    val byteOffset: Int?,
    val byteLength: Int?,
    val conversionFormula: String,
    val unit: String,
    val softwareCompatibility: String,
    val isDefinitionVerified: Boolean,
    val minValue: Double = 0.0,
    val maxValue: Double = 100.0,
    val decimalPlaces: Int = 1,
    val ecuModule: EcuModuleType = EcuModuleType.ENGINE
) {
    val verificationStatusLabel: String
        get() = if (isDefinitionVerified) "VERIFIED" else "DEFINITION REQUIRED"

    fun toOemSensorDefinition(): OemSensorDefinition = OemSensorDefinition(
        id = id,
        sensorName = signalName,
        shortName = shortName,
        manufacturer = ChevroletSiriusD42Profile.MANUFACTURER,
        profileId = ChevroletSiriusD42Profile.PROFILE_ID,
        modelCompatibility = "Chevrolet Lacetti/Aveo/Rezzo/Tacuma/Spark; Daewoo Nexia/Matiz (Sirius D42 confirmed)",
        yearCompatibility = "Not year-restricted (requires ECU ID confirmation)",
        ecuModule = ecuModule,
        ecuAddress = ecuAddress,
        rxAddress = "0xF1",
        requestService = serviceIdentifier,
        pidOrDid = pidOrDid,
        category = d42Category.pidCategory,
        unit = unit,
        scaling = 1.0,
        offset = 0.0,
        expectedBytes = byteLength ?: 0,
        decimalPlaces = decimalPlaces,
        minValue = minValue,
        maxValue = maxValue,
        supportLevel = if (isDefinitionVerified) SupportLevel.VERIFIED else SupportLevel.UNAVAILABLE,
        confidence = if (isDefinitionVerified) IdentificationConfidence.CONFIRMED else IdentificationConfidence.UNKNOWN,
        isDefinitionVerified = isDefinitionVerified,
        formulaDescription = conversionFormula,
        softwareCompatibility = softwareCompatibility
    )
}

data class D42MatchAssessment(
    val isConfirmedMatch: Boolean,
    val requiresConfirmation: Boolean,
    val confidence: IdentificationConfidence,
    val matchedFactors: List<String>,
    val reason: String
)

data class KwpEcuIdentification(
    val ecuHardwareNumber: String? = null,
    val ecuSoftwareNumber: String? = null,
    val calibrationId: String? = null,
    val vin: String? = null,
    val ecuSystemName: String? = null,
    val rawRecords: Map<String, String> = emptyMap()
)

object ChevroletSiriusD42Profile {

    const val PROFILE_ID = "CHEVROLET_SIRIUS_D42_EN"
    const val DISPLAY_NAME = "Chevrolet ECU Sirius D42 (EN)"
    const val MANUFACTURER = "Chevrolet / GM Daewoo"

    val KNOWN_VEHICLE_GROUPS: List<String> = listOf(
        "Chevrolet Lacetti",
        "Chevrolet Aveo",
        "Chevrolet Rezzo",
        "Chevrolet Tacuma",
        "Chevrolet Spark",
        "Daewoo Nexia (only when Sirius D42 confirmed)",
        "Daewoo Matiz (only when Sirius D42 confirmed)"
    )

    // Documented WMI prefixes for GM Daewoo platforms (weak hint only — never sufficient alone)
    val CANDIDATE_WMI_PREFIXES = setOf("KL1", "KL8")

    // Verified Sirius D42 ECU / HW / SW / Calibration identifiers (removed broad 2-3 char substrings)
    val CONFIRMED_ECU_TOKENS = setOf(
        "SIRIUS D42",
        "SIRIUSD42",
        "SIEMENS SIRIUS D42",
        "CONTINENTAL SIRIUS D42",
        "S110140"
    )
    val CONFIRMED_HW_PREFIXES = setOf("S110140", "96417", "96802", "96940", "5WY1")
    val CONFIRMED_SW_PREFIXES = setOf(
        "1BSA", "1BSN", "1BSP", "1BHL", "1BVK",
        "3BSA", "3BSN", "3BSP", "3BHL",
        "CAD11", "CAC11", "D42_"
    )
    val CONFIRMED_CAL_PREFIXES = setOf(
        "1BSP", "1BSN", "1BHL", "1BVK",
        "3BSP", "3BSN", "3BHL",
        "CAD11", "CAC11"
    )

    private val CANDIDATE_MODEL_KEYWORDS = setOf("LACETTI", "AVEO", "REZZO", "TACUMA", "SPARK", "NEXIA", "MATIZ", "KALOS", "NUBIRA", "OPTRA")
    private val SIRIUS_D42_ENGINE_HINTS = setOf("F14D3", "F16D3", "B12S1", "F12S3", "A15MF", "F8CV")

    private fun verifiedSaeSignal(
        id: String,
        name: String,
        shortName: String,
        cat: D42SignalCategory,
        pidHex: String,
        responseFormat: String,
        byteLength: Int,
        formula: String,
        unit: String,
        min: Double,
        max: Double,
        decimals: Int = 1
    ) = D42SignalDefinition(
        id = id,
        signalName = name,
        shortName = shortName,
        d42Category = cat,
        requestProtocol = "ISO 14230-4 KWP2000 / EOBD Mode 01",
        ecuAddress = "0x11",
        serviceIdentifier = "01",
        pidOrDid = pidHex,
        responseFormat = responseFormat,
        byteOffset = 2,
        byteLength = byteLength,
        conversionFormula = formula,
        unit = unit,
        softwareCompatibility = "Sirius D42 EOBD / KWP2000 (Bitmap-gated 0100/0120/0140)",
        isDefinitionVerified = true,
        minValue = min,
        maxValue = max,
        decimalPlaces = decimals,
        ecuModule = EcuModuleType.ENGINE
    )

    private fun unverifiedD42Signal(
        id: String,
        name: String,
        shortName: String,
        cat: D42SignalCategory,
        unit: String,
        ecuAddress: String = "0x11 (Sirius D42 ECM)",
        ecuModule: EcuModuleType = EcuModuleType.ENGINE,
        min: Double = 0.0,
        max: Double = 100.0,
        decimals: Int = 1
    ) = D42SignalDefinition(
        id = id,
        signalName = name,
        shortName = shortName,
        d42Category = cat,
        requestProtocol = "ISO 14230-4 KWP2000 (DEFINITION REQUIRED)",
        ecuAddress = ecuAddress,
        serviceIdentifier = "DEFINITION REQUIRED",
        pidOrDid = "DEFINITION REQUIRED",
        responseFormat = "DEFINITION REQUIRED",
        byteOffset = null,
        byteLength = null,
        conversionFormula = "DEFINITION REQUIRED",
        unit = unit,
        softwareCompatibility = "Requires verified Sirius D42 ROM/calibration definition",
        isDefinitionVerified = false,
        minValue = min,
        maxValue = max,
        decimalPlaces = decimals,
        ecuModule = ecuModule
    )

    /**
     * Expandable 56-signal Chevrolet ECU Sirius D42 (EN) enhanced sensor registry.
     * - Standard SAE J1979 Mode 01 signals supported by Sirius D42 EOBD are VERIFIED and bitmap-gated.
     * - OEM KWP2000 internal D42 signals without verified byte offsets/formulas are explicitly marked
     *   DEFINITION REQUIRED and NEVER transmitted speculatively to the vehicle ECU.
     */
    val ALL_ENHANCED_SIGNALS: List<D42SignalDefinition> = listOf(
        // ================= ENGINE (18 signals: 4 verified SAE J1979 + 14 DEFINITION REQUIRED) =================
        verifiedSaeSignal("d42_engine_rpm", "Engine RPM", "RPM", D42SignalCategory.ENGINE, "0C", "41 0C AA BB", 2, "((A * 256) + B) / 4.0", "RPM", 0.0, 8000.0, 0),
        verifiedSaeSignal("d42_coolant_temp", "Engine Coolant Temperature", "ECT", D42SignalCategory.ENGINE, "05", "41 05 AA", 1, "A - 40", "°C", -40.0, 150.0, 0),
        unverifiedD42Signal("d42_coolant_voltage", "Coolant Sensor Voltage", "ECT Volts", D42SignalCategory.ENGINE, "V", min = 0.0, max = 5.0, decimals = 2),
        unverifiedD42Signal("d42_engine_op_mode", "Engine Operation Mode", "Op Mode", D42SignalCategory.ENGINE, "state", min = 0.0, max = 16.0, decimals = 0),
        unverifiedD42Signal("d42_injection_timing", "Injection Timing", "Inj Time", D42SignalCategory.ENGINE, "ms", min = 0.0, max = 30.0, decimals = 2),
        verifiedSaeSignal("d42_timing_advance", "Timing Advance", "Timing Adv", D42SignalCategory.ENGINE, "0E", "41 0E AA", 1, "(A / 2.0) - 64.0", "°", -64.0, 63.5, 1),
        unverifiedD42Signal("d42_average_rpm", "Average RPM", "Avg RPM", D42SignalCategory.ENGINE, "RPM", min = 0.0, max = 8000.0, decimals = 0),
        verifiedSaeSignal("d42_calc_load", "Calculated Engine Load", "Engine Load", D42SignalCategory.ENGINE, "04", "41 04 AA", 1, "(A * 100.0) / 255.0", "%", 0.0, 100.0, 1),
        verifiedSaeSignal("d42_runtime", "Engine Run Time Since Start", "Run Time", D42SignalCategory.ENGINE, "1F", "41 1F AA BB", 2, "(A * 256) + B", "s", 0.0, 65535.0, 0),
        verifiedSaeSignal("d42_battery_voltage", "Control Module / Battery Voltage", "ECU Volts", D42SignalCategory.ENGINE, "42", "41 42 AA BB", 2, "((A * 256) + B) / 1000.0", "V", 0.0, 20.0, 2),
        unverifiedD42Signal("d42_desired_idle_rpm", "Desired Idle Speed", "Target Idle", D42SignalCategory.ENGINE, "RPM", min = 0.0, max = 3000.0, decimals = 0),
        unverifiedD42Signal("d42_iac_steps", "Idle Air Control Stepper Position", "IAC Pos", D42SignalCategory.ENGINE, "steps", min = 0.0, max = 255.0, decimals = 0),
        unverifiedD42Signal("d42_knock_retard", "Knock Control Ignition Retard", "Knock Ret", D42SignalCategory.ENGINE, "°", min = 0.0, max = 30.0, decimals = 1),
        unverifiedD42Signal("d42_knock_sensor_volt", "Knock Sensor Signal Voltage", "Knock V", D42SignalCategory.ENGINE, "V", min = 0.0, max = 5.0, decimals = 2),
        unverifiedD42Signal("d42_coil_dwell", "Ignition Coil Dwell Time", "Dwell", D42SignalCategory.ENGINE, "ms", min = 0.0, max = 15.0, decimals = 2),
        unverifiedD42Signal("d42_crank_cam_sync", "Crankshaft / Camshaft Sync State", "CKP/CMP Sync", D42SignalCategory.ENGINE, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_o2_b1s1_mv", "Oxygen Sensor B1S1 Voltage (D42 Raw)", "O2 B1S1", D42SignalCategory.ENGINE, "V", min = 0.0, max = 1.275, decimals = 3),
        unverifiedD42Signal("d42_o2_b1s2_mv", "Oxygen Sensor B1S2 Voltage (D42 Raw)", "O2 B1S2", D42SignalCategory.ENGINE, "V", min = 0.0, max = 1.275, decimals = 3),

        // ================= AIR (10 signals: 4 verified SAE J1979 + 6 DEFINITION REQUIRED) =================
        verifiedSaeSignal("d42_iat", "Intake Air Temperature", "IAT", D42SignalCategory.AIR, "0F", "41 0F AA", 1, "A - 40", "°C", -40.0, 150.0, 0),
        unverifiedD42Signal("d42_iat_2", "Intake Air Temperature 2", "IAT 2", D42SignalCategory.AIR, "°C", min = -40.0, max = 150.0, decimals = 0),
        verifiedSaeSignal("d42_baro", "Barometric Pressure", "BARO", D42SignalCategory.AIR, "33", "41 33 AA", 1, "A", "kPa", 0.0, 255.0, 0),
        verifiedSaeSignal("d42_map", "Intake Manifold Absolute Pressure", "MAP", D42SignalCategory.AIR, "0B", "41 0B AA", 1, "A", "kPa", 0.0, 255.0, 0),
        verifiedSaeSignal("d42_tps", "Throttle Position (Absolute)", "TPS", D42SignalCategory.AIR, "11", "41 11 AA", 1, "(A * 100.0) / 255.0", "%", 0.0, 100.0, 1),
        unverifiedD42Signal("d42_tps_voltage", "Throttle Position Sensor Voltage", "TPS Volts", D42SignalCategory.AIR, "V", min = 0.0, max = 5.0, decimals = 2),
        unverifiedD42Signal("d42_map_voltage", "MAP Sensor Voltage", "MAP Volts", D42SignalCategory.AIR, "V", min = 0.0, max = 5.0, decimals = 2),
        unverifiedD42Signal("d42_iat_voltage", "Intake Air Temp Sensor Voltage", "IAT Volts", D42SignalCategory.AIR, "V", min = 0.0, max = 5.0, decimals = 2),
        unverifiedD42Signal("d42_egr_position", "EGR Valve Position Feedback", "EGR Pos", D42SignalCategory.AIR, "%", min = 0.0, max = 100.0, decimals = 1),
        unverifiedD42Signal("d42_egr_command", "EGR Valve Duty Command", "EGR Cmd", D42SignalCategory.AIR, "%", min = 0.0, max = 100.0, decimals = 1),

        // ================= FUEL (10 signals: 4 verified SAE J1979 + 6 DEFINITION REQUIRED) =================
        unverifiedD42Signal("d42_fuel_level_volt", "Fuel Level Sensor Voltage", "Fuel Volts", D42SignalCategory.FUEL, "V", min = 0.0, max = 5.0, decimals = 2),
        unverifiedD42Signal("d42_fuel_pump_status", "Fuel Pump Status", "Fuel Pump", D42SignalCategory.FUEL, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_fuel_cut_mode", "Fuel Cut Mode", "Fuel Cut", D42SignalCategory.FUEL, "state", min = 0.0, max = 4.0, decimals = 0),
        unverifiedD42Signal("d42_purge_duty", "Purge Valve Duty Cycle", "EVAP Duty", D42SignalCategory.FUEL, "%", min = 0.0, max = 100.0, decimals = 1),
        verifiedSaeSignal("d42_stft_b1", "Short Term Fuel Trim (Bank 1)", "STFT B1", D42SignalCategory.FUEL, "06", "41 06 AA", 1, "((A - 128) * 100.0) / 128.0", "%", -100.0, 99.2, 1),
        verifiedSaeSignal("d42_ltft_b1", "Long Term Fuel Trim (Bank 1)", "LTFT B1", D42SignalCategory.FUEL, "07", "41 07 AA", 1, "((A - 128) * 100.0) / 128.0", "%", -100.0, 99.2, 1),
        verifiedSaeSignal("d42_fuel_level_pct", "Fuel Tank Level Input", "Fuel Level", D42SignalCategory.FUEL, "2F", "41 2F AA", 1, "(A * 100.0) / 255.0", "%", 0.0, 100.0, 1),
        verifiedSaeSignal("d42_evap_purge_pct", "Commanded Evaporative Purge", "EVAP Cmd", D42SignalCategory.FUEL, "2E", "41 2E AA", 1, "(A * 100.0) / 255.0", "%", 0.0, 100.0, 1),
        unverifiedD42Signal("d42_inj_pulse_cyl1", "Injector Pulse Width Bank 1", "Inj PW", D42SignalCategory.FUEL, "ms", min = 0.0, max = 25.0, decimals = 2),
        unverifiedD42Signal("d42_o2_heater_status", "O2 Sensor Heater Duty Status", "O2 Heater", D42SignalCategory.FUEL, "state", min = 0.0, max = 1.0, decimals = 0),

        // ================= CHASSIS (6 signals: 1 verified SAE J1979 + 5 DEFINITION REQUIRED) =================
        unverifiedD42Signal("d42_abs_fl_speed", "ABS Front-Left Wheel Speed", "ABS FL", D42SignalCategory.CHASSIS, "km/h", ecuAddress = "ABS K-Line (DEFINITION REQUIRED)", ecuModule = EcuModuleType.ABS_ESP, min = 0.0, max = 260.0, decimals = 1),
        verifiedSaeSignal("d42_vss", "Vehicle Speed Sensor", "Speed", D42SignalCategory.CHASSIS, "0D", "41 0D AA", 1, "A", "km/h", 0.0, 255.0, 0),
        unverifiedD42Signal("d42_abs_fr_speed", "ABS Front-Right Wheel Speed", "ABS FR", D42SignalCategory.CHASSIS, "km/h", ecuAddress = "ABS K-Line (DEFINITION REQUIRED)", ecuModule = EcuModuleType.ABS_ESP, min = 0.0, max = 260.0, decimals = 1),
        unverifiedD42Signal("d42_abs_rl_speed", "ABS Rear-Left Wheel Speed", "ABS RL", D42SignalCategory.CHASSIS, "km/h", ecuAddress = "ABS K-Line (DEFINITION REQUIRED)", ecuModule = EcuModuleType.ABS_ESP, min = 0.0, max = 260.0, decimals = 1),
        unverifiedD42Signal("d42_abs_rr_speed", "ABS Rear-Right Wheel Speed", "ABS RR", D42SignalCategory.CHASSIS, "km/h", ecuAddress = "ABS K-Line (DEFINITION REQUIRED)", ecuModule = EcuModuleType.ABS_ESP, min = 0.0, max = 260.0, decimals = 1),
        unverifiedD42Signal("d42_brake_switch", "Brake Pedal Switch State", "Brake SW", D42SignalCategory.CHASSIS, "state", min = 0.0, max = 1.0, decimals = 0),

        // ================= TRANSMISSION (6 signals: all 6 DEFINITION REQUIRED on K-Line TCM) =================
        unverifiedD42Signal("d42_at_torque_converter", "Automatic Transmission Torque Converter Status", "TCC Status", D42SignalCategory.TRANSMISSION, "state", ecuAddress = "0x18 / TCM (DEFINITION REQUIRED)", ecuModule = EcuModuleType.TRANSMISSION, min = 0.0, max = 3.0, decimals = 0),
        unverifiedD42Signal("d42_at_gear_selected", "Automatic Transmission Selected Gear", "AT Gear", D42SignalCategory.TRANSMISSION, "gear", ecuAddress = "0x18 / TCM (DEFINITION REQUIRED)", ecuModule = EcuModuleType.TRANSMISSION, min = 0.0, max = 6.0, decimals = 0),
        unverifiedD42Signal("d42_at_fluid_temp", "Automatic Transmission Fluid Temperature", "ATF Temp", D42SignalCategory.TRANSMISSION, "°C", ecuAddress = "0x18 / TCM (DEFINITION REQUIRED)", ecuModule = EcuModuleType.TRANSMISSION, min = -40.0, max = 160.0, decimals = 0),
        unverifiedD42Signal("d42_at_turbine_rpm", "Transmission Input Turbine Speed", "Turbine RPM", D42SignalCategory.TRANSMISSION, "RPM", ecuAddress = "0x18 / TCM (DEFINITION REQUIRED)", ecuModule = EcuModuleType.TRANSMISSION, min = 0.0, max = 8000.0, decimals = 0),
        unverifiedD42Signal("d42_at_range_switch", "Transmission Park / Neutral Range Switch", "PRNDL SW", D42SignalCategory.TRANSMISSION, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_clutch_switch", "Manual Clutch Pedal Switch State", "Clutch SW", D42SignalCategory.TRANSMISSION, "state", min = 0.0, max = 1.0, decimals = 0),

        // ================= THERMAL (6 signals: all 6 DEFINITION REQUIRED on Sirius D42) =================
        unverifiedD42Signal("d42_fan_high_status", "Cooling Fan High-Speed Status", "Fan High", D42SignalCategory.THERMAL, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_ac_pressure", "Air Conditioning Pressure", "A/C Press", D42SignalCategory.THERMAL, "kPa", min = 0.0, max = 3500.0, decimals = 0),
        unverifiedD42Signal("d42_fan_low_status", "Cooling Fan Low-Speed Status", "Fan Low", D42SignalCategory.THERMAL, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_ac_clutch_relay", "A/C Compressor Clutch Relay Status", "A/C Clutch", D42SignalCategory.THERMAL, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_ac_request_switch", "A/C Evaporator Request Switch", "A/C Req", D42SignalCategory.THERMAL, "state", min = 0.0, max = 1.0, decimals = 0),
        unverifiedD42Signal("d42_ac_pressure_volt", "A/C Pressure Transducer Voltage", "A/C Volts", D42SignalCategory.THERMAL, "V", min = 0.0, max = 5.0, decimals = 2)
    )

    val OEM_DTC_DEFINITIONS: List<OemDtcDefinition> = listOf(
        OemDtcDefinition(
            code = "P0107",
            description = "Manifold Absolute Pressure (MAP) Sensor Circuit Low Input (Sirius D42)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("5V reference open or shorted to ground", "Failed MAP sensor", "Damaged Sirius D42 harness pin"),
            diagnosticProcedure = listOf("Compare PID 010B KOEO (~100 kPa at sea level) with PID 0133 BARO")
        ),
        OemDtcDefinition(
            code = "P0108",
            description = "Manifold Absolute Pressure (MAP) Sensor Circuit High Input (Sirius D42)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Open MAP sensor ground circuit", "Signal shorted to 5V reference", "Failed MAP sensor"),
            diagnosticProcedure = listOf("Check MAP sensor ground continuity to ECM pin and inspect connector")
        ),
        OemDtcDefinition(
            code = "P0341",
            description = "Camshaft Position Sensor 'A' Circuit Range/Performance (Sirius D42)",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Faulty Hall-effect CMP sensor", "Stretched timing belt / jumped tooth", "Contaminated reluctor"),
            diagnosticProcedure = listOf("Inspect CMP connector, 5V/12V supply, and timing belt alignment marks")
        ),
        OemDtcDefinition(
            code = "P0404",
            description = "Exhaust Gas Recirculation Control Circuit Range/Performance (Lacetti/Aveo D42)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Carbon-fouled linear EGR pintle", "Sticking EGR feedback potentiometer"),
            diagnosticProcedure = listOf("Inspect EGR valve pintle movement and clean carbon deposits")
        ),
        OemDtcDefinition(
            code = "P0505",
            description = "Idle Air Control System Malfunction (Sirius D42 Stepper IAC)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Dirty throttle body / IAC stepper pintle", "Vacuum leak downstream of throttle plate", "IAC stepper coil open"),
            diagnosticProcedure = listOf("Inspect throttle bore and test IAC stepper coil windings (4-wire)")
        ),
        OemDtcDefinition(
            code = "P1500",
            description = "Immobilizer / Vehicle Speed Signal Fault (GM Daewoo Sirius D42)",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Transponder key / coil communication fault", "VSS signal dropout on cluster line"),
            diagnosticProcedure = listOf("Read-only check: verify security indicator state and battery voltage")
        ),
        OemDtcDefinition(
            code = "P1610",
            description = "Immobilizer Function Not Programmed or Communication Fault (GM Daewoo)",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Immo antenna ring wiring open", "Low battery during crank"),
            diagnosticProcedure = listOf("Verify immobilizer module supply fuses and antenna ring connector (no immo modification performed)")
        ),
        OemDtcDefinition(
            code = "P1628",
            description = "Immobilizer Communication Fault With Sirius D42 ECM (GM Daewoo)",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Broken K-line / serial immo data wire", "Faulty transponder"),
            diagnosticProcedure = listOf("Inspect immobilizer serial wire continuity between immo box and ECM")
        )
    )

    fun toOemManufacturerProfile(): OemManufacturerProfile {
        val ecuMap = mapOf(
            EcuModuleType.ENGINE to EcuAddressingSpec(
                moduleType = EcuModuleType.ENGINE,
                txId = "0x11",
                rxId = "0xF1",
                protocol = DiagnosticProtocol.KWP2000,
                supportLevel = SupportLevel.VERIFIED,
                notes = "Siemens VDO / Continental Sirius D42 ECM (ISO 14230-4 KWP2000 + EOBD Mode 01/02/03/07/09/0A; KWP 0x1A/0x18 read-only)"
            ),
            EcuModuleType.TRANSMISSION to EcuAddressingSpec(
                moduleType = EcuModuleType.TRANSMISSION,
                txId = "0x18",
                rxId = "0xF1",
                protocol = DiagnosticProtocol.KWP2000,
                supportLevel = SupportLevel.PARTIALLY_SUPPORTED,
                notes = "KWP2000 A/T module (if equipped; D42 local DIDs require verified definition)"
            ),
            EcuModuleType.ABS_ESP to EcuAddressingSpec(
                moduleType = EcuModuleType.ABS_ESP,
                txId = "K-Line",
                rxId = "0xF1",
                protocol = DiagnosticProtocol.KWP2000,
                supportLevel = SupportLevel.UNAVAILABLE,
                notes = "Dedicated K-Line pin / unverified address on standard ELM327 pin 7"
            ),
            EcuModuleType.AIRBAG_SRS to EcuAddressingSpec(
                moduleType = EcuModuleType.AIRBAG_SRS,
                txId = "K-Line",
                rxId = "0xF1",
                protocol = DiagnosticProtocol.KWP2000,
                supportLevel = SupportLevel.UNAVAILABLE,
                notes = "Dedicated SRS K-Line pin on GM Daewoo DLC (requires pin multiplexing)"
            )
        )

        return OemManufacturerProfile(
            id = PROFILE_ID,
            manufacturerName = DISPLAY_NAME,
            region = OemRegion.KOREAN,
            legacyProfile = ManufacturerProfile.GM_GMLAN,
            wmiPrefixes = CANDIDATE_WMI_PREFIXES,
            supportedProtocols = listOf(
                DiagnosticProtocol.KWP2000,
                DiagnosticProtocol.ISO_9141_2
            ),
            ecuAddressing = ecuMap,
            oemSensors = ALL_ENHANCED_SIGNALS.map { it.toOemSensorDefinition() },
            oemDtcDefinitions = OEM_DTC_DEFINITIONS,
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "1A", "18"),
            vehicleCompatibility = "Chevrolet Lacetti, Aveo, Rezzo, Tacuma, Spark; Daewoo Nexia/Matiz (only when Sirius D42 confirmed)",
            engineDefinitions = listOf("1.2L B12S1/F12S3", "1.4L F14D3", "1.6L F16D3", "1.8L F18D3", "0.8L/1.5L Daewoo (D42 confirmed only)"),
            standardObdSupport = SupportLevel.VERIFIED,
            udsMultiEcuSupport = SupportLevel.PARTIALLY_SUPPORTED,
            oemPidSupport = SupportLevel.PARTIALLY_SUPPORTED,
            oemDtcSupport = SupportLevel.VERIFIED,
            bodyChassisSupport = SupportLevel.UNAVAILABLE,
            ecuIdentifiers = CONFIRMED_ECU_TOKENS,
            hardwarePrefixes = CONFIRMED_HW_PREFIXES,
            softwarePrefixes = CONFIRMED_SW_PREFIXES,
            calibrationPrefixes = CONFIRMED_CAL_PREFIXES,
            requiresMultiFactorConfirmation = true,
            databaseVersion = ManufacturerProfileDatabase.DATABASE_VERSION
        )
    }

    /**
     * Multi-factor evaluation:
     * - NEVER selects CHEVROLET_SIRIUS_D42_EN from brand ("Chevrolet"), WMI ("KL1"),
     *   model year, or a single broad software prefix alone.
     * - Blocks auto-confirmation on CAN/UDS buses (Sirius D42 is ISO 14230-4 KWP2000 K-Line).
     * - Requires at least 2 independent identification factors including verified ECU/HW/SW/Cal proof.
     */
    fun evaluateMatch(
        vin: String,
        ecuName: String,
        hardwareNumber: String,
        softwareNumber: String,
        calibrationIds: List<String>,
        model: String,
        engineInfo: String,
        detectedProtocol: DiagnosticProtocol
    ): D42MatchAssessment {
        val factors = mutableListOf<String>()
        var ecuTokenMatched = false
        var hwMatched = false
        var swOrCalMatched = false
        var modelOrVinMatched = false
        var engineMatched = false

        val ecuUpper = ecuName.trim().uppercase()
        val hwUpper = hardwareNumber.trim().uppercase()
        val swUpper = softwareNumber.trim().uppercase()
        val calTokens = calibrationIds
            .flatMap { it.trim().uppercase().split(Regex("[\\s,;]+")) }
            .filter { it.isNotBlank() }

        if (CONFIRMED_ECU_TOKENS.any { token -> ecuUpper.contains(token) || calTokens.any { it.contains(token) } }) {
            ecuTokenMatched = true
            factors.add("ECU Identification ($ecuName)")
        }
        if (hwUpper.isNotBlank() && CONFIRMED_HW_PREFIXES.any { prefix -> hwUpper.startsWith(prefix) }) {
            hwMatched = true
            factors.add("Hardware Number ($hardwareNumber)")
        }
        val swHit = swUpper.isNotBlank() && CONFIRMED_SW_PREFIXES.any { prefix -> swUpper.startsWith(prefix) }
        val calHit = calTokens.any { cal -> CONFIRMED_CAL_PREFIXES.any { prefix -> cal.startsWith(prefix) } }
        if (swHit || calHit) {
            swOrCalMatched = true
            val label = listOfNotNull(
                softwareNumber.takeIf { swHit && it.isNotBlank() },
                calibrationIds.joinToString().takeIf { calHit && it.isNotBlank() }
            ).joinToString(" / ")
            factors.add("Software/Cal ID ($label)")
        }

        val cleanVin = vin.trim().uppercase()
        if (cleanVin.length >= 3 && cleanVin.substring(0, 3) in CANDIDATE_WMI_PREFIXES) {
            modelOrVinMatched = true
            factors.add("VIN WMI (${cleanVin.take(3)})")
        }

        // Ignore model-year numerals so unsupported year strings never influence D42 matching
        val modelWithoutYears = model.uppercase().replace(Regex("\\b(19|20)\\d{2}\\b"), " ").trim()
        if (CANDIDATE_MODEL_KEYWORDS.any { kw -> Regex("\\b$kw\\b").containsMatchIn(modelWithoutYears) }) {
            modelOrVinMatched = true
            factors.add("Vehicle Model (${modelWithoutYears.ifBlank { model }})")
        }

        val engineUpper = engineInfo.trim().uppercase()
        if (SIRIUS_D42_ENGINE_HINTS.any { hint -> engineUpper.contains(hint) }) {
            engineMatched = true
            factors.add("Engine ($engineInfo)")
        }

        val isKLineProtocol = detectedProtocol == DiagnosticProtocol.KWP2000 ||
            detectedProtocol == DiagnosticProtocol.ISO_9141_2
        val isCanOnlyBus = detectedProtocol == DiagnosticProtocol.ISO_15765_4_CAN ||
            detectedProtocol == DiagnosticProtocol.UDS_ISO_14229 ||
            detectedProtocol == DiagnosticProtocol.ISO_TP

        if (isKLineProtocol) {
            factors.add("Protocol (${detectedProtocol.displayName})")
        }

        // Sirius D42 is a K-Line KWP2000 ECU: never auto-confirm on CAN/UDS buses
        if (isCanOnlyBus) {
            val shouldPrompt = (ecuTokenMatched && (hwMatched || swOrCalMatched))
            return D42MatchAssessment(
                isConfirmedMatch = false,
                requiresConfirmation = shouldPrompt,
                confidence = if (shouldPrompt) IdentificationConfidence.PARTIALLY_IDENTIFIED else IdentificationConfidence.UNKNOWN,
                matchedFactors = factors,
                reason = "Active bus is ${detectedProtocol.displayName}; Chevrolet Sirius D42 requires K-Line KWP2000 and is not auto-selected on CAN."
            )
        }

        // Count independent corroborating factor groups (must be >= 2 with strong ECU/HW/SW proof)
        val independentFactorCount = listOf(
            ecuTokenMatched,
            hwMatched,
            swOrCalMatched,
            modelOrVinMatched,
            engineMatched,
            detectedProtocol == DiagnosticProtocol.KWP2000
        ).count { it }

        val hasStrongEcuProof = ecuTokenMatched || hwMatched || swOrCalMatched
        if (hasStrongEcuProof && independentFactorCount >= 2 && (ecuTokenMatched || hwMatched || (swOrCalMatched && modelOrVinMatched && detectedProtocol == DiagnosticProtocol.KWP2000))) {
            return D42MatchAssessment(
                isConfirmedMatch = true,
                requiresConfirmation = false,
                confidence = IdentificationConfidence.CONFIRMED,
                matchedFactors = factors,
                reason = "Confirmed $DISPLAY_NAME via multi-factor match: ${factors.joinToString(", ")}"
            )
        }

        // Uncertain candidate: keep behind explicit manual user confirmation
        val isLegacyDaewooModel = Regex("\\b(NEXIA|MATIZ)\\b").containsMatchIn(modelWithoutYears)
        if (hasStrongEcuProof || (modelOrVinMatched && (detectedProtocol == DiagnosticProtocol.KWP2000 || engineMatched || isLegacyDaewooModel))) {
            return D42MatchAssessment(
                isConfirmedMatch = false,
                requiresConfirmation = true,
                confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED,
                matchedFactors = factors,
                reason = "Possible Chevrolet Sirius D42 candidate (${factors.joinToString(", ")}), but multiple independent factors are not confirmed — user confirmation required."
            )
        }

        return D42MatchAssessment(
            isConfirmedMatch = false,
            requiresConfirmation = false,
            confidence = IdentificationConfidence.UNKNOWN,
            matchedFactors = factors,
            reason = "Insufficient independent factors for Chevrolet Sirius D42 (brand/WMI/year/single prefix alone is never sufficient)."
        )
    }

    /**
     * Read-only KWP2000 service 0x1A (ReadEcuIdentification) query helper.
     * Queries standard ISO 14230-3 local IDs 0x80 (ECU ID), 0x90 (VIN), 0x9A (ECU Calibration/SW).
     * Never sends flash, EEPROM, immobilizer, or write services.
     */
    suspend fun readKwpEcuIdentification(engine: Elm327Engine): KwpEcuIdentification {
        val rawRecords = linkedMapOf<String, String>()
        var hwNumber: String? = null
        var swNumber: String? = null
        var calId: String? = null
        var vin: String? = null
        var ecuName: String? = null

        val queries = listOf("1A80", "1A90", "1A9A")
        for (cmd in queries) {
            val res = engine.executeCommandParsed(cmd, timeoutMs = 2000L)
            if (res is ElmResponseParseResult.Success) {
                rawRecords[cmd] = res.cleanedPayload
                val frames = IsoTpAssembler.assemble(res.lines, defaultEcu = "11")
                val localId = cmd.substring(2, 4).toInt(16)
                for (frame in frames) {
                    if (!frame.isComplete) continue
                    val idx = findSubsequence(frame.dataBytes, listOf(0x5A, localId))
                    if (idx >= 0) {
                        val text = IsoTpAssembler.extractAscii(frame.dataBytes, idx + 2)
                        when (cmd) {
                            "1A80" -> {
                                if (text.isNotBlank()) {
                                    ecuName = text
                                    if (hwNumber == null && text.length >= 6) hwNumber = text
                                }
                            }
                            "1A90" -> {
                                val candidate = text.filter { it.isLetterOrDigit() }.uppercase()
                                if (VinDecoder.isValidVin(candidate.take(17))) {
                                    vin = candidate.take(17)
                                }
                            }
                            "1A9A" -> {
                                if (text.isNotBlank()) {
                                    calId = text
                                    swNumber = text
                                }
                            }
                        }
                    }
                }
            }
        }

        return KwpEcuIdentification(
            ecuHardwareNumber = hwNumber,
            ecuSoftwareNumber = swNumber,
            calibrationId = calId,
            vin = vin,
            ecuSystemName = ecuName,
            rawRecords = rawRecords
        )
    }

    /**
     * Read-only KWP2000 Service 0x18 (ReadDiagnosticTroubleCodesByStatus: 18 00 FF 00 -> 58 <count> [hi lo status]...).
     */
    fun decodeKwp18Dtcs(
        lines: List<String>,
        oemProfile: OemManufacturerProfile = toOemManufacturerProfile()
    ): List<DetectedDtc> {
        val frames = IsoTpAssembler.assemble(lines, defaultEcu = "11")
        val out = linkedMapOf<String, DetectedDtc>()
        for (frame in frames) {
            if (!frame.isComplete) continue
            val bytes = frame.dataBytes
            val idx = bytes.indexOf(0x58)
            if (idx < 0 || idx + 1 >= bytes.size) continue
            val count = bytes[idx + 1]
            val records = bytes.drop(idx + 2)
            var i = 0
            var parsed = 0
            while (i + 2 < records.size && parsed < count.coerceAtLeast(1)) {
                val hi = records[i]
                val lo = records[i + 1]
                val status = records[i + 2]
                val code = DtcDecoder.decodeDtcBytes(hi, lo)
                if (code != null) {
                    val statusType = when {
                        (status and 0x20) != 0 || (status and 0x80) != 0 -> DtcStatusType.STORED
                        (status and 0x40) != 0 -> DtcStatusType.PENDING
                        else -> DtcStatusType.UDS_CURRENT
                    }
                    out[code] = DetectedDtc(
                        code = code,
                        info = DtcDatabase.lookup(code, oemProfile),
                        ecuSource = "Sirius D42 ECM (KWP 0x11)",
                        statusType = statusType,
                        milRequested = (status and 0x80) != 0,
                        rawStatusByte = status
                    )
                }
                i += 3
                parsed++
            }
        }
        return out.values.toList()
    }

    private fun findSubsequence(bytes: List<Int>, pattern: List<Int>): Int {
        if (pattern.isEmpty() || bytes.size < pattern.size) return -1
        for (i in 0..(bytes.size - pattern.size)) {
            if (bytes.subList(i, i + pattern.size) == pattern) return i
        }
        return -1
    }
}
