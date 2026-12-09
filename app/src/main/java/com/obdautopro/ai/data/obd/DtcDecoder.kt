package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DtcStatusType

object DtcDecoder {

    private val FAMILY_CHARS = charArrayOf('P', 'C', 'B', 'U')

    /**
     * Decodes a 2-byte SAE J2012 DTC pair into standard 5-character code (e.g., 01 33 -> P0133).
     */
    fun decodeDtcBytes(highByte: Int, lowByte: Int): String? {
        if (highByte == 0 && lowByte == 0) return null
        val firstCharIndex = (highByte and 0xC0) shr 6
        val secondDigit = (highByte and 0x30) shr 4
        val thirdDigit = highByte and 0x0F
        val fourthDigit = (lowByte and 0xF0) shr 4
        val fifthDigit = lowByte and 0x0F

        val prefix = FAMILY_CHARS[firstCharIndex]
        return String.format("%c%d%X%X%X", prefix, secondDigit, thirdDigit, fourthDigit, fifthDigit)
    }

    /**
     * Decodes Mode 03 (43), Mode 07 (47), or Mode 0A (4A) responses, including CAN/ISO-TP multi-frame.
     */
    fun decodeObdDtcResponse(
        lines: List<String>,
        expectedResponseServiceByte: Int,
        statusType: DtcStatusType,
        milOn: Boolean = false
    ): List<DetectedDtc> {
        val frames = IsoTpAssembler.assemble(lines)
        val uniqueByCodeAndEcu = linkedMapOf<Pair<String, String>, DetectedDtc>()

        for (frame in frames) {
            val bytes = frame.dataBytes
            val svcIndex = bytes.indexOf(expectedResponseServiceByte)
            if (svcIndex < 0) continue

            // On CAN ISO 15765-4, byte after 0x43/0x47/0x4A can be DTC count if total remaining bytes is odd
            val payloadAfterService = bytes.drop(svcIndex + 1)
            val dtcBytes = if (payloadAfterService.size % 2 == 1) {
                payloadAfterService.drop(1)
            } else {
                payloadAfterService
            }

            var i = 0
            while (i + 1 < dtcBytes.size) {
                val hi = dtcBytes[i]
                val lo = dtcBytes[i + 1]
                val code = decodeDtcBytes(hi, lo)
                if (code != null) {
                    val key = code to frame.ecuAddress
                    if (!uniqueByCodeAndEcu.containsKey(key)) {
                        uniqueByCodeAndEcu[key] = DetectedDtc(
                            code = code,
                            info = DtcDatabase.lookup(code),
                            ecuSource = "ECU ${frame.ecuAddress}",
                            statusType = statusType,
                            milRequested = milOn && statusType == DtcStatusType.STORED
                        )
                    }
                }
                i += 2
            }
        }
        return uniqueByCodeAndEcu.values.toList()
    }

    /**
     * Decodes UDS ISO 14229 service 0x19 sub-function 0x02 (ReadDTCInformation: 59 02 <mask> [DTC_HI DTC_MID DTC_LOW STATUS]...).
     */
    fun decodeUds1902Response(
        lines: List<String>,
        ecuName: String
    ): List<DetectedDtc> {
        val frames = IsoTpAssembler.assemble(lines)
        val out = linkedMapOf<String, DetectedDtc>()

        for (frame in frames) {
            val bytes = frame.dataBytes
            val idx = bytes.indexOf(0x59)
            if (idx < 0 || idx + 2 >= bytes.size) continue
            if (bytes[idx + 1] != 0x02) continue

            // Skip 59 02 <DTCStatusAvailabilityMask>
            val records = bytes.drop(idx + 3)
            var i = 0
            while (i + 3 < records.size) {
                val hi = records[i]
                val lo = records[i + 1]
                val statusByte = records[i + 3]
                val code = decodeDtcBytes(hi, lo)
                if (code != null) {
                    val mil = (statusByte and 0x80) != 0
                    val statusType = when {
                        (statusByte and 0x08) != 0 -> DtcStatusType.STORED
                        (statusByte and 0x04) != 0 -> DtcStatusType.PENDING
                        else -> DtcStatusType.UDS_CURRENT
                    }
                    out[code] = DetectedDtc(
                        code = code,
                        info = DtcDatabase.lookup(code),
                        ecuSource = "$ecuName (${frame.ecuAddress})",
                        statusType = statusType,
                        milRequested = mil,
                        rawStatusByte = statusByte
                    )
                }
                i += 4
            }
        }
        return out.values.toList()
    }

    data class ClearDtcParseOutcome(
        val status: com.obdautopro.ai.domain.models.ClearDtcStatus,
        val acceptedEcus: List<String> = emptyList(),
        val rejectedEcus: List<com.obdautopro.ai.domain.models.EcuClearResponse> = emptyList(),
        val message: String
    )

    fun describeNrc(nrc: Int?): String {
        return when (nrc) {
            0x10 -> "General Reject (0x10)"
            0x11 -> "Service Not Supported (0x11)"
            0x12 -> "Sub-Function Not Supported (0x12)"
            0x13 -> "Incorrect Message Length / Format (0x13)"
            0x21 -> "Busy — Repeat Request (0x21)"
            0x22 -> "Conditions Not Correct — Check Ignition ON / Engine OFF (0x22)"
            0x31 -> "Request Out Of Range (0x31)"
            0x33 -> "Security Access Denied (0x33)"
            0x78 -> "Response Pending (0x78)"
            0x7E -> "Sub-Function Not Supported in Active Session (0x7E)"
            0x7F -> "Service Not Supported in Active Session (0x7F)"
            null -> "Unknown NRC"
            else -> "NRC 0x${nrc.toString(16).uppercase().padStart(2, '0')}"
        }
    }

    /**
     * Strictly validates a Mode 04 clear DTC response.
     * - Accepts ONLY byte-aligned positive response 0x44 (Mode 04 + 0x40).
     * - Rejects ELM "OK", empty payloads, sensor frames (e.g. 41 44), or unconfirmed text as NOT_CONFIRMED.
     * - Decodes negative 7F 04 <NRC> per ECU as ECU_REJECTED.
     * - Preserves multi-ECU CAN headers (e.g. 7E8 accepted, 7E9 rejected).
     */
    fun decodeClearDtcResponse(parseResult: ElmResponseParseResult): ClearDtcParseOutcome {
        return when (parseResult) {
            is ElmResponseParseResult.Timeout -> ClearDtcParseOutcome(
                status = com.obdautopro.ai.domain.models.ClearDtcStatus.TIMEOUT,
                message = "Mode 04 timed out waiting for ECU confirmation (${parseResult.timeoutMs}ms)."
            )
            ElmResponseParseResult.Empty -> ClearDtcParseOutcome(
                status = com.obdautopro.ai.domain.models.ClearDtcStatus.NO_COMMUNICATION,
                message = "No response received from ECU for Mode 04 clear."
            )
            is ElmResponseParseResult.ElmError -> {
                val upper = parseResult.errorCode.uppercase()
                val status = when {
                    upper.contains("TIMEOUT") || upper.contains("TIMED OUT") ->
                        com.obdautopro.ai.domain.models.ClearDtcStatus.TIMEOUT
                    parseResult.isNoData ||
                        upper.contains("UNABLE TO CONNECT") ||
                        upper.contains("BUS INIT") ||
                        upper.contains("CAN ERROR") ||
                        upper.contains("STOPPED") ->
                        com.obdautopro.ai.domain.models.ClearDtcStatus.NO_COMMUNICATION
                    else -> com.obdautopro.ai.domain.models.ClearDtcStatus.NOT_CONFIRMED
                }
                ClearDtcParseOutcome(
                    status = status,
                    message = "ECU/Adapter returned ${parseResult.errorCode} on Mode 04."
                )
            }
            is ElmResponseParseResult.Success -> {
                val lines = parseResult.lines
                val accepted = linkedSetOf<String>()
                val rejectedByEcu = linkedMapOf<String, com.obdautopro.ai.domain.models.EcuClearResponse>()
                val responsePendingEcus = linkedSetOf<String>()

                // Inspect grouped lines and single-frame lines per ECU so 7F 04 78 + 44 or multi-ECU replies are handled accurately
                val grouped = Elm327Parser.groupLinesByEcu(lines)
                for ((ecu, ecuLines) in grouped) {
                    val assembledFrames = IsoTpAssembler.assemble(ecuLines, defaultEcu = ecu)
                    val candidateFrames = if (ecuLines.size > 1 && assembledFrames.all { it.dataBytes.size <= 7 }) {
                        // Multiple single-frame lines under same ECU (e.g. 7F 04 78 followed by 44)
                        ecuLines.flatMap { single -> IsoTpAssembler.assemble(listOf(single), defaultEcu = ecu) }
                    } else {
                        assembledFrames
                    }

                    for (frame in candidateFrames) {
                        if (frame.isFlowControl || !frame.isComplete || frame.dataBytes.isEmpty()) continue
                        val bytes = frame.dataBytes
                        val ecuKey = frame.ecuAddress.uppercase()

                        // Check negative response 7F 04 [NRC]
                        val negIdx = findClearSubsequence(bytes, listOf(0x7F, 0x04))
                        if (negIdx >= 0) {
                            val nrc = bytes.getOrNull(negIdx + 2)
                            if (nrc == 0x78) {
                                responsePendingEcus.add(ecuKey)
                            } else {
                                rejectedByEcu[ecuKey] = com.obdautopro.ai.domain.models.EcuClearResponse(
                                    ecuAddress = ecuKey,
                                    accepted = false,
                                    rejectedNrc = nrc,
                                    detail = describeNrc(nrc)
                                )
                            }
                            continue
                        }

                        // Check positive Mode 04 confirmation byte 0x44 at service ID offset
                        val isPositive44 = bytes[0] == 0x44 ||
                            (bytes.size >= 4 && (bytes[0] and 0xC0) == 0x80 && bytes[3] == 0x44)
                        if (isPositive44) {
                            accepted.add(ecuKey)
                            rejectedByEcu.remove(ecuKey)
                        }
                    }
                }

                val rejectedList = rejectedByEcu.values.toList()
                val acceptedList = accepted.toList()

                when {
                    acceptedList.isNotEmpty() && rejectedList.isEmpty() -> ClearDtcParseOutcome(
                        status = com.obdautopro.ai.domain.models.ClearDtcStatus.ECU_ACCEPTED,
                        acceptedEcus = acceptedList,
                        message = "ECU accepted Mode 04 clear (0x44 from ${acceptedList.joinToString(", ")})."
                    )
                    acceptedList.isNotEmpty() && rejectedList.isNotEmpty() -> ClearDtcParseOutcome(
                        status = com.obdautopro.ai.domain.models.ClearDtcStatus.ECU_REJECTED,
                        acceptedEcus = acceptedList,
                        rejectedEcus = rejectedList,
                        message = "Partial clear: ${acceptedList.joinToString(", ")} accepted 0x44, but ${rejectedList.joinToString { "${it.ecuAddress} rejected (${it.detail})" }}."
                    )
                    rejectedList.isNotEmpty() -> ClearDtcParseOutcome(
                        status = com.obdautopro.ai.domain.models.ClearDtcStatus.ECU_REJECTED,
                        rejectedEcus = rejectedList,
                        message = "ECU rejected Mode 04 clear: ${rejectedList.joinToString { "${it.ecuAddress}: ${it.detail}" }}"
                    )
                    responsePendingEcus.isNotEmpty() -> ClearDtcParseOutcome(
                        status = com.obdautopro.ai.domain.models.ClearDtcStatus.NOT_CONFIRMED,
                        message = "ECU returned Response Pending (7F 04 78) without final 0x44 confirmation."
                    )
                    lines.any { it.trim().equals("OK", ignoreCase = true) } -> ClearDtcParseOutcome(
                        status = com.obdautopro.ai.domain.models.ClearDtcStatus.NOT_CONFIRMED,
                        message = "Adapter returned OK without ECU 0x44 confirmation — DTC clear not confirmed."
                    )
                    else -> ClearDtcParseOutcome(
                        status = com.obdautopro.ai.domain.models.ClearDtcStatus.NOT_CONFIRMED,
                        message = "ECU response (${parseResult.cleanedPayload.take(40)}) did not contain Mode 04 confirmation (0x44)."
                    )
                }
            }
        }
    }

    private fun findClearSubsequence(bytes: List<Int>, pattern: List<Int>): Int {
        if (bytes.size < pattern.size) return -1
        for (i in 0..(bytes.size - pattern.size)) {
            if (bytes.subList(i, i + pattern.size) == pattern) return i
        }
        return -1
    }
}
