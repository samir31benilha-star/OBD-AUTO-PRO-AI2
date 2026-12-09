package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.EcuIoCategory
import com.obdautopro.ai.domain.models.EcuIoDataType
import com.obdautopro.ai.domain.models.EcuIoParameter
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.utils.HexUtils
import java.util.Locale

/**
 * Discovers and formats read-only ECU digital inputs, analog voltages, switch states,
 * thermal/pressure inputs, commanded vs actual actuator feedback, and supported UDS 0x22 DIDs.
 * Actuator activation and output writing are strictly disabled for safety.
 */
class EcuInputOutputMonitor {

    suspend fun monitorReadOnlyInputs(
        engine: Elm327Engine?,
        readings: Map<String, SensorReading>,
        checkEngineStatus: CheckEngineStatus,
        protocol: DiagnosticProtocol,
        manufacturerProfile: ManufacturerProfile,
        isDemoMode: Boolean
    ): List<EcuIoParameter> {
        val parameters = mutableListOf<EcuIoParameter>()

        // 1. ECU Status Flags derived safely from Mode 0101 & Mode 0103/011C
        parameters.add(
            EcuIoParameter(
                id = "io_mil_lamp",
                ecuModule = "Engine ECU (7E8)",
                name = "MIL Check Engine Output State",
                identifier = "PID 0101 [Bit 7]",
                category = EcuIoCategory.ECU_STATUS_FLAG,
                dataType = EcuIoDataType.BOOLEAN,
                currentValue = if (checkEngineStatus.lastScanMs == 0L && !isDemoMode) "Not Tested"
                else if (checkEngineStatus.milOn) "COMMANDED ON" else "OFF",
                unit = "",
                availability = if (checkEngineStatus.lastScanMs == 0L && !isDemoMode) SensorAvailability.NOT_YET_TESTED
                else SensorAvailability.SUPPORTED,
                isStandardObd = true,
                isReadOnly = true,
                note = "Read-only ECU MIL lamp status bit"
            )
        )

        if (engine != null && !isDemoMode) {
            val fuelLoopRes = engine.executeCommand("0103", timeoutMs = 2000L).getOrNull()
            val fuelLoopVal = if (fuelLoopRes is ElmResponseParseResult.Success) {
                decodeFuelSystemStatus(fuelLoopRes.cleanedPayload)
            } else null

            parameters.add(
                EcuIoParameter(
                    id = "io_fuel_loop",
                    ecuModule = "Engine ECU (7E8)",
                    name = "Fuel System Closed-Loop State",
                    identifier = "PID 0103",
                    category = EcuIoCategory.ECU_STATUS_FLAG,
                    dataType = EcuIoDataType.ENUM_FLAG,
                    currentValue = fuelLoopVal ?: "Not Responding",
                    unit = "",
                    availability = if (fuelLoopVal != null) SensorAvailability.SUPPORTED else SensorAvailability.NO_RESPONSE,
                    isStandardObd = true,
                    isReadOnly = true,
                    note = "Open-loop cold/load vs closed-loop O2 feedback"
                )
            )
        } else if (isDemoMode) {
            parameters.add(
                EcuIoParameter(
                    id = "io_fuel_loop",
                    ecuModule = "Engine ECU (7E8) [DEMO]",
                    name = "Fuel System Closed-Loop State",
                    identifier = "PID 0103",
                    category = EcuIoCategory.ECU_STATUS_FLAG,
                    dataType = EcuIoDataType.ENUM_FLAG,
                    currentValue = "Closed Loop (Using O2 Feedback)",
                    unit = "",
                    availability = SensorAvailability.SUPPORTED,
                    isStandardObd = true,
                    isReadOnly = true,
                    note = "Simulated ECU loop state"
                )
            )
        }

        // 2. Analog / Sensor Voltages
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.CONTROL_MODULE_VOLTAGE.code],
            id = "io_ecu_voltage",
            name = "ECU Supply / Ignition Voltage",
            category = EcuIoCategory.ANALOG_INPUT,
            dataType = EcuIoDataType.VOLTAGE,
            note = "Battery & alternator charging feed measured at ECM"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.O2_B1S1.code],
            id = "io_o2_b1s1",
            name = "Upstream O2 Sensor B1S1 Signal",
            category = EcuIoCategory.ANALOG_INPUT,
            dataType = EcuIoDataType.VOLTAGE,
            note = "Analog narrowband switching voltage"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.O2_B1S2.code],
            id = "io_o2_b1s2",
            name = "Downstream O2 Sensor B1S2 Signal",
            category = EcuIoCategory.ANALOG_INPUT,
            dataType = EcuIoDataType.VOLTAGE,
            note = "Post-catalyst oxygen monitor voltage"
        )

        // 3. Temperature & Pressure Inputs
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.COOLANT_TEMP.code],
            id = "io_ect",
            name = "Engine Coolant Temp Input (ECT)",
            category = EcuIoCategory.THERMAL_PRESSURE,
            dataType = EcuIoDataType.TEMPERATURE,
            note = "NTC thermistor feedback"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.INTAKE_AIR_TEMP.code],
            id = "io_iat",
            name = "Intake Air Temp Input (IAT)",
            category = EcuIoCategory.THERMAL_PRESSURE,
            dataType = EcuIoDataType.TEMPERATURE,
            note = "Intake duct thermistor feedback"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.MAP.code],
            id = "io_map",
            name = "Manifold Absolute Pressure (MAP)",
            category = EcuIoCategory.THERMAL_PRESSURE,
            dataType = EcuIoDataType.PRESSURE,
            note = "5V piezo-resistive intake pressure input"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.FUEL_RAIL_PRESSURE.code],
            id = "io_frp",
            name = "Fuel Rail Pressure Sensor",
            category = EcuIoCategory.THERMAL_PRESSURE,
            dataType = EcuIoDataType.PRESSURE,
            note = "High/medium pressure rail transducer"
        )

        // 4. Digital / Pedal Switch & Commanded vs Actual Actuator Feedback
        val pedalD = readings[ObdPidRegistry.PEDAL_POS_D.code]
        val throttle = readings[ObdPidRegistry.THROTTLE_POSITION.code]
        addSensorIo(
            target = parameters,
            reading = pedalD,
            id = "io_pedal_d",
            name = "Accelerator Pedal Input (APP D)",
            category = EcuIoCategory.DIGITAL_INPUT,
            dataType = EcuIoDataType.PERCENT,
            note = "Driver pedal demand input"
        )
        addSensorIo(
            target = parameters,
            reading = throttle,
            id = "io_etc_actual",
            name = "Electronic Throttle Actuator Feedback",
            category = EcuIoCategory.ACTUATOR_FEEDBACK,
            dataType = EcuIoDataType.PERCENT,
            note = "Actual throttle plate position vs APP D demand"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.COMMANDED_EGR.code],
            id = "io_egr_cmd",
            name = "Commanded EGR Valve Duty",
            category = EcuIoCategory.ACTUATOR_FEEDBACK,
            dataType = EcuIoDataType.PERCENT,
            note = "ECU commanded EGR actuator position (Read-Only)"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.EGR_ERROR.code],
            id = "io_egr_err",
            name = "EGR Actual vs Commanded Error",
            category = EcuIoCategory.ACTUATOR_FEEDBACK,
            dataType = EcuIoDataType.PERCENT,
            note = "Closed-loop deviation between commanded & actual EGR"
        )
        addSensorIo(
            target = parameters,
            reading = readings[ObdPidRegistry.COMMANDED_EVAP.code],
            id = "io_evap_cmd",
            name = "Commanded EVAP Purge Solenoid",
            category = EcuIoCategory.ACTUATOR_FEEDBACK,
            dataType = EcuIoDataType.PERCENT,
            note = "ECU commanded purge duty cycle (Read-Only)"
        )

        // 5. Read-Only Manufacturer UDS 0x22 DIDs (only when CAN/UDS protocol active)
        val supportsCanUds = protocol == DiagnosticProtocol.ISO_15765_4_CAN ||
            protocol == DiagnosticProtocol.UDS_ISO_14229 ||
            protocol == DiagnosticProtocol.ISO_TP

        val targetDids = UdsDidCatalog.didsForProfile(manufacturerProfile)
        if (isDemoMode) {
            targetDids.forEach { did ->
                val demoVal = when (did.didHex) {
                    "F190" -> "1HGCM82633A004352"
                    "F18C" -> "ECU-37820-RAA-A85"
                    "114F" -> "24.5"
                    "1674" -> "81.4"
                    "2201" -> "14.18"
                    "4012" -> "ACTIVE (ON)"
                    else -> "N/A"
                }
                parameters.add(
                    EcuIoParameter(
                        id = "uds_${did.didHex}",
                        ecuModule = "${did.ecuModule.displayName} [DEMO]",
                        name = did.name,
                        identifier = "UDS 22 ${did.didHex}",
                        category = did.category,
                        dataType = did.dataType,
                        currentValue = demoVal,
                        unit = did.unit,
                        availability = SensorAvailability.SUPPORTED,
                        isStandardObd = false,
                        isReadOnly = true,
                        note = "Simulated UDS 0x22 read-only identifier"
                    )
                )
            }
        } else if (engine != null && supportsCanUds) {
            try {
                for (did in targetDids) {
                    val configured = engine.setTargetEcuAddress(did.ecuModule.defaultTxId, did.ecuModule.defaultRxId)
                    if (!configured) continue
                    val res = engine.executeCommand("22${did.didHex}", timeoutMs = 1800L).getOrNull()
                    if (res is ElmResponseParseResult.Success) {
                        val decoded = parseUds22Response(did, res.cleanedPayload)
                        parameters.add(
                            EcuIoParameter(
                                id = "uds_${did.didHex}",
                                ecuModule = did.ecuModule.displayName,
                                name = did.name,
                                identifier = "UDS 22 ${did.didHex}",
                                category = did.category,
                                dataType = did.dataType,
                                currentValue = decoded ?: "Unsupported",
                                unit = did.unit,
                                availability = if (decoded != null) SensorAvailability.SUPPORTED else SensorAvailability.UNSUPPORTED_BY_ECU,
                                isStandardObd = false,
                                isReadOnly = true,
                                note = if (decoded != null) "Live UDS 0x22 response" else "ECU rejected or did not expose DID"
                            )
                        )
                    } else {
                        parameters.add(
                            EcuIoParameter(
                                id = "uds_${did.didHex}",
                                ecuModule = did.ecuModule.displayName,
                                name = did.name,
                                identifier = "UDS 22 ${did.didHex}",
                                category = did.category,
                                dataType = did.dataType,
                                currentValue = "Unsupported",
                                unit = did.unit,
                                availability = SensorAvailability.UNSUPPORTED_BY_ECU,
                                isStandardObd = false,
                                isReadOnly = true,
                                note = "No response / negative response from ${did.ecuModule.defaultTxId}"
                            )
                        )
                    }
                }
            } finally {
                engine.resetDefaultAddressing()
            }
        } else {
            targetDids.forEach { did ->
                parameters.add(
                    EcuIoParameter(
                        id = "uds_${did.didHex}",
                        ecuModule = did.ecuModule.displayName,
                        name = did.name,
                        identifier = "UDS 22 ${did.didHex}",
                        category = did.category,
                        dataType = did.dataType,
                        currentValue = "Not Tested",
                        unit = did.unit,
                        availability = SensorAvailability.NOT_YET_TESTED,
                        isStandardObd = false,
                        isReadOnly = true,
                        note = if (engine == null) "Connect adapter to query UDS DIDs" else "Requires CAN/UDS protocol"
                    )
                )
            }
        }

        return parameters
    }

    private fun addSensorIo(
        target: MutableList<EcuIoParameter>,
        reading: SensorReading?,
        id: String,
        name: String,
        category: EcuIoCategory,
        dataType: EcuIoDataType,
        note: String
    ) {
        if (reading == null) return
        val displayVal = when (reading.availability) {
            SensorAvailability.SUPPORTED -> reading.value?.let {
                if (reading.pid.decimalPlaces == 0) it.toInt().toString()
                else String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", it)
            } ?: "---"
            SensorAvailability.UNSUPPORTED_BY_ECU -> "Unsupported"
            SensorAvailability.NO_RESPONSE -> "No Response"
            SensorAvailability.TIMEOUT -> "Timeout"
            SensorAvailability.INVALID_RESPONSE -> "Invalid Response"
            SensorAvailability.NOT_YET_TESTED -> "Not Tested"
            SensorAvailability.OEM_DATA_REQUIRED -> "OEM Profile Required"
            SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION -> "Pending Verify"
            SensorAvailability.DEFINITION_REQUIRED -> "DEFINITION REQUIRED"
            SensorAvailability.ADAPTER_ERROR -> "Adapter Error"
        }
        target.add(
            EcuIoParameter(
                id = id,
                ecuModule = reading.ecuSource,
                name = name,
                identifier = "PID ${reading.pid.code}",
                category = category,
                dataType = dataType,
                currentValue = displayVal,
                unit = reading.pid.unit,
                availability = reading.availability,
                isStandardObd = !reading.pid.isManufacturerSpecific,
                isReadOnly = true,
                note = note
            )
        )
    }

    private fun parseUds22Response(did: UdsDidDefinition, rawPayload: String): String? {
        val normalized = HexUtils.normalizeHex(rawPayload)
        if (normalized.contains("7F22")) return null
        val positivePrefix = "62${did.didHex.uppercase()}"
        val idx = normalized.indexOf(positivePrefix)
        if (idx < 0) return null
        val dataHex = normalized.substring(idx + positivePrefix.length)
        val bytes = HexUtils.parseHexBytes(dataHex) ?: return null
        if (bytes.isEmpty()) return null
        return did.decodeValue(bytes)
    }

    private fun decodeFuelSystemStatus(rawPayload: String): String? {
        val normalized = HexUtils.normalizeHex(rawPayload)
        val idx = normalized.indexOf("4103")
        if (idx < 0 || normalized.length < idx + 6) return null
        val b = normalized.substring(idx + 4, idx + 6).toIntOrNull(16) ?: return null
        return when (b) {
            0x01 -> "Open Loop (Cold / Warmup)"
            0x02 -> "Closed Loop (Using O2 Sensor)"
            0x04 -> "Open Loop (Engine Load / Decel)"
            0x08 -> "Open Loop (System Fault)"
            0x10 -> "Closed Loop (O2 Fault Detected)"
            else -> "State 0x%02X".format(b)
        }
    }
}
