package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.ClearDtcResult
import com.obdautopro.ai.domain.models.ClearDtcStatus
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PostClearVerificationSnapshot(
    val storedDtcs: List<DetectedDtc>,
    val pendingDtcs: List<DetectedDtc>,
    val permanentDtcs: List<DetectedDtc>,
    val checkEngineStatus: CheckEngineStatus,
    val scanSucceeded: Boolean
)

/**
 * Coordinates strict SAE J1979 Mode 04 DTC clearing:
 * 1. Acquires exclusive diagnostic mutex & pauses live polling (always restored in finally).
 * 2. Verifies real adapter connection and responding ECU before sending Mode 04.
 * 3. Sends Mode 04 once (no automatic retry on clear command).
 * 4. Accepts positive ECU confirmation ONLY on byte-aligned 0x44.
 * 5. Marks DTC history CLEARED only after confirmed 0x44 acceptance (never deletes history).
 * 6. Waits postClearDelayMs, rescans Modes 0101 / 03 / 07 / 0A, and reports honest final status.
 */
class ClearDtcCoordinator(
    private val postClearDelayMs: Long = 600L
) {
    suspend fun executeClearDtcs(
        engine: Elm327Engine?,
        diagnosticMutex: Mutex,
        pausePolling: () -> Boolean,
        restorePolling: (Boolean) -> Unit,
        oemProfile: OemManufacturerProfile,
        protocol: DiagnosticProtocol,
        ecuTimeoutMs: Long = 3500L,
        onStatusChanged: (ClearDtcStatus, String) -> Unit = { _, _ -> },
        onEcuAcceptedMarkHistory: suspend (List<String>) -> Unit = {},
        onVerificationScanComplete: suspend (PostClearVerificationSnapshot) -> Unit = {}
    ): ClearDtcResult {
        return diagnosticMutex.withLock {
            val wasPaused = pausePolling()
            try {
                onStatusChanged(ClearDtcStatus.CHECKING_CONNECTION, "Verifying adapter & responding ECU...")
                if (engine == null || !engine.isConnectionAlive()) {
                    val msg = "No active adapter connection — cannot send Mode 04 clear."
                    onStatusChanged(ClearDtcStatus.NO_COMMUNICATION, msg)
                    return@withLock ClearDtcResult(ClearDtcStatus.NO_COMMUNICATION, msg)
                }

                // Verify ECU is actively responding on the diagnostic bus before clearing
                val linkProbe = engine.executeReadCommandWithRetry("0100", timeoutMs = ecuTimeoutMs, maxRetries = 1)
                if (linkProbe.isFailure) {
                    val err = linkProbe.exceptionOrNull()
                    val isTimeout = err is java.net.SocketTimeoutException ||
                        err?.message?.contains("timeout", ignoreCase = true) == true
                    val status = if (isTimeout) ClearDtcStatus.TIMEOUT else ClearDtcStatus.NO_COMMUNICATION
                    val msg = if (isTimeout) {
                        "ECU link check timed out before Mode 04."
                    } else {
                        "Adapter/ECU communication lost before Mode 04: ${err?.message ?: "Disconnected"}"
                    }
                    onStatusChanged(status, msg)
                    return@withLock ClearDtcResult(status, msg)
                }
                when (val probeParsed = linkProbe.getOrThrow()) {
                    is ElmResponseParseResult.Timeout -> {
                        val msg = "ECU did not answer pre-clear check (Timeout)."
                        onStatusChanged(ClearDtcStatus.TIMEOUT, msg)
                        return@withLock ClearDtcResult(ClearDtcStatus.TIMEOUT, msg)
                    }
                    ElmResponseParseResult.Empty -> {
                        val msg = "No response from vehicle ECU — verify ignition is ON."
                        onStatusChanged(ClearDtcStatus.NO_COMMUNICATION, msg)
                        return@withLock ClearDtcResult(ClearDtcStatus.NO_COMMUNICATION, msg)
                    }
                    is ElmResponseParseResult.ElmError -> {
                        val status = if (probeParsed.errorCode.contains("TIMEOUT", ignoreCase = true)) {
                            ClearDtcStatus.TIMEOUT
                        } else {
                            ClearDtcStatus.NO_COMMUNICATION
                        }
                        val msg = "ECU unavailable (${probeParsed.errorCode}) — Mode 04 aborted."
                        onStatusChanged(status, msg)
                        return@withLock ClearDtcResult(status, msg)
                    }
                    is ElmResponseParseResult.Success -> {
                        val decodedMask = ObdPidDecoder.decodeSupportedPidMaskLines("0100", probeParsed.lines)
                        if (!decodedMask.hasValidMaskFrame) {
                            val msg = "ECU link unconfirmed (invalid 0100 handshake) — Mode 04 aborted."
                            onStatusChanged(ClearDtcStatus.NO_COMMUNICATION, msg)
                            return@withLock ClearDtcResult(ClearDtcStatus.NO_COMMUNICATION, msg)
                        }
                    }
                }

                // Transmit Mode 04 ONCE — never auto-retry a clear command
                onStatusChanged(ClearDtcStatus.SENDING_MODE_04, "Sending Mode 04 Clear DTCs request...")
                val clearRes = engine.executeCommand("04", timeoutMs = maxOf(ecuTimeoutMs, 4000L))
                if (clearRes.isFailure) {
                    val err = clearRes.exceptionOrNull()
                    val isTimeout = err is java.net.SocketTimeoutException ||
                        err?.message?.contains("timeout", ignoreCase = true) == true
                    val status = if (isTimeout) ClearDtcStatus.TIMEOUT else ClearDtcStatus.NO_COMMUNICATION
                    val msg = if (isTimeout) {
                        "Mode 04 timed out waiting for ECU confirmation."
                    } else {
                        "Mode 04 transmission failed: ${err?.message ?: "Transport error"}"
                    }
                    onStatusChanged(status, msg)
                    return@withLock ClearDtcResult(status, msg)
                }

                val parseOutcome = DtcDecoder.decodeClearDtcResponse(clearRes.getOrThrow())
                if (parseOutcome.status != ClearDtcStatus.ECU_ACCEPTED) {
                    onStatusChanged(parseOutcome.status, parseOutcome.message)
                    return@withLock ClearDtcResult(
                        status = parseOutcome.status,
                        message = parseOutcome.message,
                        acceptedEcus = parseOutcome.acceptedEcus,
                        rejectedEcus = parseOutcome.rejectedEcus
                    )
                }

                // Confirmed 0x44 received
                onStatusChanged(ClearDtcStatus.ECU_ACCEPTED, parseOutcome.message)
                onEcuAcceptedMarkHistory(parseOutcome.acceptedEcus)

                if (postClearDelayMs > 0L) {
                    delay(postClearDelayMs)
                }

                // Post-clear verification rescan (0101, 03, 07, 0A)
                onStatusChanged(ClearDtcStatus.VERIFYING, "Verifying Stored (03), Pending (07), Permanent (0A) & MIL (0101)...")
                val verification = verifyAfterClear(
                    engine = engine,
                    oemProfile = oemProfile,
                    protocol = protocol,
                    ecuTimeoutMs = ecuTimeoutMs
                )
                onVerificationScanComplete(verification)

                val storedLeft = verification.storedDtcs.size
                val pendingLeft = verification.pendingDtcs.size
                val permLeft = verification.permanentDtcs.size
                val milStillOn = verification.checkEngineStatus.milOn

                val (finalStatus, finalMessage) = when {
                    !verification.scanSucceeded -> {
                        ClearDtcStatus.NOT_CONFIRMED to
                            "ECU returned 0x44, but verification scan (03/07/0101) failed — confirm status manually."
                    }
                    storedLeft == 0 && pendingLeft == 0 && !milStillOn -> {
                        val permNote = if (permLeft > 0) {
                            " $permLeft Permanent DTC(s) (Mode 0A) remain as required by OBD-II until drive-cycle self-test passes."
                        } else {
                            ""
                        }
                        ClearDtcStatus.CLEARED_CONFIRMED to
                            "Clear confirmed by ${parseOutcome.acceptedEcus.joinToString(", ")}: 0 Stored, 0 Pending, MIL OFF.$permNote"
                    }
                    else -> {
                        ClearDtcStatus.NOT_CONFIRMED to
                            "ECU returned 0x44, but faults remain after rescan ($storedLeft Stored, $pendingLeft Pending${if (milStillOn) ", MIL ON" else ""})."
                    }
                }

                onStatusChanged(finalStatus, finalMessage)
                ClearDtcResult(
                    status = finalStatus,
                    message = finalMessage,
                    acceptedEcus = parseOutcome.acceptedEcus,
                    rejectedEcus = parseOutcome.rejectedEcus,
                    storedRemaining = storedLeft,
                    pendingRemaining = pendingLeft,
                    permanentRemaining = permLeft,
                    milStillOn = milStillOn
                )
            } finally {
                restorePolling(wasPaused)
            }
        }
    }

    private suspend fun verifyAfterClear(
        engine: Elm327Engine,
        oemProfile: OemManufacturerProfile,
        protocol: DiagnosticProtocol,
        ecuTimeoutMs: Long
    ): PostClearVerificationSnapshot {
        val ceRes = engine.executeReadCommandWithRetry("0101", timeoutMs = ecuTimeoutMs, maxRetries = 1).getOrNull()
        val ceDecoded = if (ceRes is ElmResponseParseResult.Success) {
            ReadinessDecoder.decodePid0101(ceRes.cleanedPayload)
        } else null
        val ce = ceDecoded ?: CheckEngineStatus(
            emissionsReadyVerdict = "Unavailable — ECU did not respond to 0101"
        )

        val r03 = engine.executeReadCommandWithRetry("03", timeoutMs = ecuTimeoutMs, maxRetries = 1).getOrNull()
        val stored03 = if (r03 is ElmResponseParseResult.Success) {
            DtcDecoder.decodeObdDtcResponse(r03.lines, 0x43, DtcStatusType.STORED, ce.milOn)
                .map { it.copy(info = DtcDatabase.lookup(it.code, oemProfile)) }
        } else emptyList()

        val kwp18Dtcs = if (protocol == DiagnosticProtocol.KWP2000 &&
            oemProfile.id == ChevroletSiriusD42Profile.PROFILE_ID
        ) {
            val r18 = engine.executeReadCommandWithRetry("1800FF00", timeoutMs = ecuTimeoutMs, maxRetries = 1).getOrNull()
            if (r18 is ElmResponseParseResult.Success) {
                ChevroletSiriusD42Profile.decodeKwp18Dtcs(r18.lines, oemProfile)
            } else emptyList()
        } else emptyList()

        val stored = (stored03 + kwp18Dtcs).distinctBy { it.code to it.ecuSource }

        val r07 = engine.executeReadCommandWithRetry("07", timeoutMs = ecuTimeoutMs, maxRetries = 1).getOrNull()
        val pending = if (r07 is ElmResponseParseResult.Success) {
            DtcDecoder.decodeObdDtcResponse(r07.lines, 0x47, DtcStatusType.PENDING)
                .map { it.copy(info = DtcDatabase.lookup(it.code, oemProfile)) }
        } else emptyList()

        val r0A = engine.executeReadCommandWithRetry("0A", timeoutMs = ecuTimeoutMs, maxRetries = 1).getOrNull()
        val permanent = if (r0A is ElmResponseParseResult.Success) {
            DtcDecoder.decodeObdDtcResponse(r0A.lines, 0x4A, DtcStatusType.PERMANENT)
                .map { it.copy(info = DtcDatabase.lookup(it.code, oemProfile)) }
        } else emptyList()

        val scanSucceeded = r03 is ElmResponseParseResult.Success ||
            r07 is ElmResponseParseResult.Success ||
            r0A is ElmResponseParseResult.Success ||
            ceDecoded != null

        val updatedCe = ce.copy(
            storedCount = stored.size,
            pendingCount = pending.size,
            permanentCount = permanent.size
        )

        return PostClearVerificationSnapshot(
            storedDtcs = stored,
            pendingDtcs = pending,
            permanentDtcs = permanent,
            checkEngineStatus = updatedCe,
            scanSucceeded = scanSucceeded
        )
    }
}
