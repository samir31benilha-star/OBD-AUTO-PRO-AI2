package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.FreezeFrameEntry
import com.obdautopro.ai.utils.HexUtils
import java.util.Locale

object FreezeFrameDecoder {

    private val FREEZE_FRAME_PIDS = listOf(
        "0204" to ObdPidRegistry.ENGINE_LOAD,
        "0205" to ObdPidRegistry.COOLANT_TEMP,
        "0206" to ObdPidRegistry.STFT_B1,
        "0207" to ObdPidRegistry.LTFT_B1,
        "020B" to ObdPidRegistry.MAP,
        "020C" to ObdPidRegistry.RPM,
        "020D" to ObdPidRegistry.SPEED,
        "020E" to ObdPidRegistry.TIMING_ADVANCE,
        "020F" to ObdPidRegistry.INTAKE_AIR_TEMP,
        "0211" to ObdPidRegistry.THROTTLE_POSITION
    )

    suspend fun readFreezeFrame(engine: Elm327Engine): FreezeFrameData {
        // 1. Read Freeze Frame DTC (Mode 02 PID 02 Frame 00)
        val dtcRes = engine.executeCommand("020200", timeoutMs = 2500L).getOrNull()
        val triggerDtc = if (dtcRes is ElmResponseParseResult.Success) {
            parseFreezeFrameDtc(dtcRes.cleanedPayload)
        } else {
            null
        }

        if (triggerDtc == null) {
            return FreezeFrameData(
                triggerDtc = null,
                available = false,
                capturedAtMs = System.currentTimeMillis(),
                entries = emptyList(),
                note = "No freeze frame stored in ECU (PID 0202 returned 0000 or NO DATA)."
            )
        }

        // 2. Read freeze-frame sensor snapshot for common Mode 02 PIDs
        val entries = mutableListOf<FreezeFrameEntry>()
        for ((mode02Cmd, pid) in FREEZE_FRAME_PIDS) {
            val res = engine.executeCommand("${mode02Cmd}00", timeoutMs = 2000L).getOrNull()
            if (res is ElmResponseParseResult.Success) {
                decodeMode02Pid(mode02Cmd, pid.code, pid.name, pid.unit, pid.decimalPlaces, pid.expectedDataBytes, res.cleanedPayload)
                    ?.let { entries.add(it) }
            }
        }

        return FreezeFrameData(
            triggerDtc = triggerDtc,
            available = true,
            capturedAtMs = System.currentTimeMillis(),
            entries = entries,
            note = "Freeze frame snapshot captured for trigger fault $triggerDtc."
        )
    }

    fun parseFreezeFrameDtc(rawPayload: String): String? {
        val normalized = HexUtils.normalizeHex(rawPayload)
        val idx = normalized.indexOf("4202")
        if (idx < 0) return null
        val rest = normalized.substring(idx + 4)
        // Skip optional frame byte "00" if 6 hex chars follow
        val dtcHex = when {
            rest.length >= 6 -> rest.substring(2, 6)
            rest.length >= 4 -> rest.substring(0, 4)
            else -> return null
        }
        val bytes = HexUtils.parseHexBytes(dtcHex) ?: return null
        return DtcDecoder.decodeDtcBytes(bytes[0], bytes[1])
    }

    fun decodeMode02Pid(
        mode02Cmd: String,
        mode01EquivalentCode: String,
        name: String,
        unit: String,
        decimalPlaces: Int,
        expectedBytes: Int,
        rawPayload: String
    ): FreezeFrameEntry? {
        val normalized = HexUtils.normalizeHex(rawPayload)
        val expectedHeader = "42" + mode02Cmd.substring(2, 4).uppercase()
        val idx = normalized.indexOf(expectedHeader)
        if (idx < 0) return null
        val after = normalized.substring(idx + expectedHeader.length)
        // Frame byte "00" precedes data in Mode 02 responses
        val dataHex = if (after.length >= (expectedBytes * 2) + 2 && after.startsWith("00")) {
            after.substring(2)
        } else {
            after
        }
        val bytes = HexUtils.parseHexBytes(dataHex) ?: return null
        if (bytes.size < expectedBytes) return null
        val value = ObdPidDecoder.computeFormula(mode01EquivalentCode, bytes) ?: return null
        val formatted = if (decimalPlaces == 0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.${decimalPlaces}f", value)
        }
        return FreezeFrameEntry(
            pidCode = mode02Cmd,
            name = name,
            valueText = formatted,
            unit = unit,
            rawHex = normalized
        )
    }
}
