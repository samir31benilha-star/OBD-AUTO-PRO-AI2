package com.obdautopro.ai

import com.obdautopro.ai.data.obd.ClearDtcCoordinator
import com.obdautopro.ai.data.obd.DtcDecoder
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.data.obd.ObdPidDecoder
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.ObdPollingService
import com.obdautopro.ai.data.obd.PostClearVerificationSnapshot
import com.obdautopro.ai.data.obd.SmartPIDDiscoveryEngine
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.ClearDtcStatus
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.SensorAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class FixClearDtcAndDiscoveryTest {

    // =====================================================================
    // TASK 1 — 10 STRICT MODE 04 DTC CLEARING TESTS
    // =====================================================================

    @Test
    fun `clearDtcs Case 1 - valid 0x44 and clean rescan returns CLEARED_CONFIRMED and marks history CLEARED`() = runTest {
        val sent = mutableListOf<String>()
        val conn = ScriptedMode04Connection(
            sentCommands = sent,
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.success("44\r>")
                    "0101" -> Result.success("41 01 00 07 65 00\r>")
                    "03" -> Result.success("43 00 00\r>")
                    "07" -> Result.success("47 00 00\r>")
                    "0A" -> Result.success("4A 00 00\r>")
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)
        var historyMarkedCount = 0
        var latestSnapshot: PostClearVerificationSnapshot? = null

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
            onEcuAcceptedMarkHistory = { historyMarkedCount++ },
            onVerificationScanComplete = { latestSnapshot = it }
        )

        assertEquals(ClearDtcStatus.CLEARED_CONFIRMED, result.status)
        assertEquals(1, historyMarkedCount)
        assertNotNull(latestSnapshot)
        assertTrue(latestSnapshot!!.scanSucceeded)
        assertEquals(0, result.storedRemaining)
        assertEquals(0, result.pendingRemaining)
        assertEquals(0, result.permanentRemaining)
        assertFalse(result.milStillOn)
        assertEquals(1, sent.count { it == "04" })
    }

    @Test
    fun `clearDtcs Case 2 - adapter OK without 0x44 returns NOT_CONFIRMED and never clears history`() = runTest {
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.success("OK\r>")
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)
        var historyMarked = false

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
            onEcuAcceptedMarkHistory = { historyMarked = true }
        )

        assertEquals(ClearDtcStatus.NOT_CONFIRMED, result.status)
        assertFalse(historyMarked)
    }

    @Test
    fun `clearDtcs Case 3 - negative response 7F 04 22 returns ECU_REJECTED with NRC and preserves history`() = runTest {
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.success("7E8 03 7F 04 22\r>")
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)
        var historyMarked = false

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
            onEcuAcceptedMarkHistory = { historyMarked = true }
        )

        assertEquals(ClearDtcStatus.ECU_REJECTED, result.status)
        assertEquals(1, result.rejectedEcus.size)
        assertEquals(0x22, result.rejectedEcus.first().rejectedNrc)
        assertTrue(result.message.contains("0x22"))
        assertFalse(historyMarked)
    }

    @Test
    fun `clearDtcs Case 4 - NO DATA on Mode 04 returns NO_COMMUNICATION`() = runTest {
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.success("NO DATA\r>")
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN
        )

        assertEquals(ClearDtcStatus.NO_COMMUNICATION, result.status)
    }

    @Test
    fun `clearDtcs Case 5 - timeout on Mode 04 returns TIMEOUT and preserves history`() = runTest {
        val sent = mutableListOf<String>()
        val conn = ScriptedMode04Connection(
            sentCommands = sent,
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.failure(SocketTimeoutException("Read timed out"))
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)
        var historyMarked = false

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
            onEcuAcceptedMarkHistory = { historyMarked = true }
        )

        assertEquals(ClearDtcStatus.TIMEOUT, result.status)
        assertFalse(historyMarked)
        // Must NOT auto-retry Mode 04
        assertEquals(1, sent.count { it == "04" })
    }

    @Test
    fun `clearDtcs Case 6 - disconnected transport aborts before Mode 04 and never transmits 04`() = runTest {
        val sent = mutableListOf<String>()
        val conn = ScriptedMode04Connection(
            connected = false,
            sentCommands = sent,
            responder = { Result.failure(IllegalStateException("Disconnected")) }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN
        )

        assertEquals(ClearDtcStatus.NO_COMMUNICATION, result.status)
        assertFalse(sent.contains("04"))
    }

    @Test
    fun `clearDtcs Case 7 - 0x44 accepted but verification scan still sees Mode 03 DTC returns NOT_CONFIRMED`() = runTest {
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.success("44\r>")
                    "0101" -> Result.success("41 01 81 07 65 00\r>") // MIL still ON, 1 DTC
                    "03" -> Result.success("43 01 71\r>") // P0171 still active!
                    "07" -> Result.success("47 00 00\r>")
                    "0A" -> Result.success("4A 00 00\r>")
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)
        var snapshot: PostClearVerificationSnapshot? = null

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
            onVerificationScanComplete = { snapshot = it }
        )

        assertEquals(ClearDtcStatus.NOT_CONFIRMED, result.status)
        assertEquals(1, result.storedRemaining)
        assertTrue(result.milStillOn)
        assertEquals(listOf("P0171"), snapshot?.storedDtcs?.map { it.code })
    }

    @Test
    fun `clearDtcs Case 8 - 0x44 with remaining Mode 0A permanent DTC confirms clear and reports permanent count honestly`() = runTest {
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "04" -> Result.success("44\r>")
                    "0101" -> Result.success("41 01 00 07 65 00\r>") // MIL OFF
                    "03" -> Result.success("43 00 00\r>")
                    "07" -> Result.success("47 00 00\r>")
                    "0A" -> Result.success("4A 04 20\r>") // P0420 permanent
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = { false },
            restorePolling = {},
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN
        )

        assertEquals(ClearDtcStatus.CLEARED_CONFIRMED, result.status)
        assertEquals(0, result.storedRemaining)
        assertEquals(0, result.pendingRemaining)
        assertEquals(1, result.permanentRemaining)
        assertTrue(result.message.contains("Permanent", ignoreCase = true))
    }

    @Test
    fun `clearDtcs Case 9 - multi-ECU mixed accept and reject preserves ECU headers and sensor 41 44 never falsely matches 0x44`() {
        // Multi-ECU mixed: 7E8 accepts (44), 7E9 rejects (7F 04 22)
        val mixedParsed = Elm327Parser.parseResponse("04", "7E8 01 44\r7E9 03 7F 04 22\r>")
        val mixedOutcome = DtcDecoder.decodeClearDtcResponse(mixedParsed)
        assertEquals(ClearDtcStatus.ECU_REJECTED, mixedOutcome.status)
        assertEquals(listOf("ECU 7E8"), mixedOutcome.acceptedEcus)
        assertEquals(1, mixedOutcome.rejectedEcus.size)
        assertEquals("ECU 7E9", mixedOutcome.rejectedEcus.first().ecuAddress)
        assertEquals(0x22, mixedOutcome.rejectedEcus.first().rejectedNrc)

        // Response Pending (7F 04 78) followed by positive 44 on same ECU must accept
        val pendingThenAccept = Elm327Parser.parseResponse("04", "7E8 03 7F 04 78\r7E8 01 44\r>")
        val pendingOutcome = DtcDecoder.decodeClearDtcResponse(pendingThenAccept)
        assertEquals(ClearDtcStatus.ECU_ACCEPTED, pendingOutcome.status)
        assertEquals(listOf("ECU 7E8"), pendingOutcome.acceptedEcus)

        // Byte-alignment trap: PID 0144 response "41 44 80 00" contains byte 0x44 at index 1, NOT service 0x44!
        val sensor4144 = Elm327Parser.parseResponse("04", "7E8 04 41 44 80 00\r>")
        val sensorOutcome = DtcDecoder.decodeClearDtcResponse(sensor4144)
        assertEquals(ClearDtcStatus.NOT_CONFIRMED, sensorOutcome.status)
        assertTrue(sensorOutcome.acceptedEcus.isEmpty())
    }

    @Test
    fun `clearDtcs Case 10 - polling is paused before Mode 04 and always restored in finally even on failure`() = runTest {
        val pausedState = AtomicBoolean(false)
        val pauseEvents = mutableListOf<String>()
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> {
                        assertTrue("Polling must be paused before 0100/04", pausedState.get())
                        Result.success("41 00 BE 3E B8 13\r>")
                    }
                    "04" -> {
                        assertTrue("Polling must be paused during Mode 04", pausedState.get())
                        Result.failure(RuntimeException("Simulated bus drop"))
                    }
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val coordinator = ClearDtcCoordinator(postClearDelayMs = 0L)

        val result = coordinator.executeClearDtcs(
            engine = engine,
            diagnosticMutex = Mutex(),
            pausePolling = {
                val prev = pausedState.getAndSet(true)
                pauseEvents.add("pause")
                prev
            },
            restorePolling = { prev ->
                pausedState.set(prev)
                pauseEvents.add("restore:$prev")
            },
            oemProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN
        )

        assertEquals(ClearDtcStatus.NO_COMMUNICATION, result.status)
        assertFalse("Polling must be restored to unpaused after Mode 04 failure", pausedState.get())
        assertEquals(listOf("pause", "restore:false"), pauseEvents)
    }

    // =====================================================================
    // TASK 2 — 8 FUEL LEVEL (012F) TESTS
    // =====================================================================

    @Test
    fun `fuelLevel Case 1 - 0120 bitmap supporting 012F discovers FUEL_LEVEL as NOT_YET_TESTED`() = runTest {
        // 0120 mask with bit for 012F set:
        // PID 21..28 = byte0, 29..30 = byte1 -> 012F is PID 0x2F (offset 0x0F in 0120..0140):
        // bit 32 - 15 = 17 -> byte1 (PIDs 29..30): bit (30 - 2F) = 1 -> 0x02
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>") // bit 0120 (LSB) = 1
                    "0120" -> Result.success("41 20 80 02 00 00\r>") // 0121 + 012F supported, 0140=0
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val discovery = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(
            Elm327Engine(conn, minCommandGapMs = 0L),
            "fuel_supported"
        )

        assertTrue(discovery.supportedMode01Codes.contains("012F"))
        assertEquals(SensorAvailability.NOT_YET_TESTED, discovery.initialRegistry["012F"]?.availability)
        assertEquals(1, ObdPidRegistry.ALL_STANDARD_PIDS.count { it.code == "012F" })
    }

    @Test
    fun `fuelLevel Case 2 - 0120 excluding 012F marks UNSUPPORTED_BY_ECU with manufacturer note and no fake 0 percent`() = runTest {
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "0120" -> Result.success("41 20 80 00 00 00\r>") // 012F bit = 0
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val discovery = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(
            Elm327Engine(conn, minCommandGapMs = 0L),
            "fuel_unsupported"
        )

        val reading = discovery.initialRegistry["012F"]!!
        assertFalse(discovery.supportedMode01Codes.contains("012F"))
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, reading.availability)
        assertNull(reading.value)
        assertTrue(reading.discoveryMethod.contains("manufacturer", ignoreCase = true))
    }

    @Test
    fun `fuelLevel Case 3 - SAE formula decodes 0x00, 0x80, 0xFF cleanly`() {
        val r00 = ObdPidDecoder.decode(ObdPidRegistry.FUEL_LEVEL, Elm327Parser.parseResponse("012F", "41 2F 00\r>"))
        val r80 = ObdPidDecoder.decode(ObdPidRegistry.FUEL_LEVEL, Elm327Parser.parseResponse("012F", "41 2F 80\r>"))
        val rFF = ObdPidDecoder.decode(ObdPidRegistry.FUEL_LEVEL, Elm327Parser.parseResponse("012F", "41 2F FF\r>"))

        assertEquals(SensorAvailability.SUPPORTED, r00.availability)
        assertEquals(0.0, r00.value!!, 0.001)

        assertEquals(SensorAvailability.SUPPORTED, r80.availability)
        assertEquals(128.0 * 100.0 / 255.0, r80.value!!, 0.001)

        assertEquals(SensorAvailability.SUPPORTED, rFF.availability)
        assertEquals(100.0, rFF.value!!, 0.001)
    }

    @Test
    fun `fuelLevel Case 4 - truncated 41 2F response returns INVALID_RESPONSE not 0 percent`() {
        val truncated = ObdPidDecoder.decode(ObdPidRegistry.FUEL_LEVEL, Elm327Parser.parseResponse("012F", "41 2F\r>"))
        assertEquals(SensorAvailability.INVALID_RESPONSE, truncated.availability)
        assertNull(truncated.value)
    }

    @Test
    fun `fuelLevel Case 5 - timeout on 012F returns TIMEOUT not UNSUPPORTED_BY_ECU`() {
        val timeout = ObdPidDecoder.decode(
            ObdPidRegistry.FUEL_LEVEL,
            ElmResponseParseResult.Timeout(2000L, "")
        )
        assertEquals(SensorAvailability.TIMEOUT, timeout.availability)
        assertNull(timeout.value)
    }

    @Test
    fun `fuelLevel Case 6 - 7F 01 12 on 012F returns UNSUPPORTED_BY_ECU`() {
        val nrc = ObdPidDecoder.decode(
            ObdPidRegistry.FUEL_LEVEL,
            Elm327Parser.parseResponse("012F", "7E8 03 7F 01 12\r>")
        )
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, nrc.availability)
        assertNull(nrc.value)
    }

    @Test
    fun `fuelLevel Case 7 - multi-ECU attribution separates 7E8 supporting 012F from 7E9`() {
        val maskParsed = Elm327Parser.parseResponse(
            "0120",
            "7E8 06 41 20 80 02 00 00\r7E9 06 41 20 80 00 00 00\r>"
        ) as ElmResponseParseResult.Success
        val maskDecoded = ObdPidDecoder.decodeSupportedPidMaskLines("0120", maskParsed.lines)

        assertTrue(maskDecoded.supportedPidsByEcu["7E8"]?.contains("012F") == true)
        assertFalse(maskDecoded.supportedPidsByEcu["7E9"]?.contains("012F") == true)
        assertEquals("Engine ECU (7E8)", maskDecoded.ecuSourcesByPid["012F"])
    }

    @Test
    fun `empty or failed ECU bitmap never causes blind polling of every PID`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val sent = mutableListOf<String>()
            val conn = ScriptedMode04Connection(
                sentCommands = sent,
                responder = { cmd ->
                    if (cmd == "0100") Result.success("NO DATA\r>")
                    else Result.success("NO DATA\r>")
                }
            )
            val engine = Elm327Engine(conn, minCommandGapMs = 0L)
            val discovery = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(engine, "empty_bitmap")
            assertTrue(discovery.supportedMode01Codes.isEmpty())

            val pollingService = ObdPollingService(scope)
            pollingService.seedSmartDiscovery(discovery)
            pollingService.startPolling(
                engine = engine,
                supportedPidHints = discovery.supportedMode01Codes,
                refreshIntervalMsProvider = { 50L },
                onConnectionLost = {}
            )
            delay(150L)
            pollingService.stopPolling()

            // The discovery request is the only allowed transmission. An empty bitmap is not
            // permission to send dozens of unverified Mode 01 requests continuously.
            assertEquals(listOf("0100"), sent)
            assertTrue(pollingService.scanAllSupportedOnce(engine, emptySet()).isEmpty())
            assertEquals(listOf("0100"), sent)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `fuelLevel Case 8 - ObdPollingService actively polls 012F without manual favoriting`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val polled012F = AtomicInteger(0)
            val conn = ScriptedMode04Connection(
                responder = { cmd ->
                    when (cmd) {
                        "010C" -> Result.success("41 0C 0F A0\r>") // 1000 RPM
                        "012F" -> {
                            polled012F.incrementAndGet()
                            Result.success("41 2F 99\r>") // 60.0%
                        }
                        else -> Result.success("41 ${cmd.takeLast(2)} 32\r>")
                    }
                }
            )
            val engine = Elm327Engine(conn, minCommandGapMs = 0L)
            val pollingService = ObdPollingService(scope)

            pollingService.startPolling(
                engine = engine,
                supportedPidHints = setOf("010C", "012F"),
                refreshIntervalMsProvider = { 50L },
                onConnectionLost = {}
            )

            // Wait briefly for at least 1 polling cycle on Dispatchers.Default
            var attempts = 0
            while (polled012F.get() == 0 && attempts < 50) {
                delay(25L)
                attempts++
            }
            pollingService.stopPolling()

            assertTrue("ObdPollingService must poll 012F automatically", polled012F.get() >= 1)
            val fuelReading = pollingService.readings.value["012F"]
            assertNotNull(fuelReading)
            assertEquals(SensorAvailability.SUPPORTED, fuelReading!!.availability)
            assertEquals(153.0 * 100.0 / 255.0, fuelReading.value!!, 0.01)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `fuelLevel Case 9 - 0120 TIMEOUT keeps 012F UNKNOWN_SUPPORT_PENDING_VERIFICATION and captures raw diagnostics`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val conn = ScriptedMode04Connection(
                responder = { cmd ->
                    when (cmd) {
                        "0100" -> Result.success("7E8 06 41 00 BE 3E B8 13\r>") // bit 0120 = 1
                        "0120" -> Result.failure(SocketTimeoutException("Read timed out on 0120"))
                        "012F" -> Result.success("7E8 03 41 2F 80\r>") // Manual probe succeeds
                        else -> Result.success("NO DATA\r>")
                    }
                }
            )
            val engine = Elm327Engine(conn, minCommandGapMs = 0L)
            val discovery = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(engine, "timeout_0120")

            val initialFuel = discovery.initialRegistry["012F"]!!
            assertEquals(SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION, initialFuel.availability)
            assertNull(initialFuel.value)
            assertTrue(discovery.raw0100Response.contains("41 00 BE 3E B8 13"))
            assertTrue(discovery.raw0120Response.contains("TIMEOUT", ignoreCase = true) || discovery.raw0120Response.contains("timed out", ignoreCase = true))
            assertNull(discovery.isPid2FSupportedByBitmap)
            assertTrue(discovery.ecuHeaders.contains("7E8"))

            val pollingService = ObdPollingService(scope)
            pollingService.seedSmartDiscovery(discovery)

            // Before manual verification, raw diagnostic snapshot reflects pending support
            val beforeDiag = pollingService.fuelDiagnostic.value
            assertEquals(SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION, beforeDiag.availability)
            assertNull(beforeDiag.pid2FSupportedByBitmap)
            assertNull(beforeDiag.calculatedFuelPercent)

            // Controlled manual verification of 012F returns 0x80 -> ~50.2%
            val manual = pollingService.verifyFuelLevelOnce(engine)
            assertEquals("7E8", manual.ecuHeader)
            assertEquals(0x80, manual.byteA)
            assertEquals(SensorAvailability.SUPPORTED, manual.reading.availability)
            assertEquals(128.0 * 100.0 / 255.0, manual.reading.value!!, 0.01)

            val afterDiag = pollingService.fuelDiagnostic.value
            assertTrue(afterDiag.raw012FResponse.contains("41 2F 80"))
            assertEquals(0x80, afterDiag.parsedByteA012F)
            assertEquals(128.0 * 100.0 / 255.0, afterDiag.calculatedFuelPercent!!, 0.01)
            assertEquals(SensorAvailability.SUPPORTED, afterDiag.availability)
            assertNull(afterDiag.failureReason)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `fuelLevel Case 10 - manual 012F NO DATA or 7F 01 12 never shows 0 percent and captures exact failure`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var returnNegative = false
            val conn = ScriptedMode04Connection(
                responder = { cmd ->
                    when (cmd) {
                        "012F" -> if (returnNegative) {
                            Result.success("7E8 03 7F 01 12\r>")
                        } else {
                            Result.success("NO DATA\r>")
                        }
                        else -> Result.success("NO DATA\r>")
                    }
                }
            )
            val engine = Elm327Engine(conn, minCommandGapMs = 0L)
            val pollingService = ObdPollingService(scope)

            val noDataInfo = pollingService.verifyFuelLevelOnce(engine)
            assertEquals(SensorAvailability.NO_RESPONSE, noDataInfo.reading.availability)
            assertNull(noDataInfo.reading.value)
            assertNull(pollingService.fuelDiagnostic.value.calculatedFuelPercent)
            assertTrue(pollingService.fuelDiagnostic.value.raw012FResponse.contains("NO DATA"))

            returnNegative = true
            val nrcInfo = pollingService.verifyFuelLevelOnce(engine)
            assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, nrcInfo.reading.availability)
            assertNull(nrcInfo.reading.value)
            assertNull(pollingService.fuelDiagnostic.value.calculatedFuelPercent)
            assertTrue(pollingService.fuelDiagnostic.value.raw012FResponse.contains("7F 01 12"))
            assertTrue(pollingService.fuelDiagnostic.value.failureReason?.contains("7F 01 12") == true)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `fuelLevel Case 11 - scheduler replaces 8-PID default and polls more than 12 supported sensors sequentially without truncation`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            // 16 supported PIDs including 012F (Fuel Level) and upper PIDs 0142, 015E
            val supported16 = linkedSetOf(
                "0104", "0105", "0106", "0107",
                "010B", "010C", "010D", "010E",
                "010F", "0110", "0111", "011F",
                "0121", "012F", "0142", "015E"
            )
            val polledPids = java.util.Collections.synchronizedSet(mutableSetOf<String>())
            val conn = ScriptedMode04Connection(
                responder = { cmd ->
                    if (cmd.startsWith("01") && cmd.length == 4) {
                        polledPids.add(cmd)
                    }
                    when (cmd) {
                        // 0100: 04,05,06,07,0B,0C,0D,0E,0F,10,11,1F + 0120 = E0+ (using hex masks for clean test coverage)
                        "0100" -> Result.success("7E8 06 41 00 1E 3F 80 03\r>") // includes 04..07,0B..11,1F,20
                        "0120" -> Result.success("7E8 06 41 20 80 02 00 01\r>") // 0121, 012F + 0140
                        "0140" -> Result.success("7E8 06 41 40 40 00 00 04\r>") // 0142 + 015E
                        "012F" -> Result.success("7E8 03 41 2F A0\r>") // 62.7%
                        "015E" -> Result.success("7E8 04 41 5E 01 90\r>") // 20.0 L/h
                        "010C" -> Result.success("7E8 04 41 0C 0F A0\r>")
                        else -> Result.success("7E8 04 41 ${cmd.takeLast(2)} 40 00\r>")
                    }
                }
            )
            val engine = Elm327Engine(conn, minCommandGapMs = 0L)
            val discovery = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(engine, "sixteen_pids")
            assertTrue(discovery.supportedMode01Codes.containsAll(supported16))

            val pollingService = ObdPollingService(scope)
            pollingService.seedSmartDiscovery(discovery)

            // activeTargetPids must reflect discovered supported list (>8 & >12), NOT default 8-PID STANDARD_PIDS
            assertTrue(pollingService.activeTargetPids.value.size >= 16)
            assertTrue(pollingService.activeTargetPids.value.any { it.code == "012F" })
            assertTrue(pollingService.activeTargetPids.value.any { it.code == "015E" })

            // Verify 012F is already in catalog under FUEL before first poll completes
            val catalogFuel = discovery.activeCatalogPids.firstOrNull { it.code == "012F" }
            assertNotNull(catalogFuel)
            assertEquals(com.obdautopro.ai.domain.models.PidCategory.FUEL, catalogFuel!!.category)

            pollingService.startPolling(
                engine = engine,
                supportedPidHints = discovery.supportedMode01Codes,
                refreshIntervalMsProvider = { 25L },
                onConnectionLost = {}
            )

            // Allow ~3-4 rapid cycles on Dispatchers.Default so sequential round-robin hits ALL 16 PIDs
            var attempts = 0
            while (!polledPids.containsAll(supported16) && attempts < 120) {
                delay(20L)
                attempts++
            }
            pollingService.stopPolling()

            assertTrue(
                "All 16 supported PIDs including >12 should be polled sequentially; missing=${supported16 - polledPids}",
                polledPids.containsAll(supported16)
            )
            val fuelReading = pollingService.readings.value["012F"]!!
            assertEquals(SensorAvailability.SUPPORTED, fuelReading.availability)
            assertEquals(160.0 * 100.0 / 255.0, fuelReading.value!!, 0.05)
        } finally {
            scope.cancel()
        }
    }

    // =====================================================================
    // TASK 3 & 6 — UNIVERSAL DISCOVERY CHAIN, CACHE CLEAR, & SAFE RETRIES
    // =====================================================================

    @Test
    fun `discovery chains bitmaps cleanly through 01E0 and stops when continuation bit is 0`() = runTest {
        val sent = mutableListOf<String>()
        val conn = ScriptedMode04Connection(
            sentCommands = sent,
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 80 00 00 01\r>") // +0120
                    "0120" -> Result.success("41 20 00 02 00 01\r>") // 012F +0140
                    "0140" -> Result.success("41 40 10 00 00 01\r>") // 0144 +0160
                    "0160" -> Result.success("41 60 00 00 00 01\r>") // +0180
                    "0180" -> Result.success("41 80 00 00 00 01\r>") // +01A0
                    "01A0" -> Result.success("41 A0 00 00 00 01\r>") // +01C0
                    "01C0" -> Result.success("41 C0 00 00 00 01\r>") // +01E0
                    "01E0" -> Result.success("41 E0 00 00 00 00\r>") // terminal block
                    else -> Result.success("NO DATA\r>")
                }
            }
        )

        val result = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(
            Elm327Engine(conn, minCommandGapMs = 0L),
            "full_chain"
        )

        assertEquals(listOf("0100", "0120", "0140", "0160", "0180", "01A0", "01C0", "01E0"), sent)
        assertTrue(result.supportedMode01Codes.contains("012F"))
        assertTrue(result.supportedMode01Codes.contains("0144"))
        assertNull(result.bitmapErrorReason)
    }

    @Test
    fun `discovery clearCache allows fresh vehicle PID profile on reconnect and verifies new standard PID formulas`() = runTest {
        val discoveryEngine = SmartPIDDiscoveryEngine()
        // Vehicle A: supports 010C only
        val connA = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 00 10 00 00\r>") // 010C only
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val resA = discoveryEngine.discoverLayerAStandardPids(Elm327Engine(connA, minCommandGapMs = 0L), "session")
        assertFalse(resA.supportedMode01Codes.contains("012F"))

        // Clear cache on reconnect -> Vehicle B supports 012F & 015E
        discoveryEngine.clearCache()
        val connB = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> Result.success("41 00 BE 3E B8 13\r>")
                    "0120" -> Result.success("41 20 80 02 00 01\r>") // 012F + 0140
                    "0140" -> Result.success("41 40 00 00 00 04\r>") // 015E (byte 3 bit 2)
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val resB = discoveryEngine.discoverLayerAStandardPids(Elm327Engine(connB, minCommandGapMs = 0L), "session")
        assertTrue(resB.supportedMode01Codes.contains("012F"))
        assertTrue(resB.supportedMode01Codes.contains("015E"))

        // Verify newly added standard PID formulas (0144, 0146, 015E)
        val eqRatio = ObdPidDecoder.decode(
            ObdPidRegistry.COMMANDED_EQUIV_RATIO,
            Elm327Parser.parseResponse("0144", "41 44 80 00\r>")
        )
        assertEquals(1.0, eqRatio.value!!, 0.001)

        val ambientTemp = ObdPidDecoder.decode(
            ObdPidRegistry.AMBIENT_AIR_TEMP,
            Elm327Parser.parseResponse("0146", "41 46 41\r>") // 65 - 40 = 25C
        )
        assertEquals(25.0, ambientTemp.value!!, 0.001)

        val fuelRate = ObdPidDecoder.decode(
            ObdPidRegistry.ENGINE_FUEL_RATE,
            Elm327Parser.parseResponse("015E", "41 5E 01 90\r>") // 400 / 20 = 20.0 L/h
        )
        assertEquals(20.0, fuelRate.value!!, 0.001)
    }

    @Test
    fun `Elm327Engine executeReadCommandWithRetry retries safe read once on timeout but never retries Mode 04`() = runTest {
        val readAttempts = AtomicInteger(0)
        val clearAttempts = AtomicInteger(0)
        val conn = ScriptedMode04Connection(
            responder = { cmd ->
                when (cmd) {
                    "0100" -> {
                        val n = readAttempts.incrementAndGet()
                        if (n == 1) Result.failure(SocketTimeoutException("Transient timeout"))
                        else Result.success("41 00 BE 3E B8 13\r>")
                    }
                    "04" -> {
                        clearAttempts.incrementAndGet()
                        Result.failure(SocketTimeoutException("Timeout on 04"))
                    }
                    else -> Result.success("NO DATA\r>")
                }
            }
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)

        val readRes = engine.executeReadCommandWithRetry("0100", timeoutMs = 500L, maxRetries = 1)
        assertTrue(readRes.isSuccess)
        assertTrue(readRes.getOrThrow() is ElmResponseParseResult.Success)
        assertEquals(2, readAttempts.get())

        val clearRes = engine.executeReadCommandWithRetry("04", timeoutMs = 500L, maxRetries = 2)
        assertTrue(clearRes.isFailure)
        assertEquals(1, clearAttempts.get())
    }

    private class ScriptedMode04Connection(
        private val connected: Boolean = true,
        private val sentCommands: MutableList<String> = mutableListOf(),
        private val responder: (String) -> Result<String>
    ) : ObdConnection {
        private var lastCmd = ""
        override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
        override suspend fun connect(): Result<Unit> = Result.success(Unit)
        override suspend fun disconnect() {}
        override fun isConnected(): Boolean = connected
        override suspend fun sendCommand(command: String): Result<Unit> {
            val clean = command.trim().uppercase()
            lastCmd = clean
            sentCommands.add(clean)
            return if (connected) Result.success(Unit) else Result.failure(IllegalStateException("Disconnected"))
        }

        override suspend fun readResponse(timeoutMs: Long): Result<String> {
            return responder(lastCmd)
        }
    }
}
