package com.obdautopro.ai.data.obd

import com.obdautopro.ai.utils.HexUtils

data class AssembledIsoTpFrame(
    val ecuAddress: String,
    val dataBytes: List<Int>,
    val isComplete: Boolean,
    val isFlowControl: Boolean = false
)

/**
 * Reassembles ELM327 CAN / ISO-TP multi-frame responses into ordered byte payloads.
 * Supports:
 * - ELM327 formatted multiline frames: "014\n0: 49 02 01 31 ...\n1: ..."
 * - Headered indexed multiline frames (ATH1): "7E8 0: 49 02 01 ...\n7E8 1: ..."
 * - Raw CAN ISO-TP frames with headers (ATH1): "7E8 10 14 49 02 01 ...\n7E8 21 ..."
 * - Modulo-16 sequence wrap (>15 consecutive frames) without scrambling order
 * - Filtering/marking of Flow Control (0x3N) frames
 * - Single-frame unheadered responses: "41 0C 1A F8" or "43 01 01 33"
 */
object IsoTpAssembler {

    private val INDEXED_LINE_REGEX = Regex("^(?:([0-9A-Fa-f]{3}|[0-9A-Fa-f]{8})\\s+)?([0-9]+):\\s*(.*)$")
    private val HEX_HEADER_LENGTH_REGEX = Regex("^(?:([0-9A-Fa-f]{3}|[0-9A-Fa-f]{8})\\s+)?([0-9A-Fa-f]{2,4})$")

    fun assemble(lines: List<String>, defaultEcu: String = "7E8"): List<AssembledIsoTpFrame> {
        if (lines.isEmpty()) return emptyList()

        // 1. Check for ELM327 indexed multiline format ("0: ...", "1: ...", or "7E8 0: ...", "7E8 1: ...")
        val indexedMatches = lines.mapNotNull { line ->
            INDEXED_LINE_REGEX.matchEntire(line.trim())?.let { match ->
                val ecu = match.groupValues[1].takeIf { it.isNotBlank() }?.uppercase() ?: defaultEcu
                val idx = match.groupValues[2].toIntOrNull() ?: return@let null
                val hexPart = match.groupValues[3].trim()
                Triple(ecu, idx, hexPart)
            }
        }
        if (indexedMatches.isNotEmpty()) {
            val expectedByEcu = mutableMapOf<String, Int>()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.contains(':')) continue
                val m = HEX_HEADER_LENGTH_REGEX.matchEntire(trimmed) ?: continue
                val ecu = m.groupValues[1].takeIf { it.isNotBlank() }?.uppercase() ?: defaultEcu
                val len = m.groupValues[2].toIntOrNull(16) ?: continue
                if (len in 1..4095) {
                    expectedByEcu[ecu] = len
                }
            }

            val groupedIndexed = indexedMatches.groupBy { it.first }
            val result = mutableListOf<AssembledIsoTpFrame>()
            for ((ecu, entries) in groupedIndexed) {
                val payload = mutableListOf<Int>()
                var expectedSeq = 0
                var seqValid = true
                for ((_, idx, hexPart) in entries.sortedBy { it.second }) {
                    if (idx != expectedSeq) {
                        seqValid = false
                    }
                    expectedSeq++
                    val parsed = HexUtils.parseHexBytes(hexPart)
                    if (parsed == null) {
                        seqValid = false
                    } else {
                        payload.addAll(parsed)
                    }
                }
                val expectedLength = expectedByEcu[ecu]
                val trimmed = if (expectedLength != null && expectedLength > 0 && payload.size >= expectedLength) {
                    payload.take(expectedLength)
                } else {
                    payload
                }
                val complete = seqValid && (expectedLength == null || trimmed.size == expectedLength)
                if (trimmed.isNotEmpty()) {
                    result.add(AssembledIsoTpFrame(ecu, trimmed, complete))
                }
            }
            if (result.isNotEmpty()) return result
        }

        // 2. Check for explicit 11-bit/29-bit CAN header prefix (e.g., "7E8 ...")
        val groupedByEcu = linkedMapOf<String, MutableList<List<Int>>>()
        var foundExplicitHeaders = false

        for (line in lines) {
            val tokens = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val first = tokens.firstOrNull()
            if (first != null && (first.length == 3 || first.length == 8) &&
                first.all { it.uppercaseChar() in '0'..'9' || it.uppercaseChar() in 'A'..'F' } &&
                tokens.size >= 2
            ) {
                foundExplicitHeaders = true
                val ecu = first.uppercase()
                val byteHex = tokens.drop(1).joinToString("")
                val bytes = HexUtils.parseHexBytes(byteHex) ?: continue
                groupedByEcu.getOrPut(ecu) { mutableListOf() }.add(bytes)
            }
        }

        if (foundExplicitHeaders && groupedByEcu.isNotEmpty()) {
            return groupedByEcu.mapNotNull { (ecu, frames) ->
                assembleCanIsoTpFrames(ecu, frames)
            }
        }

        // 3. Check for unheadered raw ISO-TP frames across multiple lines (FF + CF)
        val rawByteLines = lines.mapNotNull { HexUtils.parseHexBytes(it) }.filter { it.isNotEmpty() }
        if (rawByteLines.size > 1) {
            val firstPci = (rawByteLines.first()[0] and 0xF0) shr 4
            if (firstPci == 0x1 && rawByteLines.drop(1).any { ((it[0] and 0xF0) shr 4) == 0x2 }) {
                return listOfNotNull(assembleCanIsoTpFrames(defaultEcu, rawByteLines))
            }
        }

        // 4. Plain single/multi-line unheadered payload (concatenated hex bytes)
        val combined = mutableListOf<Int>()
        for (line in lines) {
            val parsed = HexUtils.parseHexBytes(line)
            if (parsed == null) {
                return listOf(AssembledIsoTpFrame(defaultEcu, emptyList(), isComplete = false))
            }
            combined.addAll(parsed)
        }
        return if (combined.isNotEmpty()) {
            listOf(AssembledIsoTpFrame(defaultEcu, combined, isComplete = true))
        } else {
            emptyList()
        }
    }

    private fun assembleCanIsoTpFrames(ecu: String, frames: List<List<Int>>): AssembledIsoTpFrame? {
        // Filter out ISO-TP Flow Control (0x3N) frames so they never corrupt FF/CF assembly
        val nonFlowControlFrames = frames.filter { it.isNotEmpty() && ((it[0] and 0xF0) shr 4) != 0x3 }
        if (nonFlowControlFrames.isEmpty()) {
            return if (frames.isNotEmpty()) {
                AssembledIsoTpFrame(ecu, frames.first(), isComplete = false, isFlowControl = true)
            } else {
                null
            }
        }

        val firstFrame = nonFlowControlFrames.first()
        if (firstFrame.isEmpty()) return null

        val pciType = (firstFrame[0] and 0xF0) shr 4
        return when (pciType) {
            0x0 -> {
                // Single Frame: low nibble is payload length (1..7 bytes on Classic CAN)
                val len = firstFrame[0] and 0x0F
                if (len == 0 || firstFrame.size - 1 < len) {
                    AssembledIsoTpFrame(ecu, firstFrame.drop(1), isComplete = false)
                } else {
                    val data = firstFrame.drop(1).take(len)
                    AssembledIsoTpFrame(ecu, data, isComplete = data.size == len)
                }
            }
            0x1 -> {
                // First Frame + Consecutive Frames (0x21..0x2F, wrapping 0x20, 0x21... in order)
                if (firstFrame.size < 2) return AssembledIsoTpFrame(ecu, emptyList(), isComplete = false)
                val totalLen = ((firstFrame[0] and 0x0F) shl 8) or firstFrame[1]
                if (totalLen <= 0) return AssembledIsoTpFrame(ecu, emptyList(), isComplete = false)

                val assembled = mutableListOf<Int>()
                assembled.addAll(firstFrame.drop(2))

                val consecutive = nonFlowControlFrames.drop(1)
                    .filter { it.isNotEmpty() && ((it[0] and 0xF0) shr 4) == 0x2 }

                // Walk consecutive frames in bus arrival order handling modulo-16 wrap (0x2F -> 0x20 -> 0x21)
                var expectedSeq = 1
                var sequenceValid = true
                var idx = 0
                val used = BooleanArray(consecutive.size)

                while (assembled.size < totalLen && idx < consecutive.size) {
                    val current = consecutive[idx]
                    val seq = current[0] and 0x0F
                    if (seq == expectedSeq && !used[idx]) {
                        used[idx] = true
                        assembled.addAll(current.drop(1))
                        expectedSeq = (expectedSeq + 1) and 0x0F
                        idx++
                    } else {
                        // Look ahead within the current 16-frame block for a slightly out-of-order frame
                        var foundOffset = -1
                        val searchLimit = minOf(consecutive.size, idx + 16)
                        for (j in idx until searchLimit) {
                            if (!used[j] && (consecutive[j][0] and 0x0F) == expectedSeq) {
                                foundOffset = j
                                break
                            }
                        }
                        if (foundOffset >= 0) {
                            used[foundOffset] = true
                            assembled.addAll(consecutive[foundOffset].drop(1))
                            expectedSeq = (expectedSeq + 1) and 0x0F
                        } else {
                            sequenceValid = false
                            break
                        }
                    }
                }

                val finalData = assembled.take(totalLen)
                val complete = sequenceValid && finalData.size == totalLen
                AssembledIsoTpFrame(ecu, finalData, complete)
            }
            else -> {
                // Already stripped PCI bytes (only if valid OBD/UDS response header present)
                val merged = nonFlowControlFrames.flatten()
                AssembledIsoTpFrame(ecu, merged, isComplete = true)
            }
        }
    }

    fun extractAscii(bytes: List<Int>, skipPrefixCount: Int = 0): String {
        return bytes.drop(skipPrefixCount)
            .filter { it in 0x20..0x7E }
            .map { it.toChar() }
            .joinToString("")
            .trim()
    }
}
