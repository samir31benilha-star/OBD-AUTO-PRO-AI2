package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.LogSeverity
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ElmInitResult(
    val adapterIdentity: String,
    val protocolDescription: String,
    val supportedPidProbeRaw: String
)

class Elm327Engine(
    private val connection: ObdConnection,
    private val minCommandGapMs: Long = 20L,
    private val onLog: (LogSeverity, String) -> Unit = { _, _ -> }
) {
    private val commandMutex = Mutex()
    private var lastCommandEndMs: Long = 0L
    @Volatile
    private var activeBusMinGapMs: Long = minCommandGapMs

    companion object {
        val INIT_SEQUENCE = listOf(
            "ATZ",
            "ATE0",
            "ATL0",
            "ATS0",
            "ATH0",
            "ATSP0"
        )
        const val KWP2000_MIN_INTER_COMMAND_GAP_MS = 55L
    }

    /**
     * Serializes every ELM327 command using a Mutex so a new command is never
     * transmitted before the previous command finishes or times out, while
     * respecting bus timing (including KWP2000 P3min pacing).
     */
    suspend fun executeCommand(
        command: String,
        timeoutMs: Long = 3000L
    ): Result<ElmResponseParseResult> = commandMutex.withLock {
        if (!connection.isConnected()) {
            return@withLock Result.failure(IllegalStateException("Adapter is not connected"))
        }

        val effectiveGap = maxOf(minCommandGapMs, activeBusMinGapMs)
        val elapsedSinceLast = System.currentTimeMillis() - lastCommandEndMs
        if (lastCommandEndMs > 0L && effectiveGap > 0L && elapsedSinceLast < effectiveGap) {
            delay(effectiveGap - elapsedSinceLast)
        }

        val formatted = Elm327Parser.formatCommand(command)
        onLog(LogSeverity.TX, command.trim().uppercase())

        val txResult = connection.executeTransaction(formatted, timeoutMs)
        lastCommandEndMs = System.currentTimeMillis()

        if (txResult.isFailure) {
            val err = txResult.exceptionOrNull() ?: IllegalStateException("Read/write failed")
            onLog(LogSeverity.WARNING, "Transport error/timeout [$command]: ${err.message}")
            return@withLock Result.failure(err)
        }

        val raw = txResult.getOrThrow()
        val parsed = Elm327Parser.parseResponse(command, raw)
        when (parsed) {
            is ElmResponseParseResult.Success -> onLog(LogSeverity.RX, parsed.cleanedPayload)
            is ElmResponseParseResult.ElmError -> onLog(LogSeverity.WARNING, "ELM Error [${parsed.errorCode}]")
            is ElmResponseParseResult.Timeout -> onLog(LogSeverity.WARNING, "Timeout for $command")
            ElmResponseParseResult.Empty -> onLog(LogSeverity.WARNING, "Empty response for $command")
        }
        return@withLock Result.success(parsed)
    }

    /**
     * Executes a command and always resolves transport/read timeouts into ElmResponseParseResult.Timeout
     * and link drops into ElmResponseParseResult.ElmError instead of collapsing into null/UNSUPPORTED.
     */
    suspend fun executeCommandParsed(
        command: String,
        timeoutMs: Long = 3000L
    ): ElmResponseParseResult {
        val res = executeCommand(command, timeoutMs)
        if (res.isSuccess) return res.getOrThrow()
        val err = res.exceptionOrNull()
        val msg = err?.message.orEmpty()
        return if (err is java.net.SocketTimeoutException ||
            msg.contains("timed out", ignoreCase = true) ||
            msg.contains("timeout", ignoreCase = true)
        ) {
            ElmResponseParseResult.Timeout(timeoutMs = timeoutMs, partialResponse = msg)
        } else {
            ElmResponseParseResult.ElmError("ADAPTER_ERROR", msg)
        }
    }

    /**
     * Bounded retry strictly for safe read-only commands on transient empty/timeout replies.
     * Mutating/clear commands (such as Mode 04 or UDS 0x14) are NEVER automatically retried.
     */
    suspend fun executeReadCommandWithRetry(
        command: String,
        timeoutMs: Long = 3000L,
        maxRetries: Int = 1
    ): Result<ElmResponseParseResult> {
        val clean = command.trim().uppercase()
        val isWriteOrClear = clean == "04" ||
            clean.startsWith("04 ") ||
            clean == "14" ||
            clean.startsWith("14 ") ||
            clean.startsWith("14FF")
        val allowedRetries = if (isWriteOrClear) 0 else maxRetries.coerceIn(0, 2)

        var attempt = 0
        while (true) {
            val res = executeCommand(command, timeoutMs)
            val parsed = res.getOrNull()
            val shouldRetry = attempt < allowedRetries && (
                (res.isFailure && connection.isConnected() && res.exceptionOrNull() is java.net.SocketTimeoutException) ||
                    parsed is ElmResponseParseResult.Timeout ||
                    parsed is ElmResponseParseResult.Empty
                )
            if (!shouldRetry) {
                return res
            }
            attempt++
            delay(40L)
        }
    }

    fun isConnectionAlive(): Boolean = connection.isConnected()

    /**
     * Phase 1 Adapter Initialization: runs ATZ, ATE0, ATL0, ATS0, ATH0, ATSP0, then ATI.
     */
    suspend fun initializeAdapter(): Result<String> {
        for (cmd in INIT_SEQUENCE) {
            val timeout = if (cmd == "ATZ") 4000L else 2500L
            val res = executeCommand(cmd, timeout)
            if (res.isFailure) {
                return Result.failure(
                    IllegalStateException("Adapter initialization failed at $cmd: ${res.exceptionOrNull()?.message}")
                )
            }
            val parsed = res.getOrThrow()
            if (parsed is ElmResponseParseResult.ElmError && cmd != "ATZ") {
                return Result.failure(
                    IllegalStateException("Adapter rejected $cmd: ${parsed.errorCode}")
                )
            }
            if (parsed is ElmResponseParseResult.Timeout && cmd != "ATZ") {
                return Result.failure(
                    IllegalStateException("Adapter initialization timed out at $cmd")
                )
            }
            if (cmd == "ATZ") {
                delay(250)
            }
        }

        val atiResult = executeCommand("ATI", timeoutMs = 2500L)
        val adapterId = when (val parsed = atiResult.getOrNull()) {
            is ElmResponseParseResult.Success -> Elm327Parser.parseAdapterIdentification(parsed.cleanedPayload)
            else -> "ELM327 Compatible"
        }
        onLog(LogSeverity.SUCCESS, "Adapter initialized: $adapterId")
        return Result.success(adapterId)
    }

    /**
     * ECU Handshake: probes PID 0100 to verify ECU link and reads active protocol via ATDP.
     */
    suspend fun detectVehicleEcu(adapterIdentity: String): Result<ElmInitResult> {
        val probeResult = executeCommand("0100", timeoutMs = 6000L)
        if (probeResult.isFailure) {
            return Result.failure(
                IllegalStateException("ECU probe timed out: ${probeResult.exceptionOrNull()?.message}")
            )
        }

        val probeParsed = probeResult.getOrThrow()
        when (probeParsed) {
            is ElmResponseParseResult.ElmError -> {
                return Result.failure(
                    IllegalStateException("ECU communication error: ${probeParsed.errorCode}")
                )
            }
            is ElmResponseParseResult.Timeout -> {
                return Result.failure(
                    IllegalStateException("ECU probe timed out after ${probeParsed.timeoutMs}ms")
                )
            }
            ElmResponseParseResult.Empty -> {
                return Result.failure(
                    IllegalStateException("No response from vehicle ECU (ignition off or unsupported bus)")
                )
            }
            is ElmResponseParseResult.Success -> {
                val payload = probeParsed.cleanedPayload.replace(" ", "").uppercase()
                if (!payload.contains("4100")) {
                    return Result.failure(
                        IllegalStateException("Unexpected ECU handshake response: ${probeParsed.cleanedPayload}")
                    )
                }

                val protocolRes = executeCommand("ATDP", timeoutMs = 2500L)
                val protocol = when (val p = protocolRes.getOrNull()) {
                    is ElmResponseParseResult.Success -> Elm327Parser.parseProtocolDescription(p.cleanedPayload)
                    else -> "AUTO"
                }

                onLog(LogSeverity.SUCCESS, "ECU connected via $protocol")
                return Result.success(
                    ElmInitResult(
                        adapterIdentity = adapterIdentity,
                        protocolDescription = protocol,
                        supportedPidProbeRaw = probeParsed.rawResponse.ifBlank { probeParsed.cleanedPayload }
                    )
                )
            }
        }
    }

    suspend fun setHeadersEnabled(enabled: Boolean): Boolean {
        val cmd = if (enabled) "ATH1" else "ATH0"
        val res = executeCommand(cmd, timeoutMs = 2000L).getOrNull()
        return res is ElmResponseParseResult.Success
    }

    suspend fun setSpacesEnabled(enabled: Boolean): Boolean {
        val cmd = if (enabled) "ATS1" else "ATS0"
        val res = executeCommand(cmd, timeoutMs = 2000L).getOrNull()
        return res is ElmResponseParseResult.Success
    }

    suspend fun setTargetEcuAddress(txId: String, rxId: String? = null): Boolean {
        val sh = executeCommand("ATSH $txId", timeoutMs = 2000L).getOrNull()
        if (sh !is ElmResponseParseResult.Success) return false
        if (!rxId.isNullOrBlank()) {
            val cra = executeCommand("ATCRA $rxId", timeoutMs = 2000L).getOrNull()
            if (cra !is ElmResponseParseResult.Success) return false
        }
        return true
    }

    suspend fun resetDefaultAddressing() {
        executeCommand("ATCRA", timeoutMs = 2000L)
        executeCommand("ATSH 7DF", timeoutMs = 2000L)
    }

    /**
     * Configures ISO 14230-4 KWP2000 K-Line session hygiene (headers off, extended ELM adaptive timing,
     * and KWP inter-request spacing) WITHOUT sending CAN-only 11-bit ATSH 7DF / ATCRA commands.
     */
    suspend fun configureKwp2000Session() {
        if (minCommandGapMs > 0L) {
            activeBusMinGapMs = maxOf(minCommandGapMs, KWP2000_MIN_INTER_COMMAND_GAP_MS)
        }
        executeCommand("ATH0", timeoutMs = 2000L)
        executeCommand("ATST 32", timeoutMs = 2000L)
    }

    fun resetBusTiming() {
        activeBusMinGapMs = minCommandGapMs
    }

    suspend fun readAdapterVoltage(): String? {
        val res = executeCommand("ATRV", timeoutMs = 2000L).getOrNull()
        return if (res is ElmResponseParseResult.Success) {
            res.lines.firstOrNull()?.trim()
        } else {
            null
        }
    }
}
