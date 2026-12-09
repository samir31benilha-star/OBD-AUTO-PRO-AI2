package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.MonitorTestStatus
import com.obdautopro.ai.utils.HexUtils

object Mode06Decoder {

    private val MID_NAMES = mapOf(
        "01" to "O2 Sensor Monitor Bank 1 Sensor 1",
        "02" to "O2 Sensor Monitor Bank 1 Sensor 2",
        "21" to "Catalyst Monitor Bank 1",
        "22" to "Catalyst Monitor Bank 2",
        "31" to "EGR / VVT Monitor Bank 1",
        "3A" to "EVAP Monitor (0.090\" Leak)",
        "3B" to "EVAP Monitor (0.040\" Leak)",
        "3C" to "EVAP Monitor (0.020\" Leak)",
        "A1" to "Misfire Monitor General Data",
        "A2" to "Misfire Cylinder 1 Data",
        "A3" to "Misfire Cylinder 2 Data",
        "A4" to "Misfire Cylinder 3 Data",
        "A5" to "Misfire Cylinder 4 Data"
    )

    suspend fun readSupportedTests(engine: Elm327Engine): List<Mode06TestResult> {
        val supportRes = engine.executeCommand("0600", timeoutMs = 3000L).getOrNull()
        if (supportRes !is ElmResponseParseResult.Success) {
            return emptyList()
        }

        val supportedMids = decodeMode06SupportMask(supportRes.cleanedPayload)
        if (supportedMids.isEmpty()) return emptyList()

        val results = mutableListOf<Mode06TestResult>()
        // Query up to 10 supported MIDs to respect CAN bus timing
        for (mid in supportedMids.take(10)) {
            val res = engine.executeCommand("06$mid", timeoutMs = 2500L).getOrNull()
            if (res is ElmResponseParseResult.Success) {
                results.addAll(parseCanMode06Response(res.lines))
            }
        }
        return results
    }

    fun parseCanMode06Response(lines: List<String>): List<Mode06TestResult> {
        val frames = IsoTpAssembler.assemble(lines)
        val out = mutableListOf<Mode06TestResult>()

        for (frame in frames) {
            val bytes = frame.dataBytes
            val svcIdx = bytes.indexOf(0x46)
            if (svcIdx < 0) continue

            // CAN ISO 15765-4 Mode 06 records are 9 bytes per test: MID, TID, UASID, ValHi, ValLo, MinHi, MinLo, MaxHi, MaxLo
            val records = bytes.drop(svcIdx + 1)
            var i = 0
            while (i + 8 < records.size) {
                val mid = String.format("%02X", records[i])
                val tid = String.format("%02X", records[i + 1])
                val uasid = records[i + 2]
                val measuredRaw = (records[i + 3] shl 8) or records[i + 4]
                val minRaw = (records[i + 5] shl 8) or records[i + 6]
                val maxRaw = (records[i + 7] shl 8) or records[i + 8]

                val (scale, unit) = unitScaleForUasid(uasid)
                val measured = measuredRaw * scale
                val minVal = minRaw * scale
                val maxVal = maxRaw * scale

                val status = when {
                    measured < minVal || measured > maxVal -> MonitorTestStatus.FAIL
                    else -> MonitorTestStatus.PASS
                }

                val midLabel = MID_NAMES[mid] ?: "Monitor ID $mid"
                out.add(
                    Mode06TestResult(
                        testId = "MID $mid / TID $tid",
                        componentId = mid,
                        testName = midLabel,
                        measuredValue = measured,
                        minLimit = minVal,
                        maxLimit = maxVal,
                        unit = unit,
                        status = status,
                        rawHex = records.subList(i, i + 9).joinToString("") { String.format("%02X", it) }
                    )
                )
                i += 9
            }
        }
        return out
    }

    private fun decodeMode06SupportMask(rawPayload: String): List<String> {
        val normalized = HexUtils.normalizeHex(rawPayload)
        val idx = normalized.indexOf("4600")
        if (idx < 0 || normalized.length < idx + 12) return emptyList()
        val bytes = HexUtils.parseHexBytes(normalized.substring(idx + 4, idx + 12)) ?: return emptyList()
        val out = mutableListOf<String>()
        for (byteIndex in 0 until 4) {
            val b = bytes[byteIndex]
            for (bit in 0 until 8) {
                if ((b and (1 shl (7 - bit))) != 0) {
                    val midNum = (byteIndex * 8) + bit + 1
                    val code = String.format("%02X", midNum)
                    if (code != "20" && code != "40" && code != "60") {
                        out.add(code)
                    }
                }
            }
        }
        return out
    }

    private fun unitScaleForUasid(uasid: Int): Pair<Double, String> {
        return when (uasid) {
            0x01 -> 1.0 to "counts"
            0x0A -> 0.001 to "V"
            0x0B -> 0.001 to "V"
            0x10 -> 1.0 to "ms"
            0x16 -> 0.1 to "°C"
            0x20 -> 0.01 to "%"
            0x81 -> 1.0 to "counts"
            else -> 1.0 to "raw"
        }
    }
}
