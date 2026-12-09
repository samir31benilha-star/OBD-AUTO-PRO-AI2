package com.obdautopro.ai.data.obd

sealed class ElmResponseParseResult {
    data class Success(
        val cleanedPayload: String,
        val lines: List<String>,
        val rawResponse: String = cleanedPayload
    ) : ElmResponseParseResult()
    data class ElmError(val errorCode: String, val rawResponse: String) : ElmResponseParseResult() {
        val isNoData: Boolean get() = errorCode.contains("NO DATA", ignoreCase = true)
        val isAdapterError: Boolean get() = !isNoData
    }
    data class Timeout(val timeoutMs: Long = 0L, val partialResponse: String = "") : ElmResponseParseResult()
    data object Empty : ElmResponseParseResult()
}

object Elm327Parser {
    private val KNOWN_ERRORS = listOf(
        "UNABLE TO CONNECT",
        "BUS INIT: ERROR",
        "BUS INIT...ERROR",
        "BUS INIT ERROR",
        "CAN ERROR",
        "BUFFER FULL",
        "FB ERROR",
        "DATA ERROR",
        "NO DATA",
        "STOPPED",
        "ERROR",
        "?"
    )

    private val SEARCHING_REGEX = Regex("(?i)SEARCHING\\.{0,3}")
    private val BUS_INIT_OK_REGEX = Regex("(?i)BUS\\s+INIT:\\s*\\.{0,3}\\s*OK")
    private val BUS_INIT_PREFIX_REGEX = Regex("(?i)^BUS\\s+INIT[:\\.]*\\s*(OK)?\\s*")
    private val TIMEOUT_REGEX = Regex("(?i)\\b(TIMEOUT|TIMED\\s*OUT)\\b")
    private val HEX_LINE_REGEX = Regex("^(?:[0-9A-Fa-f]{1,8}:\\s*)?(?:[0-9A-Fa-f]{2,8}\\s*)+$")
    private val CAN_PREFIX_FLOW_CONTROL_REGEX = Regex("^(?:[0-9A-Fa-f]{3}|[0-9A-Fa-f]{8})\\s+3[0-9A-Fa-f](?:\\s+[0-9A-Fa-f]{2})*$")
    private val RAW_FLOW_CONTROL_REGEX = Regex("^3[0-9A-Fa-f](?:\\s*[0-9A-Fa-f]{2}){0,7}$")

    fun formatCommand(rawCommand: String): String {
        return rawCommand.trim().uppercase() + "\r"
    }

    fun containsPrompt(buffer: CharSequence): Boolean {
        return buffer.contains('>')
    }

    fun isFlowControlLine(line: String): Boolean {
        val trimmed = line.trim().uppercase()
        return CAN_PREFIX_FLOW_CONTROL_REGEX.matches(trimmed) ||
            (RAW_FLOW_CONTROL_REGEX.matches(trimmed) && trimmed.replace(" ", "").length in 2..16)
    }

    fun parseTimeout(timeoutMs: Long, partialResponse: String = ""): ElmResponseParseResult.Timeout {
        return ElmResponseParseResult.Timeout(timeoutMs = timeoutMs, partialResponse = partialResponse)
    }

    fun parseResponse(
        sentCommand: String,
        rawResponse: String,
        requirePrompt: Boolean = false
    ): ElmResponseParseResult {
        val sanitizedRaw = rawResponse
            .replace("\u0000", "")
            .replace("«", "")
            .replace("»", "")

        if (requirePrompt && !sanitizedRaw.contains('>')) {
            val upperRaw = sanitizedRaw.uppercase()
            val hasFatalError = KNOWN_ERRORS.any { err ->
                err != "?" && upperRaw.contains(err)
            }
            if (!hasFatalError) {
                return ElmResponseParseResult.Timeout(partialResponse = sanitizedRaw.trim())
            }
        }

        val withoutPrompt = sanitizedRaw
            .substringBeforeLast('>', missingDelimiterValue = sanitizedRaw)
            .replace(">", "")

        val normalizedCommand = sentCommand.trim().uppercase()
        val compactCommand = normalizedCommand.replace(" ", "")
        val spacedCommandRegex = if (compactCommand.isNotEmpty() && compactCommand.length >= 2) {
            val pattern = compactCommand.toCharArray().joinToString("\\s*") { Regex.escape(it.toString()) }
            Regex("^(?i)$pattern(?:\\s+(.*)|([467][0-9A-F].*))?$")
        } else {
            null
        }

        val rawLines = withoutPrompt
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line -> stripCommandEcho(line, normalizedCommand, compactCommand, spacedCommandRegex) }
            .map { it.replace(SEARCHING_REGEX, "").trim() }
            .map { line ->
                val upper = line.uppercase()
                if (upper.contains("BUS INIT") && !upper.contains("ERROR")) {
                    line.replace(BUS_INIT_OK_REGEX, "").replace(BUS_INIT_PREFIX_REGEX, "").trim()
                } else {
                    line
                }
            }
            .filter { it.isNotEmpty() }

        if (rawLines.isEmpty()) {
            return ElmResponseParseResult.Empty
        }

        val combined = rawLines.joinToString("\n")
        val upperCombined = combined.uppercase()

        if (TIMEOUT_REGEX.containsMatchIn(upperCombined)) {
            return ElmResponseParseResult.Timeout(partialResponse = combined)
        }

        // Preserve valid OBD/UDS hex lines (including multi-ECU frames, excluding standalone Flow Control frames)
        val validHexLines = rawLines.filter { line ->
            val u = line.uppercase()
            !KNOWN_ERRORS.any { err -> if (err == "?") u == "?" else u.contains(err) } &&
                HEX_LINE_REGEX.matches(line) &&
                !isFlowControlLine(line)
        }

        for (err in KNOWN_ERRORS) {
            val matched = if (err == "?") {
                rawLines.any { it == "?" }
            } else {
                upperCombined.contains(err)
            }
            if (matched) {
                // In multi-ECU broadcast (e.g., 7E8 answers + 7E9 NO DATA), preserve the responding ECU frames
                if (err == "NO DATA" && validHexLines.isNotEmpty()) {
                    return ElmResponseParseResult.Success(
                        cleanedPayload = validHexLines.joinToString("\n"),
                        lines = validHexLines,
                        rawResponse = sanitizedRaw.trim()
                    )
                }
                return ElmResponseParseResult.ElmError(err, combined)
            }
        }

        if (upperCombined.contains("BUS INIT")) {
            return ElmResponseParseResult.ElmError("BUS INIT", combined)
        }

        val nonFlowControlLines = rawLines.filterNot { isFlowControlLine(it) }
        if (nonFlowControlLines.isEmpty() && rawLines.any { isFlowControlLine(it) }) {
            return ElmResponseParseResult.ElmError("FLOW CONTROL ONLY", combined)
        }

        return ElmResponseParseResult.Success(
            cleanedPayload = nonFlowControlLines.joinToString("\n"),
            lines = nonFlowControlLines,
            rawResponse = sanitizedRaw.trim()
        )
    }

    private fun stripCommandEcho(
        line: String,
        normalizedCommand: String,
        compactCommand: String,
        spacedCommandRegex: Regex?
    ): String {
        val lineUpper = line.uppercase()
        val lineCompact = lineUpper.replace(" ", "")
        if (normalizedCommand.isNotEmpty() && lineUpper == normalizedCommand) return ""
        if (compactCommand.isNotEmpty() && lineCompact == compactCommand) return ""
        if (normalizedCommand.isNotEmpty() &&
            lineUpper.startsWith(normalizedCommand) &&
            line.length > normalizedCommand.length &&
            line[normalizedCommand.length].isWhitespace()
        ) {
            return line.substring(normalizedCommand.length).trim()
        }
        if (spacedCommandRegex != null) {
            val match = spacedCommandRegex.matchEntire(line)
            if (match != null) {
                val afterSpace = match.groupValues.getOrNull(1).orEmpty().trim()
                val afterCompact = match.groupValues.getOrNull(2).orEmpty().trim()
                val remainder = afterSpace.ifEmpty { afterCompact }
                if (remainder.isNotEmpty()) return remainder
            }
        }
        return line
    }

    fun groupLinesByEcu(lines: List<String>, defaultEcu: String = "7E8"): Map<String, List<String>> {
        val grouped = linkedMapOf<String, MutableList<String>>()
        for (line in lines) {
            val tokens = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val first = tokens.firstOrNull()
            val ecu = if (first != null && (first.length == 3 || first.length == 8) &&
                first.all { it.uppercaseChar() in '0'..'9' || it.uppercaseChar() in 'A'..'F' } &&
                tokens.size >= 2
            ) {
                first.uppercase()
            } else {
                defaultEcu
            }
            grouped.getOrPut(ecu) { mutableListOf() }.add(line.trim())
        }
        return grouped
    }

    fun parseAdapterIdentification(response: String): String {
        val cleaned = response.lines()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.equals("OK", ignoreCase = true) }
        return cleaned ?: "Unknown ELM327 Adapter"
    }

    fun parseProtocolDescription(response: String): String {
        val cleaned = response.lines()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        return cleaned ?: "AUTO"
    }
}
