package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.ReadinessMonitor
import com.obdautopro.ai.domain.models.ReadinessStatus
import com.obdautopro.ai.utils.HexUtils

object ReadinessDecoder {

    /**
     * Decodes SAE J1979 Mode 01 PID 01 (41 01 A B C D) into MIL status, DTC count,
     * spark vs compression ignition, and all supported/ready emissions monitors.
     */
    fun decodePid0101(rawPayload: String): CheckEngineStatus? {
        val normalized = HexUtils.normalizeHex(rawPayload)
        val idx = normalized.indexOf("4101")
        if (idx < 0 || normalized.length < idx + 12) return null
        val bytes = HexUtils.parseHexBytes(normalized.substring(idx + 4, idx + 12)) ?: return null
        if (bytes.size < 4) return null

        val a = bytes[0]
        val b = bytes[1]
        val c = bytes[2]
        val d = bytes[3]

        val milOn = (a and 0x80) != 0
        val dtcCount = a and 0x7F
        val isCompressionIgnition = (b and 0x08) != 0

        val monitors = mutableListOf<ReadinessMonitor>()

        // Byte B bits 0..2 supported, bits 4..6 incomplete (0 = complete, 1 = incomplete)
        fun addContinuous(name: String, supportedBit: Int, incompleteBit: Int) {
            val supported = (b and supportedBit) != 0
            val incomplete = (b and incompleteBit) != 0
            val status = when {
                !supported -> ReadinessStatus.UNSUPPORTED
                incomplete -> ReadinessStatus.NOT_READY
                else -> ReadinessStatus.READY
            }
            monitors.add(ReadinessMonitor(name, isContinuous = true, status = status))
        }

        addContinuous("Misfire", 0x01, 0x10)
        addContinuous("Fuel System", 0x02, 0x20)
        addContinuous("Components", 0x04, 0x40)

        val nonContinuousDefs = if (isCompressionIgnition) {
            listOf(
                "NMHC Catalyst" to 0x01,
                "NOx / SCR Aftertreatment" to 0x02,
                "Boost Pressure" to 0x08,
                "Exhaust Gas Sensor" to 0x20,
                "PM Filter (DPF)" to 0x40,
                "EGR / VVT System" to 0x80
            )
        } else {
            listOf(
                "Catalyst" to 0x01,
                "Heated Catalyst" to 0x02,
                "Evaporative System" to 0x04,
                "Secondary Air System" to 0x08,
                "O2 Sensor" to 0x20,
                "O2 Sensor Heater" to 0x40,
                "EGR / VVT System" to 0x80
            )
        }

        nonContinuousDefs.forEach { (name, bitMask) ->
            val supported = (c and bitMask) != 0
            val incomplete = (d and bitMask) != 0
            val status = when {
                !supported -> ReadinessStatus.UNSUPPORTED
                incomplete -> ReadinessStatus.NOT_READY
                else -> ReadinessStatus.READY
            }
            monitors.add(ReadinessMonitor(name, isContinuous = false, status = status))
        }

        val supportedMonitors = monitors.filter { it.status != ReadinessStatus.UNSUPPORTED }
        val incompleteCount = supportedMonitors.count { it.status == ReadinessStatus.NOT_READY }

        val isEmissionsReady = !milOn && dtcCount == 0 && incompleteCount == 0 && supportedMonitors.isNotEmpty()
        val verdict = when {
            milOn -> "NOT READY — Check Engine MIL is ON ($dtcCount stored ECU fault(s))."
            dtcCount > 0 -> "NOT READY — ECU reports $dtcCount confirmed fault(s)."
            incompleteCount > 0 -> "NOT READY — $incompleteCount supported emissions monitor(s) incomplete."
            supportedMonitors.isEmpty() -> "UNAVAILABLE — No readiness monitors reported."
            else -> "READY — MIL is OFF and all $incompleteCount incomplete monitors cleared."
        }

        return CheckEngineStatus(
            milOn = milOn,
            ecuDtcCount = dtcCount,
            isCompressionIgnition = isCompressionIgnition,
            monitors = monitors,
            isEmissionsReady = isEmissionsReady,
            emissionsReadyVerdict = verdict,
            lastScanMs = System.currentTimeMillis()
        )
    }
}
