package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DtcFamily
import com.obdautopro.ai.domain.models.DtcInfo
import com.obdautopro.ai.domain.models.DtcSeverity
import com.obdautopro.ai.domain.models.OemManufacturerProfile

object DtcDatabase {

    private val ENTRIES: List<DtcInfo> = listOf(
        DtcInfo(
            code = "P0101",
            family = DtcFamily.POWERTRAIN,
            description = "Mass or Volume Air Flow Sensor 'A' Circuit Range/Performance",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Contaminated MAF sensing wire", "Intake air leak downstream of MAF", "Restricted air filter", "MAF wiring harness or reference voltage fault"),
            symptoms = listOf("Hesitation under acceleration", "Rough idle", "Elevated fuel trims"),
            diagnosticProcedure = listOf("Inspect air intake ducting for cracks or loose clamps", "Check MAF g/s at idle (typically 2.0–5.5 g/s on 2.0L engine)", "Compare calculated load vs MAF reading"),
            recommendedTests = listOf("Smoke test intake tract", "Measure 5V reference and ground at MAF connector", "Monitor STFT/LTFT at idle and 2500 RPM"),
            repairSuggestions = listOf("Repair unmetered vacuum leaks before replacing MAF", "Clean MAF sensor with dedicated MAF cleaner if contaminated"),
            relatedCodes = listOf("P0171", "P0174", "P0102")
        ),
        DtcInfo(
            code = "P0113",
            family = DtcFamily.POWERTRAIN,
            description = "Intake Air Temperature Sensor 1 Circuit High (Bank 1)",
            severity = DtcSeverity.LOW,
            possibleCauses = listOf("Open IAT signal or ground circuit", "Unplugged IAT / MAF connector", "Faulty IAT thermistor"),
            symptoms = listOf("Check Engine Light", "Slightly rich cold-start fueling"),
            diagnosticProcedure = listOf("Verify IAT connector is seated", "Check PID 010F — open circuit typically reads -40°C"),
            recommendedTests = listOf("Measure sensor resistance vs ambient temperature chart", "Check 5V pull-up voltage on signal wire"),
            repairSuggestions = listOf("Repair open connector pin or wiring before replacing sensor"),
            relatedCodes = listOf("P0112", "P0102")
        ),
        DtcInfo(
            code = "P0128",
            family = DtcFamily.POWERTRAIN,
            description = "Coolant Thermostat (Coolant Temperature Below Thermostat Regulating Temperature)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Thermostat stuck partially open", "Skewed Engine Coolant Temp (ECT) sensor", "Low coolant level or trapped air"),
            symptoms = listOf("Slow cabin heater warm-up", "Coolant temp staying below 75–80°C on highway", "Reduced fuel economy"),
            diagnosticProcedure = listOf("Log PID 0105 from cold start to operating temp", "Verify upper radiator hose temperature vs ECU reading"),
            recommendedTests = listOf("Infrared thermometer check on thermostat housing", "Verify coolant level and cooling fan operation"),
            repairSuggestions = listOf("Replace stuck-open thermostat and bleed cooling system"),
            relatedCodes = listOf("P0116", "P0118")
        ),
        DtcInfo(
            code = "P0171",
            family = DtcFamily.POWERTRAIN,
            description = "System Too Lean (Bank 1)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Vacuum or PCV hose leak", "Low fuel rail pressure or clogged filter", "Under-reporting MAF sensor", "Exhaust leak upstream of O2 B1S1"),
            symptoms = listOf("Rough idle", "Lean stumble", "Positive LTFT > +15%"),
            diagnosticProcedure = listOf("Compare STFT + LTFT at idle vs 2500 RPM", "If trims drop toward 0% at 2500 RPM, suspect vacuum leak; if trims climb under load, suspect fuel delivery or MAF"),
            recommendedTests = listOf("Intake smoke test", "Fuel rail pressure gauge test", "Check O2 B1S1 switching voltage"),
            repairSuggestions = listOf("Fix vacuum/PCV leaks or fuel pressure restriction"),
            relatedCodes = listOf("P0174", "P0101", "P0300")
        ),
        DtcInfo(
            code = "P0172",
            family = DtcFamily.POWERTRAIN,
            description = "System Too Rich (Bank 1)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Leaking fuel injector", "Stuck-open EVAP purge valve", "Excessive fuel pressure", "Skewed MAF or ECT reading"),
            symptoms = listOf("Black exhaust smoke", "Fuel odor", "Negative LTFT < -15%"),
            diagnosticProcedure = listOf("Check EVAP purge solenoid for vacuum leak when unpowered", "Monitor fuel rail pressure key-on engine-off leakdown"),
            recommendedTests = listOf("Pinch/block EVAP purge line temporarily while watching STFT", "Injector balance test"),
            repairSuggestions = listOf("Replace stuck-open purge valve or leaking injector"),
            relatedCodes = listOf("P0175", "P0441")
        ),
        DtcInfo(
            code = "P0300",
            family = DtcFamily.POWERTRAIN,
            description = "Random / Multiple Cylinder Misfire Detected",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Worn spark plugs or ignition coils", "Vacuum leak / lean mixture", "Low fuel pressure", "Low compression or timing issue"),
            symptoms = listOf("Engine shaking / flashing MIL if severe", "Loss of power", "Unburned fuel smell"),
            diagnosticProcedure = listOf("Check Mode 06 misfire counters per cylinder", "Inspect freeze frame RPM/load and fuel trims"),
            recommendedTests = listOf("Check spark plugs and coil secondary waveform", "Fuel pressure and injector pulse test", "Compression test if mechanical"),
            repairSuggestions = listOf("Address lean/fuel causes before replacing ignition parts; protect catalytic converter from prolonged flashing MIL misfires"),
            relatedCodes = listOf("P0301", "P0302", "P0171")
        ),
        DtcInfo(
            code = "P0301",
            family = DtcFamily.POWERTRAIN,
            description = "Cylinder 1 Misfire Detected",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Faulty Cylinder 1 ignition coil or spark plug", "Clogged/dead Cylinder 1 injector", "Low compression on Cylinder 1"),
            symptoms = listOf("Single-cylinder stumble", "Rough idle"),
            diagnosticProcedure = listOf("Swap Cylinder 1 coil with Cylinder 2 and check if misfire moves to P0302"),
            recommendedTests = listOf("Coil swap test", "Spark plug inspection", "Injector resistance & compression check"),
            repairSuggestions = listOf("Replace faulty coil/plug or service injector based on swap test"),
            relatedCodes = listOf("P0300", "P0302")
        ),
        DtcInfo(
            code = "P0420",
            family = DtcFamily.POWERTRAIN,
            description = "Catalyst System Efficiency Below Threshold (Bank 1)",
            severity = DtcSeverity.MEDIUM,
            possibleCauses = listOf("Degraded three-way catalytic converter", "Exhaust leak between B1S1 and B1S2", "Lazy upstream or downstream O2 sensor"),
            symptoms = listOf("Check Engine Light", "Fails emissions inspection"),
            diagnosticProcedure = listOf("Compare B1S1 (rapidly switching) vs B1S2 (steady ~0.6–0.7V) at steady cruise", "Check for exhaust leaks and fuel trim codes first"),
            recommendedTests = listOf("Graph PID 0114 vs 0115 at 2000 RPM hot", "Exhaust backpressure & leak check"),
            repairSuggestions = listOf("Fix any exhaust leaks or misfire/fuel trim faults before replacing catalytic converter"),
            relatedCodes = listOf("P0430", "P0136")
        ),
        DtcInfo(
            code = "P0442",
            family = DtcFamily.POWERTRAIN,
            description = "Evaporative Emission System Leak Detected (Small Leak)",
            severity = DtcSeverity.LOW,
            possibleCauses = listOf("Loose or damaged fuel filler cap seal", "Cracked EVAP vapor line", "Weeping purge or vent solenoid"),
            symptoms = listOf("MIL illuminated", "No drivability change"),
            diagnosticProcedure = listOf("Inspect gas cap gasket and filler neck", "Check EVAP vapor pressure PID 0132"),
            recommendedTests = listOf("EVAP system smoke test", "Commanded purge/vent seal verification"),
            repairSuggestions = listOf("Replace worn fuel cap or leaking EVAP hose"),
            relatedCodes = listOf("P0455", "P0456")
        ),
        DtcInfo(
            code = "P0562",
            family = DtcFamily.POWERTRAIN,
            description = "System Voltage Low",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Weak/discharged 12V battery", "Failing alternator or serpentine belt", "Corroded battery terminals or engine ground strap"),
            symptoms = listOf("Dim lights", "Multiple U-code communication errors", "Slow cranking"),
            diagnosticProcedure = listOf("Check PID 0142 engine-off (~12.4–12.7V) vs engine-running (~13.8–14.5V)"),
            recommendedTests = listOf("Battery load test", "Alternator ripple & charging voltage drop test"),
            repairSuggestions = listOf("Clean terminals, test battery/alternator before diagnosing downstream ECU U-codes"),
            relatedCodes = listOf("U0100", "U0121")
        ),
        DtcInfo(
            code = "P0700",
            family = DtcFamily.POWERTRAIN,
            description = "Transmission Control System (MIL Request)",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Fault stored in Transmission Control Module (TCM)", "Shift solenoid or transmission range sensor fault", "Low or degraded ATF"),
            symptoms = listOf("Harsh or delayed shifts", "Limp-home gear lock", "MIL illuminated"),
            diagnosticProcedure = listOf("Scan Transmission ECU (7E1/7E9) directly for specific TCM DTCs"),
            recommendedTests = listOf("Full ECU scan on TCM", "Inspect ATF fluid level, color, and temperature"),
            repairSuggestions = listOf("Always retrieve the underlying TCM fault code; P0700 only flags that the TCM requested the MIL"),
            relatedCodes = listOf("P0715", "P0730", "U0101")
        ),
        DtcInfo(
            code = "P2002",
            family = DtcFamily.POWERTRAIN,
            description = "Diesel Particulate Filter Efficiency Below Threshold (Bank 1)",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Cracked DPF substrate", "Plugged DPF / failed differential pressure sensor hoses", "Aborted regenerations due to thermostat/EGR/glow plug faults"),
            symptoms = listOf("Reduced engine power / limp mode", "Frequent regeneration attempts", "Elevated DPF differential pressure"),
            diagnosticProcedure = listOf("Check DPF differential pressure PID 017A at idle and 2500 RPM", "Inspect rubber differential pressure lines for splits"),
            recommendedTests = listOf("Verify pressure sensor zero-offset KOEO", "Check coolant temp & EGR faults preventing regen"),
            repairSuggestions = listOf("Resolve upstream thermal/EGR faults and sensor hoses before DPF cleaning or replacement"),
            relatedCodes = listOf("P2463", "P2452")
        ),
        DtcInfo(
            code = "C0035",
            family = DtcFamily.CHASSIS,
            description = "Left Front Wheel Speed Sensor Circuit",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Damaged wheel speed sensor or tone ring", "Broken sensor wiring in wheel well", "Excessive wheel bearing play"),
            symptoms = listOf("ABS and Traction Control lights ON", "Premature ABS activation"),
            diagnosticProcedure = listOf("Scan ABS/ESP module for live wheel speed comparison while rolling"),
            recommendedTests = listOf("Inspect sensor air gap, wiring flex point, and resistance/AC signal"),
            repairSuggestions = listOf("Repair damaged harness or replace faulty wheel speed sensor"),
            relatedCodes = listOf("C0040", "U0121")
        ),
        DtcInfo(
            code = "B0001",
            family = DtcFamily.BODY,
            description = "Driver Frontal Stage 1 Airbag Deployment Control",
            severity = DtcSeverity.CRITICAL,
            possibleCauses = listOf("Open/short in clockspring (spiral cable)", "High resistance at steering wheel airbag connector", "Faulty SRS module"),
            symptoms = listOf("Airbag / SRS warning light ON", "Airbag system inhibited"),
            diagnosticProcedure = listOf("CAUTION: Follow OEM SRS disconnect & capacitor discharge time before probing connectors"),
            recommendedTests = listOf("Read SRS live squib resistance via manufacturer UDS diagnostics"),
            repairSuggestions = listOf("Service clockspring or harness per strict SRS safety procedures"),
            relatedCodes = listOf("B0002", "B1000")
        ),
        DtcInfo(
            code = "U0100",
            family = DtcFamily.NETWORK,
            description = "Lost Communication With ECM/PCM 'A'",
            severity = DtcSeverity.CRITICAL,
            possibleCauses = listOf("CAN-H / CAN-L bus wiring open or shorted", "Missing ECM power or ground", "Low battery voltage"),
            symptoms = listOf("No-start or stalling", "Multiple warning lights across IPC/ABS/TCM"),
            diagnosticProcedure = listOf("Check battery voltage and ECM main relay fuses first", "Measure CAN bus termination resistance (should be ~60 Ω with battery disconnected)"),
            recommendedTests = listOf("CAN-H (~2.6V) and CAN-L (~2.4V) multimeter/oscilloscope check", "Verify 60-ohm bus termination"),
            repairSuggestions = listOf("Verify power/ground and CAN bus integrity before suspecting ECM failure"),
            relatedCodes = listOf("U0101", "U0121", "P0562")
        ),
        DtcInfo(
            code = "U0121",
            family = DtcFamily.NETWORK,
            description = "Lost Communication With Anti-Lock Brake System (ABS) Control Module",
            severity = DtcSeverity.HIGH,
            possibleCauses = listOf("Blown ABS module fuse", "Corroded ABS connector or ground", "CAN bus interruption to ABS"),
            symptoms = listOf("ABS/ESP warning lamps", "Speedometer dropout on some models"),
            diagnosticProcedure = listOf("Verify ABS module responds on Full ECU Scan", "Check ABS ignition and constant battery feeds"),
            recommendedTests = listOf("Load-test ABS power and ground pins", "Check CAN-H/CAN-L continuity to gateway"),
            repairSuggestions = listOf("Repair fuse, ground, or CAN branch wiring"),
            relatedCodes = listOf("U0100", "C0035")
        )
    )

    private val BY_CODE = ENTRIES.associateBy { it.code }

    fun allEntries(): List<DtcInfo> = ENTRIES

    fun search(query: String): List<DtcInfo> {
        val q = query.trim().uppercase()
        if (q.isEmpty()) return ENTRIES
        return ENTRIES.filter {
            it.code.contains(q) ||
                it.description.uppercase().contains(q) ||
                it.family.label.uppercase().contains(q)
        }
    }

    fun lookup(code: String, oemProfile: OemManufacturerProfile? = null): DtcInfo {
        val normalized = code.trim().uppercase()
        oemProfile?.oemDtcDefinitions?.firstOrNull { it.code.equals(normalized, ignoreCase = true) }?.let { oem ->
            return DtcInfo(
                code = oem.code,
                family = DtcFamily.fromCode(oem.code),
                description = oem.description,
                severity = oem.severity,
                possibleCauses = oem.possibleCauses,
                symptoms = listOf("Manufacturer-specific fault on ${oemProfile.manufacturerName} ECU"),
                diagnosticProcedure = oem.diagnosticProcedure,
                recommendedTests = listOf("Verify wiring harness, sensor signal, and OEM service bulletin"),
                repairSuggestions = listOf("Inspect electrical integrity before component replacement"),
                relatedCodes = emptyList()
            )
        }
        BY_CODE[normalized]?.let { return it }

        val family = DtcFamily.fromCode(normalized)
        val systemHint = when {
            normalized.startsWith("P01") || normalized.startsWith("P02") -> "Fuel and Air Metering"
            normalized.startsWith("P03") -> "Ignition System or Misfire"
            normalized.startsWith("P04") -> "Auxiliary Emissions Controls"
            normalized.startsWith("P05") -> "Vehicle Speed, Idle Control & Auxiliary Inputs"
            normalized.startsWith("P06") -> "Computer Output Circuit"
            normalized.startsWith("P07") || normalized.startsWith("P08") -> "Transmission System"
            normalized.startsWith("P2") -> "SAE Controlled Powertrain / Emissions"
            normalized.startsWith("P1") || normalized.startsWith("P3") -> "Manufacturer-Specific Powertrain"
            normalized.startsWith("B") -> "Body Control / Comfort / Restraints"
            normalized.startsWith("C") -> "Chassis / ABS / Steering / Suspension"
            normalized.startsWith("U") -> "CAN / Network Communication Bus"
            else -> "General Diagnostic Subsystem"
        }

        val severity = when (family) {
            DtcFamily.NETWORK -> DtcSeverity.HIGH
            DtcFamily.CHASSIS -> DtcSeverity.HIGH
            DtcFamily.POWERTRAIN -> DtcSeverity.MEDIUM
            DtcFamily.BODY -> DtcSeverity.LOW
        }

        return DtcInfo(
            code = normalized,
            family = family,
            description = "$systemHint Fault ($normalized)",
            severity = severity,
            possibleCauses = listOf("Sensor, actuator, or wiring fault within $systemHint", "Check manufacturer OEM service manual for code $normalized"),
            symptoms = listOf("Warning indicator may illuminate depending on fault confirmation"),
            diagnosticProcedure = listOf("Verify battery voltage and inspect harness/connectors in the $systemHint subsystem", "Check Freeze Frame and related live sensor PIDs"),
            recommendedTests = listOf("Continuity and reference voltage test on affected circuit", "Re-scan after visual inspection"),
            repairSuggestions = listOf("Confirm electrical integrity and root cause before component replacement"),
            relatedCodes = emptyList()
        )
    }
}
