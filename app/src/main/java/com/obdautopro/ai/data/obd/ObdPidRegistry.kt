package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.PidCategory

object ObdPidRegistry {

    // ENGINE
    val ENGINE_LOAD = ObdPid("0104", "Calculated Engine Load", "Load", "%", 0.0, 100.0, 1, PidCategory.ENGINE, 1, validReferenceRange = 10.0..95.0)
    val COOLANT_TEMP = ObdPid("0105", "Coolant Temperature", "Coolant", "°C", -40.0, 140.0, 1, PidCategory.ENGINE, 0, validReferenceRange = 75.0..105.0)
    val RPM = ObdPid("010C", "Engine RPM", "RPM", "rpm", 0.0, 8000.0, 2, PidCategory.ENGINE, 0, validReferenceRange = 600.0..6500.0)
    val TIMING_ADVANCE = ObdPid("010E", "Timing Advance", "Timing", "°", -64.0, 63.5, 1, PidCategory.ENGINE, 1, validReferenceRange = -10.0..45.0)
    val ABSOLUTE_LOAD = ObdPid("0143", "Absolute Load Value", "Abs Load", "%", 0.0, 250.0, 2, PidCategory.ENGINE, 1, validReferenceRange = 10.0..180.0)
    val ENGINE_OIL_TEMP = ObdPid("015C", "Engine Oil Temperature", "Oil Temp", "°C", -40.0, 160.0, 1, PidCategory.ENGINE, 0, validReferenceRange = 70.0..125.0)

    // AIR INTAKE
    val MAP = ObdPid("010B", "Intake Manifold Pressure (MAP)", "MAP", "kPa", 0.0, 255.0, 1, PidCategory.AIR, 0, validReferenceRange = 20.0..105.0)
    val INTAKE_AIR_TEMP = ObdPid("010F", "Intake Air Temperature", "IAT", "°C", -40.0, 120.0, 1, PidCategory.AIR, 0, validReferenceRange = -10.0..65.0)
    val MAF = ObdPid("0110", "Mass Air Flow (MAF)", "MAF", "g/s", 0.0, 655.35, 2, PidCategory.AIR, 2, validReferenceRange = 1.5..220.0)
    val BAROMETRIC_PRESSURE = ObdPid("0133", "Barometric Pressure", "Baro", "kPa", 0.0, 255.0, 1, PidCategory.AIR, 0, validReferenceRange = 80.0..105.0)
    val AMBIENT_AIR_TEMP = ObdPid("0146", "Ambient Air Temperature", "Ambient", "°C", -40.0, 215.0, 1, PidCategory.AIR, 0, validReferenceRange = -20.0..50.0)
    val BOOST_PRESSURE = ObdPid("0170", "Boost Pressure Control", "Boost", "kPa", 0.0, 350.0, 2, PidCategory.AIR, 1, validReferenceRange = 90.0..260.0)

    // FUEL SYSTEM
    val STFT_B1 = ObdPid("0106", "Short Term Fuel Trim (B1)", "STFT B1", "%", -100.0, 99.2, 1, PidCategory.FUEL, 1, validReferenceRange = -10.0..10.0)
    val LTFT_B1 = ObdPid("0107", "Long Term Fuel Trim (B1)", "LTFT B1", "%", -100.0, 99.2, 1, PidCategory.FUEL, 1, validReferenceRange = -10.0..10.0)
    val STFT_B2 = ObdPid("0108", "Short Term Fuel Trim (B2)", "STFT B2", "%", -100.0, 99.2, 1, PidCategory.FUEL, 1, validReferenceRange = -10.0..10.0)
    val LTFT_B2 = ObdPid("0109", "Long Term Fuel Trim (B2)", "LTFT B2", "%", -100.0, 99.2, 1, PidCategory.FUEL, 1, validReferenceRange = -10.0..10.0)
    val FUEL_PRESSURE = ObdPid("010A", "Fuel Pressure (Gauge)", "Fuel Press", "kPa", 0.0, 765.0, 1, PidCategory.FUEL, 0, validReferenceRange = 250.0..480.0)
    val FUEL_RAIL_PRESSURE = ObdPid("0122", "Fuel Rail Pressure (Rel)", "Rail Press", "kPa", 0.0, 5177.265, 2, PidCategory.FUEL, 1)
    val FUEL_RAIL_GAUGE_PRESSURE = ObdPid("0123", "Fuel Rail Gauge Pressure", "Rail Direct", "kPa", 0.0, 655350.0, 2, PidCategory.FUEL, 0)
    val FUEL_LEVEL = ObdPid(
        "012F",
        "Fuel Tank Level Input",
        "Fuel Level",
        "%",
        0.0,
        100.0,
        1,
        PidCategory.FUEL,
        1
    )
    val COMMANDED_EQUIV_RATIO = ObdPid("0144", "Commanded Equivalence Ratio", "Equiv Ratio", "λ", 0.0, 2.0, 2, PidCategory.FUEL, 3, validReferenceRange = 0.90..1.10)
    val FUEL_RAIL_ABS_PRESSURE = ObdPid("0159", "Fuel Rail Absolute Pressure", "Rail Abs", "kPa", 0.0, 655350.0, 2, PidCategory.FUEL, 0)
    val ENGINE_FUEL_RATE = ObdPid("015E", "Engine Fuel Rate", "Fuel Rate", "L/h", 0.0, 3212.75, 2, PidCategory.FUEL, 2)

    // EXHAUST & O2
    val O2_B1S1 = ObdPid("0114", "O2 Sensor B1S1 Voltage", "O2 B1S1", "V", 0.0, 1.275, 2, PidCategory.EXHAUST, 3, validReferenceRange = 0.1..0.95)
    val O2_B1S2 = ObdPid("0115", "O2 Sensor B1S2 Voltage", "O2 B1S2", "V", 0.0, 1.275, 2, PidCategory.EXHAUST, 3, validReferenceRange = 0.2..0.85)
    val O2_LAMBDA_B1S1 = ObdPid("0124", "Wideband O2 Lambda B1S1", "Lambda", "λ", 0.0, 2.0, 4, PidCategory.EXHAUST, 3, validReferenceRange = 0.94..1.06)
    val CATALYST_TEMP_B1S1 = ObdPid("013C", "Catalyst Temp (B1S1)", "Cat B1S1", "°C", -40.0, 1200.0, 2, PidCategory.EXHAUST, 0, validReferenceRange = 250.0..850.0)
    val CATALYST_TEMP_B2S1 = ObdPid("013E", "Catalyst Temp (B2S1)", "Cat B2S1", "°C", -40.0, 1200.0, 2, PidCategory.EXHAUST, 0, validReferenceRange = 250.0..850.0)
    val EGT_BANK1 = ObdPid("0178", "Exhaust Gas Temperature", "EGT", "°C", -40.0, 1200.0, 2, PidCategory.EXHAUST, 0, validReferenceRange = 180.0..880.0)

    // THROTTLE & PEDAL
    val THROTTLE_POSITION = ObdPid("0111", "Throttle Position", "Throttle", "%", 0.0, 100.0, 1, PidCategory.THROTTLE, 1, validReferenceRange = 0.0..100.0)
    val REL_THROTTLE_POS = ObdPid("0145", "Relative Throttle Position", "Rel Throttle", "%", 0.0, 100.0, 1, PidCategory.THROTTLE, 1)
    val PEDAL_POS_D = ObdPid("0149", "Accelerator Pedal Position D", "Pedal D", "%", 0.0, 100.0, 1, PidCategory.THROTTLE, 1)
    val PEDAL_POS_E = ObdPid("014A", "Accelerator Pedal Position E", "Pedal E", "%", 0.0, 100.0, 1, PidCategory.THROTTLE, 1)

    // ELECTRICAL
    val CONTROL_MODULE_VOLTAGE = ObdPid("0142", "Control Module Voltage", "ECU Volts", "V", 0.0, 20.0, 2, PidCategory.ELECTRICAL, 2, validReferenceRange = 12.2..14.8)

    // EMISSIONS
    val RUN_TIME = ObdPid("011F", "Engine Run Time", "Run Time", "s", 0.0, 65535.0, 2, PidCategory.EMISSIONS, 0)
    val DIST_MIL_ON = ObdPid("0121", "Distance With MIL On", "MIL Dist", "km", 0.0, 65535.0, 2, PidCategory.EMISSIONS, 0)
    val COMMANDED_EGR = ObdPid("012C", "Commanded EGR", "EGR Cmd", "%", 0.0, 100.0, 1, PidCategory.EMISSIONS, 1)
    val EGR_ERROR = ObdPid("012D", "EGR Error", "EGR Err", "%", -100.0, 99.2, 1, PidCategory.EMISSIONS, 1, validReferenceRange = -10.0..10.0)
    val COMMANDED_EVAP = ObdPid("012E", "Commanded EVAP Purge", "EVAP", "%", 0.0, 100.0, 1, PidCategory.EMISSIONS, 1)
    val DIST_CODES_CLEARED = ObdPid("0131", "Distance Since Codes Cleared", "Clear Dist", "km", 0.0, 65535.0, 2, PidCategory.EMISSIONS, 0)
    val EVAP_VAPOR_PRESSURE = ObdPid("0132", "EVAP System Vapor Pressure", "EVAP Press", "Pa", -8192.0, 8191.75, 2, PidCategory.EMISSIONS, 1)
    val TIME_MIL_ON = ObdPid("014D", "Time Run With MIL On", "MIL Time", "min", 0.0, 65535.0, 2, PidCategory.EMISSIONS, 0)
    val TIME_CODES_CLEARED = ObdPid("014E", "Time Since Trouble Codes Cleared", "Clear Time", "min", 0.0, 65535.0, 2, PidCategory.EMISSIONS, 0)

    // DIESEL / DPF (Only queried when ECU bitmap / Diesel profile supports them)
    val DPF_DIFF_PRESSURE = ObdPid("017A", "DPF Differential Pressure", "DPF Press", "kPa", 0.0, 327.67, 2, PidCategory.DIESEL, 2, validReferenceRange = 0.0..25.0)
    val DPF_TEMP = ObdPid("017C", "DPF Temperature", "DPF Temp", "°C", -40.0, 900.0, 2, PidCategory.DIESEL, 0, validReferenceRange = 150.0..650.0)
    val DPF_SOOT_LOAD_OEM = ObdPid("22114F", "DPF Soot Load (Manufacturer UDS)", "Soot Load", "%", 0.0, 100.0, 1, PidCategory.DIESEL, 1, isManufacturerSpecific = true)

    // TRANSMISSION (Standard speed + 01A4 gear + scalable OEM DIDs)
    val SPEED = ObdPid("010D", "Vehicle Speed", "Speed", "km/h", 0.0, 260.0, 1, PidCategory.TRANSMISSION, 0)
    val TRANSMISSION_ACTUAL_GEAR = ObdPid("01A4", "Transmission Actual Gear", "Gear", "gear", 0.0, 10.0, 4, PidCategory.TRANSMISSION, 0)
    val TRANSMISSION_TEMP_OEM = ObdPid("221674", "Transmission Fluid Temp (UDS)", "ATF Temp", "°C", -40.0, 160.0, 2, PidCategory.TRANSMISSION, 1, isManufacturerSpecific = true)

    val ALL_STANDARD_PIDS: List<ObdPid> = listOf(
        RPM, ENGINE_LOAD, COOLANT_TEMP, TIMING_ADVANCE, ABSOLUTE_LOAD, ENGINE_OIL_TEMP,
        MAP, INTAKE_AIR_TEMP, MAF, BAROMETRIC_PRESSURE, AMBIENT_AIR_TEMP, BOOST_PRESSURE,
        STFT_B1, LTFT_B1, STFT_B2, LTFT_B2, FUEL_PRESSURE, FUEL_RAIL_PRESSURE, FUEL_RAIL_GAUGE_PRESSURE,
        FUEL_LEVEL, COMMANDED_EQUIV_RATIO, FUEL_RAIL_ABS_PRESSURE, ENGINE_FUEL_RATE,
        O2_B1S1, O2_B1S2, O2_LAMBDA_B1S1, CATALYST_TEMP_B1S1, CATALYST_TEMP_B2S1, EGT_BANK1,
        THROTTLE_POSITION, REL_THROTTLE_POS, PEDAL_POS_D, PEDAL_POS_E,
        CONTROL_MODULE_VOLTAGE,
        RUN_TIME, DIST_MIL_ON, COMMANDED_EGR, EGR_ERROR, COMMANDED_EVAP, DIST_CODES_CLEARED,
        EVAP_VAPOR_PRESSURE, TIME_MIL_ON, TIME_CODES_CLEARED,
        DPF_DIFF_PRESSURE, DPF_TEMP,
        SPEED, TRANSMISSION_ACTUAL_GEAR
    )

    val ALL_EXTENSIBLE_PIDS: List<ObdPid> = ALL_STANDARD_PIDS + listOf(
        DPF_SOOT_LOAD_OEM,
        TRANSMISSION_TEMP_OEM
    )

    // Preserve Phase 1 baseline list name for existing callers/tests
    val STANDARD_PIDS: List<ObdPid> = listOf(
        RPM,
        SPEED,
        COOLANT_TEMP,
        INTAKE_AIR_TEMP,
        THROTTLE_POSITION,
        ENGINE_LOAD,
        MAP,
        CONTROL_MODULE_VOLTAGE
    )

    fun findByCode(code: String): ObdPid? {
        val normalized = code.trim().uppercase()
        return ALL_EXTENSIBLE_PIDS.firstOrNull { it.code == normalized }
    }
}
