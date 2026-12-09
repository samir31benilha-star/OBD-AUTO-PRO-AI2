package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DataSourceType
import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.OemSensorDefinition
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.utils.HexUtils

data class SupportedMaskDecodeResult(
    val supportedCodes: Set<String>,
    val ecuSourcesByPid: Map<String, String>,
    val hasIncompleteFrames: Boolean = false,
    val hasValidMaskFrame: Boolean = false,
    val supportedPidsByEcu: Map<String, Set<String>> = emptyMap()
)

object ObdPidDecoder {

    /**
     * Decodes a cleaned ELM327 payload into a typed SensorReading using official SAE J1979 formulas,
     * keeping multi-ECU values separate in [SensorReading.ecuResponses] and never decoding incomplete frames.
     */
    fun decode(pid: ObdPid, parseResult: ElmResponseParseResult): SensorReading {
        return when (parseResult) {
            is ElmResponseParseResult.Empty -> SensorReading(
                pid = pid,
                availability = SensorAvailability.NO_RESPONSE,
                discoveryMethod = "No response from ECU"
            )
            is ElmResponseParseResult.Timeout -> SensorReading(
                pid = pid,
                availability = SensorAvailability.TIMEOUT,
                discoveryMethod = "ECU Timeout (${parseResult.timeoutMs}ms)",
                rawHex = parseResult.partialResponse.ifBlank { null }
            )
            is ElmResponseParseResult.ElmError -> {
                val availability = classifyElmError(parseResult.errorCode)
                SensorReading(
                    pid = pid,
                    availability = availability,
                    discoveryMethod = "ELM: ${parseResult.errorCode}",
                    rawHex = parseResult.rawResponse
                )
            }
            is ElmResponseParseResult.Success -> decodeHexLines(pid, parseResult.lines)
        }
    }

    data class RawPidDiagnosticInfo(
        val ecuHeader: String,
        val rawResponseText: String,
        val byteA: Int?,
        val reading: SensorReading
    )

    fun decodeWithRawDiagnostics(pid: ObdPid, parseResult: ElmResponseParseResult): RawPidDiagnosticInfo {
        val reading = decode(pid, parseResult)
        return when (parseResult) {
            is ElmResponseParseResult.Success -> {
                val pidByteInt = pid.code.takeLast(2).toIntOrNull(16)
                val frames = IsoTpAssembler.assemble(parseResult.lines)
                val headers = frames.map { it.ecuAddress.uppercase() }.filter { it.isNotBlank() }.distinct()
                val headerLabel = if (headers.isEmpty()) "None" else headers.joinToString(", ") {
                    if (it == "DEFAULT") "Unheadered (ATH0)" else it
                }
                var byteA: Int? = null
                if (pidByteInt != null) {
                    for (frame in frames) {
                        if (frame.isFlowControl || !frame.isComplete) continue
                        val posIdx = findSubsequence(frame.dataBytes, listOf(0x41, pidByteInt))
                        if (posIdx >= 0 && posIdx + 2 < frame.dataBytes.size) {
                            byteA = frame.dataBytes[posIdx + 2]
                            break
                        }
                    }
                }
                RawPidDiagnosticInfo(
                    ecuHeader = headerLabel,
                    rawResponseText = parseResult.rawResponse.ifBlank { parseResult.cleanedPayload },
                    byteA = byteA,
                    reading = reading
                )
            }
            is ElmResponseParseResult.ElmError -> RawPidDiagnosticInfo(
                ecuHeader = "None",
                rawResponseText = parseResult.rawResponse.ifBlank { parseResult.errorCode },
                byteA = null,
                reading = reading
            )
            is ElmResponseParseResult.Timeout -> RawPidDiagnosticInfo(
                ecuHeader = "None",
                rawResponseText = parseResult.partialResponse.ifBlank { "TIMEOUT (${parseResult.timeoutMs}ms)" },
                byteA = null,
                reading = reading
            )
            ElmResponseParseResult.Empty -> RawPidDiagnosticInfo(
                ecuHeader = "None",
                rawResponseText = "(Empty response)",
                byteA = null,
                reading = reading
            )
        }
    }

    /**
     * Decodes a multi-ECU response into a distinct SensorReading per responding ECU address
     * so 7E8 (Engine) and 7E9 (Transmission) values never overwrite each other.
     */
    fun decodePerEcu(pid: ObdPid, parseResult: ElmResponseParseResult): List<SensorReading> {
        if (parseResult !is ElmResponseParseResult.Success) {
            return listOf(decode(pid, parseResult))
        }
        val ecuGrouped = Elm327Parser.groupLinesByEcu(parseResult.lines)
        return ecuGrouped.map { (_, ecuLines) ->
            decodeHexLines(pid, ecuLines)
        }
    }

    fun classifyElmError(errorCode: String): SensorAvailability {
        val upper = errorCode.uppercase()
        return when {
            upper.contains("NO DATA") -> SensorAvailability.NO_RESPONSE
            upper.contains("TIMEOUT") || upper.contains("TIMED OUT") -> SensorAvailability.TIMEOUT
            upper.contains("BUS INIT") ||
                upper.contains("CAN ERROR") ||
                upper.contains("UNABLE TO CONNECT") ||
                upper.contains("BUFFER FULL") ||
                upper.contains("FB ERROR") ||
                upper.contains("DATA ERROR") ||
                upper.contains("STOPPED") ||
                upper.contains("ADAPTER_ERROR") ||
                upper == "?" ||
                upper == "ERROR" -> SensorAvailability.ADAPTER_ERROR
            else -> SensorAvailability.INVALID_RESPONSE
        }
    }

    fun decodeHexLines(pid: ObdPid, lines: List<String>): SensorReading {
        if (pid.code.length != 4) {
            return SensorReading(
                pid = pid,
                availability = SensorAvailability.UNSUPPORTED_BY_ECU,
                discoveryMethod = "Invalid PID format",
                rawHex = lines.joinToString(" | ")
            )
        }

        val pidByteInt = pid.code.substring(2, 4).toIntOrNull(16)
            ?: return SensorReading(
                pid = pid,
                availability = SensorAvailability.INVALID_RESPONSE,
                rawHex = lines.joinToString(" | ")
            )

        val frames = IsoTpAssembler.assemble(lines)
        if (frames.isEmpty()) {
            return SensorReading(
                pid = pid,
                availability = SensorAvailability.INVALID_RESPONSE,
                discoveryMethod = "Empty or non-hex frame",
                rawHex = lines.joinToString(" | ")
            )
        }

        var sawUnsupported7F = false
        var detectedNrc: Int? = null
        var sawInvalidLength = false
        var fallbackHex = lines.joinToString(" | ")
        val ecuValues = linkedMapOf<String, Double>()
        val ecuLabels = mutableListOf<String>()
        val rawHexSegments = mutableListOf<String>()

        for (frame in frames) {
            if (frame.isFlowControl) continue
            val bytes = frame.dataBytes
            if (!frame.isComplete || bytes.isEmpty()) {
                sawInvalidLength = true
                if (bytes.isNotEmpty()) {
                    fallbackHex = bytes.joinToString("") { "%02X".format(it) }
                }
                continue
            }

            // Byte-aligned Mode 41 <pid> check
            val posIdx = findSubsequence(bytes, listOf(0x41, pidByteInt))
            if (posIdx >= 0) {
                val dataBytes = bytes.drop(posIdx + 2)
                if (dataBytes.size < pid.expectedDataBytes) {
                    sawInvalidLength = true
                    fallbackHex = bytes.joinToString("") { "%02X".format(it) }
                    continue
                }
                val value = computeFormula(pid.code, dataBytes)
                if (value != null && !value.isNaN() && !value.isInfinite()) {
                    val ecuKey = frame.ecuAddress.uppercase()
                    ecuValues[ecuKey] = value
                    ecuLabels.add(formatEcuSourceLabel(ecuKey))
                    rawHexSegments.add(bytes.joinToString("") { "%02X".format(it) })
                    continue
                } else {
                    sawInvalidLength = true
                    continue
                }
            }

            // Byte-aligned UDS/OBD negative response 7F 01 <NRC>
            val negIdx = findSubsequence(bytes, listOf(0x7F, 0x01))
            if (negIdx >= 0) {
                sawUnsupported7F = true
                if (detectedNrc == null) {
                    detectedNrc = bytes.getOrNull(negIdx + 2)
                }
                fallbackHex = bytes.joinToString("") { "%02X".format(it) }
            }
        }

        if (ecuValues.isNotEmpty()) {
            val primaryValue = ecuValues.values.first()
            return SensorReading(
                pid = pid,
                value = primaryValue,
                ecuSource = ecuLabels.distinct().joinToString(" + "),
                discoveryMethod = if (ecuValues.size > 1) {
                    "Mode 01 Multi-ECU (${ecuValues.keys.joinToString(", ")})"
                } else {
                    "Mode 01 Bitmap + Live Poll"
                },
                availability = SensorAvailability.SUPPORTED,
                dataSource = DataSourceType.STANDARD_OBD,
                rawHex = rawHexSegments.joinToString(" | "),
                ecuResponses = ecuValues
            )
        }

        // Byte-aligned fallback scan on raw lines only (never nibble-shifted String.contains!)
        for (line in lines) {
            val parsed = HexUtils.parseHexBytes(line)
            if (parsed != null) {
                val negIdx = findSubsequence(parsed, listOf(0x7F, 0x01))
                if (negIdx >= 0) {
                    sawUnsupported7F = true
                    if (detectedNrc == null) {
                        detectedNrc = parsed.getOrNull(negIdx + 2)
                    }
                    fallbackHex = line
                }
            }
        }

        return when {
            sawInvalidLength -> SensorReading(
                pid = pid,
                availability = SensorAvailability.INVALID_RESPONSE,
                discoveryMethod = "Incomplete or malformed ECU frame",
                rawHex = fallbackHex
            )
            sawUnsupported7F -> SensorReading(
                pid = pid,
                availability = SensorAvailability.UNSUPPORTED_BY_ECU,
                discoveryMethod = if (detectedNrc != null) {
                    "ECU negative response (7F 01 %02X)".format(detectedNrc)
                } else {
                    "ECU rejected PID (7F 01)"
                },
                rawHex = fallbackHex
            )
            else -> SensorReading(
                pid = pid,
                availability = SensorAvailability.INVALID_RESPONSE,
                discoveryMethod = "Unexpected header in response",
                rawHex = fallbackHex
            )
        }
    }

    /**
     * Decodes a Layer B Manufacturer UDS 0x22 DID response (positive 62 <DID> <data> or 7F 22 <NRC>).
     */
    fun decodeOemUdsSensor(
        definition: OemSensorDefinition,
        parseResult: ElmResponseParseResult
    ): SensorReading {
        val pid = definition.toObdPid()
        if (!definition.isDefinitionVerified) {
            return SensorReading(
                pid = pid,
                ecuSource = "${definition.ecuModule.displayName} (${definition.ecuAddress})",
                discoveryMethod = "DEFINITION REQUIRED",
                availability = SensorAvailability.DEFINITION_REQUIRED,
                dataSource = DataSourceType.MANUFACTURER_UDS
            )
        }

        return when (parseResult) {
            is ElmResponseParseResult.Empty -> SensorReading(
                pid = pid,
                ecuSource = "${definition.ecuModule.displayName} (${definition.ecuAddress})",
                discoveryMethod = "OEM ${definition.requestService} ${definition.pidOrDid} (No Response)",
                availability = SensorAvailability.NO_RESPONSE,
                dataSource = DataSourceType.MANUFACTURER_UDS
            )
            is ElmResponseParseResult.Timeout -> SensorReading(
                pid = pid,
                ecuSource = "${definition.ecuModule.displayName} (${definition.ecuAddress})",
                discoveryMethod = "OEM Timeout (${parseResult.timeoutMs}ms)",
                availability = SensorAvailability.TIMEOUT,
                dataSource = DataSourceType.MANUFACTURER_UDS,
                rawHex = parseResult.partialResponse.ifBlank { null }
            )
            is ElmResponseParseResult.ElmError -> SensorReading(
                pid = pid,
                ecuSource = "${definition.ecuModule.displayName} (${definition.ecuAddress})",
                discoveryMethod = "OEM ${definition.requestService} (${parseResult.errorCode})",
                availability = classifyElmError(parseResult.errorCode),
                dataSource = DataSourceType.MANUFACTURER_UDS,
                rawHex = parseResult.rawResponse
            )
            is ElmResponseParseResult.Success -> {
                val didBytes = HexUtils.parseHexBytes(definition.pidOrDid)
                if (didBytes == null || didBytes.size != 2) {
                    return SensorReading(
                        pid = pid,
                        availability = SensorAvailability.INVALID_RESPONSE,
                        dataSource = DataSourceType.MANUFACTURER_UDS,
                        rawHex = parseResult.cleanedPayload
                    )
                }

                val frames = IsoTpAssembler.assemble(parseResult.lines, defaultEcu = definition.rxAddress)
                val targetHeader = listOf(0x62, didBytes[0], didBytes[1])

                for (frame in frames) {
                    if (!frame.isComplete || frame.isFlowControl) {
                        return SensorReading(
                            pid = pid,
                            ecuSource = "${definition.ecuModule.displayName} (${frame.ecuAddress})",
                            discoveryMethod = "Incomplete OEM frame",
                            availability = SensorAvailability.INVALID_RESPONSE,
                            dataSource = DataSourceType.MANUFACTURER_UDS,
                            rawHex = frame.dataBytes.joinToString("") { "%02X".format(it) }
                        )
                    }
                    val posIdx = findSubsequence(frame.dataBytes, targetHeader)
                    if (posIdx >= 0) {
                        val payload = frame.dataBytes.drop(posIdx + 3)
                        if (payload.size < definition.expectedBytes) {
                            return SensorReading(
                                pid = pid,
                                ecuSource = "${definition.ecuModule.displayName} (${frame.ecuAddress})",
                                discoveryMethod = "OEM UDS 0x22 ${definition.pidOrDid}",
                                availability = SensorAvailability.INVALID_RESPONSE,
                                dataSource = DataSourceType.MANUFACTURER_UDS,
                                rawHex = frame.dataBytes.joinToString("") { "%02X".format(it) }
                            )
                        }

                        val rawVal = extractUdsNumericValue(
                            bytes = payload.take(definition.expectedBytes),
                            isSigned = definition.isSigned,
                            bitMask = definition.bitMask,
                            bitShift = definition.bitShift
                        )
                        val scaled = (rawVal * definition.scaling) + definition.offset

                        return SensorReading(
                            pid = pid,
                            value = scaled,
                            ecuSource = "${definition.ecuModule.displayName} (${frame.ecuAddress})",
                            discoveryMethod = "OEM UDS 0x22 ${definition.pidOrDid}",
                            availability = SensorAvailability.SUPPORTED,
                            dataSource = DataSourceType.MANUFACTURER_UDS,
                            rawHex = frame.dataBytes.joinToString("") { "%02X".format(it) },
                            ecuResponses = mapOf(frame.ecuAddress.uppercase() to scaled)
                        )
                    }

                    val negIdx = findSubsequence(frame.dataBytes, listOf(0x7F, 0x22))
                    if (negIdx >= 0) {
                        val nrc = frame.dataBytes.getOrNull(negIdx + 2)
                        val availability = when (nrc) {
                            0x33, 0x35, 0x36, 0x7F -> SensorAvailability.OEM_DATA_REQUIRED
                            else -> SensorAvailability.UNSUPPORTED_BY_ECU
                        }
                        return SensorReading(
                            pid = pid,
                            ecuSource = "${definition.ecuModule.displayName} (${frame.ecuAddress})",
                            discoveryMethod = "OEM UDS 0x22 NRC 0x${nrc?.toString(16)?.uppercase() ?: "??"}",
                            availability = availability,
                            dataSource = DataSourceType.MANUFACTURER_UDS,
                            rawHex = frame.dataBytes.joinToString("") { "%02X".format(it) }
                        )
                    }
                }

                SensorReading(
                    pid = pid,
                    ecuSource = "${definition.ecuModule.displayName} (${definition.ecuAddress})",
                    discoveryMethod = "OEM UDS 0x22 ${definition.pidOrDid}",
                    availability = SensorAvailability.INVALID_RESPONSE,
                    dataSource = DataSourceType.MANUFACTURER_UDS,
                    rawHex = parseResult.cleanedPayload
                )
            }
        }
    }

    private fun extractUdsNumericValue(
        bytes: List<Int>,
        isSigned: Boolean,
        bitMask: Int?,
        bitShift: Int
    ): Double {
        if (bytes.isEmpty()) return 0.0
        if (bitMask != null) {
            return ((bytes[0] and bitMask) ushr bitShift).toDouble()
        }
        return when (bytes.size) {
            1 -> if (isSigned) bytes[0].toByte().toDouble() else bytes[0].toDouble()
            2 -> {
                val combined = (bytes[0] shl 8) or bytes[1]
                if (isSigned) combined.toShort().toDouble() else combined.toDouble()
            }
            else -> {
                val b0 = bytes.getOrElse(0) { 0 }.toLong()
                val b1 = bytes.getOrElse(1) { 0 }.toLong()
                val b2 = bytes.getOrElse(2) { 0 }.toLong()
                val b3 = bytes.getOrElse(3) { 0 }.toLong()
                val combined = (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
                if (isSigned) combined.toInt().toDouble() else combined.toDouble()
            }
        }
    }

    fun computeFormula(pidCode: String, bytes: List<Int>): Double? {
        if (bytes.isEmpty()) return null
        val a = bytes[0]
        val b = bytes.getOrNull(1) ?: 0
        val c = bytes.getOrNull(2) ?: 0

        return when (pidCode.uppercase()) {
            "0104" -> (a * 100.0) / 255.0
            "0105" -> (a - 40).toDouble()
            "0106", "0107", "0108", "0109" -> ((a - 128) * 100.0) / 128.0
            "010A" -> (a * 3.0)
            "010B" -> a.toDouble()
            "010C" -> if (bytes.size >= 2) ((a * 256) + b) / 4.0 else null
            "010D" -> a.toDouble()
            "010E" -> (a / 2.0) - 64.0
            "010F" -> (a - 40).toDouble()
            "0110" -> if (bytes.size >= 2) ((a * 256) + b) / 100.0 else null
            "0111" -> (a * 100.0) / 255.0
            "0114", "0115" -> if (bytes.size >= 2) a / 200.0 else null
            "011F" -> if (bytes.size >= 2) ((a * 256) + b).toDouble() else null
            "0121" -> if (bytes.size >= 2) ((a * 256) + b).toDouble() else null
            "0122" -> if (bytes.size >= 2) ((a * 256) + b) * 0.079 else null
            "0123" -> if (bytes.size >= 2) ((a * 256) + b) * 10.0 else null
            "0124" -> if (bytes.size >= 4) (2.0 / 65536.0) * ((a * 256) + b) else null
            "012C" -> (a * 100.0) / 255.0
            "012D" -> ((a - 128) * 100.0) / 128.0
            "012E" -> (a * 100.0) / 255.0
            "012F" -> if (a in 0..255) ((a * 100.0) / 255.0).coerceIn(0.0, 100.0) else null
            "0131" -> if (bytes.size >= 2) ((a * 256) + b).toDouble() else null
            "0132" -> if (bytes.size >= 2) {
                val signed = ((a shl 8) or b).toShort().toInt()
                signed / 4.0
            } else null
            "0133" -> a.toDouble()
            "013C", "013E" -> if (bytes.size >= 2) (((a * 256) + b) / 10.0) - 40.0 else null
            "0142" -> if (bytes.size >= 2) ((a * 256) + b) / 1000.0 else null
            "0143" -> if (bytes.size >= 2) ((a * 256) + b) * 100.0 / 255.0 else null
            "0144" -> if (bytes.size >= 2) ((a * 256) + b) * 2.0 / 65536.0 else null
            "0145", "0149", "014A" -> (a * 100.0) / 255.0
            "0146" -> (a - 40).toDouble()
            "014D", "014E" -> if (bytes.size >= 2) ((a * 256) + b).toDouble() else null
            "0159" -> if (bytes.size >= 2) ((a * 256) + b) * 10.0 else null
            "015C" -> (a - 40).toDouble()
            "015E" -> if (bytes.size >= 2) ((a * 256) + b) / 20.0 else null
            "0170" -> if (bytes.size >= 2) ((a * 256) + b) * 0.03125 else null
            "0178" -> if (bytes.size >= 2) (((a * 256) + b) / 10.0) - 40.0 else null
            "017A" -> if (bytes.size >= 2) ((a * 256) + b) * 0.01 else null
            "017C" -> if (bytes.size >= 2) (((a * 256) + b) / 10.0) - 40.0 else null
            "01A4" -> if (bytes.size >= 4) c.toDouble() else a.toDouble()
            else -> null
        }
    }

    /**
     * Decodes SAE J1979 PID 0151 Fuel Type Coding.
     */
    fun decodeFuelTypeCode(code: Int): String {
        return when (code) {
            0x01 -> "Gasoline"
            0x02 -> "Methanol"
            0x03 -> "Ethanol"
            0x04 -> "Diesel"
            0x05 -> "LPG"
            0x06 -> "CNG"
            0x07 -> "Propane"
            0x08 -> "Electric"
            0x09 -> "Bifuel Gasoline"
            0x11 -> "Hybrid Gasoline"
            0x12 -> "Hybrid Ethanol"
            0x13 -> "Hybrid Diesel"
            0x14 -> "Hybrid Electric"
            else -> "Fuel Code 0x${code.toString(16).uppercase()}"
        }
    }

    /**
     * Parses multi-line / multi-ECU supported-PID bitmask responses (e.g. 7E8 + 7E9 on 0100, 0120...)
     * on exact byte boundaries using IsoTpAssembler, merging all complete ECU bitmaps cleanly.
     */
    fun decodeSupportedPidMaskLines(queryCode: String, lines: List<String>): SupportedMaskDecodeResult {
        if (queryCode.length != 4) return SupportedMaskDecodeResult(emptySet(), emptyMap())
        val basePid = queryCode.substring(2, 4).toIntOrNull(16)
            ?: return SupportedMaskDecodeResult(emptySet(), emptyMap())

        val supported = linkedSetOf<String>()
        val sourcesByPid = linkedMapOf<String, LinkedHashSet<String>>()
        val perEcuSupported = linkedMapOf<String, MutableSet<String>>()
        var hasIncomplete = false
        var validMasksDecoded = 0
        val frames = IsoTpAssembler.assemble(lines)

        for (frame in frames) {
            if (frame.isFlowControl) continue
            if (!frame.isComplete) {
                hasIncomplete = true
                continue
            }
            val bytes = frame.dataBytes
            var searchStart = 0
            while (searchStart <= bytes.size - 6) {
                val idx = findSubsequence(bytes.subList(searchStart, bytes.size), listOf(0x41, basePid))
                if (idx < 0) break
                val absIdx = searchStart + idx
                if (absIdx + 6 <= bytes.size) {
                    val maskBytes = bytes.subList(absIdx + 2, absIdx + 6)
                    val ecuPids = HexUtils.toBitmaskSupportedPids(basePid, maskBytes)
                    validMasksDecoded++
                    supported.addAll(ecuPids)
                    val ecuKey = frame.ecuAddress.trim().uppercase()
                    perEcuSupported.getOrPut(ecuKey) { linkedSetOf() }.addAll(ecuPids)
                    val ecuLabel = formatEcuSourceLabel(ecuKey)
                    ecuPids.forEach { code ->
                        sourcesByPid.getOrPut(code) { linkedSetOf() }.add(ecuLabel)
                    }
                    searchStart = absIdx + 6
                } else {
                    hasIncomplete = true
                    break
                }
            }
        }

        val mergedSources = sourcesByPid.mapValues { (_, labels) ->
            labels.joinToString(" + ")
        }

        return SupportedMaskDecodeResult(
            supportedCodes = supported,
            ecuSourcesByPid = mergedSources,
            hasIncompleteFrames = hasIncomplete,
            hasValidMaskFrame = validMasksDecoded > 0,
            supportedPidsByEcu = perEcuSupported
        )
    }

    fun decodeSupportedPidMask(queryCode: String, rawPayload: String): Set<String> {
        val lines = rawPayload
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return decodeSupportedPidMaskLines(queryCode, lines).supportedCodes
    }

    private fun formatEcuSourceLabel(ecuAddress: String): String {
        val clean = ecuAddress.trim().uppercase()
        return when (clean) {
            "7E8" -> "Engine ECU (7E8)"
            "7E9" -> "Transmission ECU (7E9)"
            "7EA" -> "ABS/Hybrid ECU (7EA)"
            "7EB", "7EC" -> "Emissions/Secondary ECU ($clean)"
            "11", "0X11" -> "Sirius D42 ECM (KWP 0x11)"
            else -> "ECU ($clean)"
        }
    }

    private fun findSubsequence(bytes: List<Int>, pattern: List<Int>): Int {
        if (pattern.isEmpty() || bytes.size < pattern.size) return -1
        for (i in 0..(bytes.size - pattern.size)) {
            if (bytes.subList(i, i + pattern.size) == pattern) return i
        }
        return -1
    }
}
