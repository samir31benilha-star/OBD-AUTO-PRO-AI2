package com.obdautopro.ai

import com.obdautopro.ai.data.bluetooth.BluetoothClassicConnection
import com.obdautopro.ai.data.bluetooth.ClassicStreamTransport
import com.obdautopro.ai.data.obd.AutoOEMProfileSelector
import com.obdautopro.ai.data.obd.ChevroletSiriusD42Profile
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.OEMFullSystemScanner
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.data.obd.ObdPidDecoder
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.SmartPIDDiscoveryEngine
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.ReportHealthStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.services.SmartAutoScanCoordinator
import com.obdautopro.ai.utils.DefaultDispatcherProvider
import com.obdautopro.ai.utils.ReportExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class Phase3ReviewFixesTest {

    // =====================================================================
    // 1. CHEVROLET SIRIUS D42 PROFILE MATCHING & YEAR CLAIMS
    // =====================================================================

    @Test
    fun `broad OEM prefixes and single factors never auto-confirm Chevrolet Sirius D42`() {
        val selector = AutoOEMProfileSelector()

        val broadCases = listOf(
            // Unrelated Bosch ECU containing "D42" substring in ECU name
            VehicleProfile(
                vin = "KL1SF69T67B123456",
                make = "Chevrolet",
                manufacturer = "Chevrolet",
                ecuName = "BOSCH EDC17D42",
                hardwareNumber = "0281012345",
                softwareNumber = "1B1234",
                calibrationIds = listOf("CAD999")
            ),
            // Old broad "1B" / "1C" / "3B" / "CAD" prefixes must not match
            VehicleProfile(
                vin = "KL1SF69T67B123456",
                make = "Chevrolet",
                manufacturer = "Chevrolet",
                softwareNumber = "1C9999",
                calibrationIds = listOf("3B0001")
            ),
            // KL1 WMI alone on KWP2000 without ECU/HW/SW proof
            VehicleProfile(
                vin = "KL1SF69T67B123456",
                make = "Chevrolet",
                manufacturer = "Chevrolet"
            ),
            // Model + brand without ECU proof
            VehicleProfile(
                make = "Chevrolet",
                manufacturer = "Chevrolet",
                model = "Aveo",
                engineInfo = "1.4 DOHC"
            )
        )

        for (profile in broadCases) {
            val d42Eval = ChevroletSiriusD42Profile.evaluateMatch(
                vin = profile.vin,
                ecuName = profile.ecuName,
                hardwareNumber = profile.hardwareNumber,
                softwareNumber = profile.softwareNumber,
                calibrationIds = profile.calibrationIds,
                model = profile.model,
                engineInfo = profile.engineInfo,
                detectedProtocol = DiagnosticProtocol.KWP2000
            )
            assertFalse("Unexpected D42 confirmation for $profile", d42Eval.isConfirmedMatch)

            val outcome = selector.selectProfile(profile, DiagnosticProtocol.KWP2000)
            assertNotEquals(
                "Selector must NOT auto-select D42 for broad/unverified input: $profile",
                ChevroletSiriusD42Profile.PROFILE_ID,
                outcome.selectedProfile.id
            )
        }
    }

    @Test
    fun `unsupported hardcoded year range does not trigger D42 profile confirmation`() {
        val firstSignalDef = ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.first().toOemSensorDefinition()
        assertFalse(firstSignalDef.yearCompatibility.contains("2004"))
        assertFalse(firstSignalDef.yearCompatibility.contains("2015"))

        val yearOnlyEval = ChevroletSiriusD42Profile.evaluateMatch(
            vin = "",
            ecuName = "",
            hardwareNumber = "",
            softwareNumber = "",
            calibrationIds = emptyList(),
            model = "2008 Chevrolet 2012",
            engineInfo = "2010 1.6L",
            detectedProtocol = DiagnosticProtocol.KWP2000
        )
        assertFalse(yearOnlyEval.isConfirmedMatch)
        assertFalse(yearOnlyEval.requiresConfirmation)
    }

    // =====================================================================
    // 2. KWP2000 VS CAN PROTOCOL SEPARATION
    // =====================================================================

    @Test
    fun `OEMFullSystemScanner strictly separates KWP2000, UNKNOWN, and CAN addressing`() = runTest {
        val scanner = OEMFullSystemScanner()

        // Unknown / AUTO protocol must return UNKNOWN (never blindly default to CAN)
        assertEquals(DiagnosticProtocol.UNKNOWN, scanner.detectProtocolEnum("AUTO"))
        assertEquals(DiagnosticProtocol.KWP2000, scanner.detectProtocolEnum("ISO 14230-4 (KWP2000)"))
        assertEquals(DiagnosticProtocol.ISO_15765_4_CAN, scanner.detectProtocolEnum("ISO 15765-4 (CAN 11/500)"))

        // 1. KWP2000 + Sirius D42: must configure KWP session (ATH0/ATST 32), read KWP 0x1A/03/0x18,
        //    and NEVER transmit CAN ATSH 7E0 / ATSH 7DF / ATCRA / UDS 1001 / 22F187 / 19028F
        val kwpLog = mutableListOf<String>()
        val kwpConn = RecordingScriptedConnection(
            sentCommands = kwpLog,
            responses = mapOf(
                "ATH0" to "OK\r>",
                "ATST 32" to "OK\r>",
                "1A80" to "5A 80 53 49 52 49 55 53 20 44 34 32\r>",
                "1A90" to "5A 90 4B 4C 31 53 46 36 39 54 36 37 42 31 32 33 34 35 36\r>",
                "1A9A" to "5A 9A 31 42 53 41 5F 44 34 32\r>",
                "03" to "43 00 00\r>",
                "1800FF00" to "58 00\r>"
            )
        )
        val kwpEngine = Elm327Engine(kwpConn, minCommandGapMs = 0L)
        val d42Profile = ChevroletSiriusD42Profile.toOemManufacturerProfile()
        val kwpResults = scanner.scanAllModules(
            engine = kwpEngine,
            protocolString = "ISO 14230-4 (KWP2000)",
            oemProfile = d42Profile,
            timeoutMs = 500L
        )
        assertTrue(kwpLog.none { it.startsWith("ATSH") || it.startsWith("ATCRA") || it == "ATH1" || it == "1001" || it == "22F187" || it == "19028F" })
        assertTrue(kwpLog.contains("1A80"))
        assertTrue(kwpLog.contains("1800FF00"))
        assertEquals(EcuModuleStatus.FOUND_AND_SCANNED, kwpResults.first { it.moduleType == EcuModuleType.ENGINE }.status)

        // 2. Sirius D42 manually chosen while bus is CAN: must NOT receive CAN ATSH/ATCRA or UDS 1001,
        //    and AutoOEMProfileSelector disables KWP-only OEM sensors with a clear notice
        val selectorOutcome = AutoOEMProfileSelector().selectProfile(
            vehicleProfile = VehicleProfile(),
            detectedProtocol = DiagnosticProtocol.ISO_15765_4_CAN,
            manualOverrideProfileId = ChevroletSiriusD42Profile.PROFILE_ID
        )
        assertNotNull(selectorOutcome.incompatibleNotice)
        assertTrue(selectorOutcome.selectedProfile.oemSensors.isEmpty())

        val d42OnCanLog = mutableListOf<String>()
        val d42OnCanConn = RecordingScriptedConnection(
            sentCommands = d42OnCanLog,
            responses = mapOf("03" to "43 00 00\r>")
        )
        scanner.scanAllModules(
            engine = Elm327Engine(d42OnCanConn, minCommandGapMs = 0L),
            protocolString = "ISO 15765-4 (CAN 11/500)",
            oemProfile = d42Profile,
            timeoutMs = 500L
        )
        assertTrue(d42OnCanLog.none { it.startsWith("ATSH") || it.startsWith("ATCRA") || it == "1001" || it == "1800FF00" })

        // 3. UNKNOWN / AUTO bus must also stay off CAN UDS addressing
        val autoLog = mutableListOf<String>()
        val autoConn = RecordingScriptedConnection(
            sentCommands = autoLog,
            responses = mapOf("03" to "43 00 00\r>")
        )
        scanner.scanAllModules(
            engine = Elm327Engine(autoConn, minCommandGapMs = 0L),
            protocolString = "AUTO",
            oemProfile = d42Profile,
            timeoutMs = 500L
        )
        assertTrue(autoLog.none { it.startsWith("ATSH") || it.startsWith("ATCRA") || it == "1001" })
    }

    // =====================================================================
    // 3. BLUETOOTH CLASSIC STREAM SAFETY (SINGLE READER, MUTEX, CHUNKING, DISCONNECT, RECONNECT)
    // =====================================================================

    @Test
    fun `BluetoothClassicConnection enforces single reader and serializes concurrent commands without interleaving`() = runBlocking {
        val clientOutToDevice = PipedOutputStream()
        val deviceInFromClient = PipedInputStream(clientOutToDevice, 4096)
        val deviceOutToClient = PipedOutputStream()
        val clientInFromDevice = PipedInputStream(deviceOutToClient, 4096)

        val transport = PipeClassicTransport(clientInFromDevice, clientOutToDevice)
        val conn = BluetoothClassicConnection(
            dispatchers = DefaultDispatcherProvider(),
            connectTimeoutMs = 2000L,
            transportFactory = { Result.success(transport) }
        )

        val responderJob = launch(Dispatchers.IO) {
            val lineBuf = ByteArrayOutputStream()
            val tmp = ByteArray(64)
            while (true) {
                val n = runCatching { deviceInFromClient.read(tmp) }.getOrDefault(-1)
                if (n <= 0) break
                for (i in 0 until n) {
                    val b = tmp[i]
                    if (b == '\r'.code.toByte()) {
                        val cmd = lineBuf.toString(Charsets.US_ASCII.name()).trim()
                        lineBuf.reset()
                        val reply = when (cmd) {
                            "010C" -> "41 0C 1A F8\r>"
                            "010D" -> "41 0D 3C\r>"
                            "0105" -> "41 05 7B\r>"
                            else -> "OK\r>"
                        }
                        deviceOutToClient.write(reply.toByteArray(Charsets.US_ASCII))
                        deviceOutToClient.flush()
                    } else {
                        lineBuf.write(b.toInt())
                    }
                }
            }
        }

        try {
            assertTrue(conn.connect().isSuccess)
            delay(40)
            assertEquals(1, conn.activeReaderCount.get())

            val cmds = listOf("010C\r", "010D\r", "0105\r", "010C\r", "010D\r", "0105\r")
            val results = cmds.map { cmd ->
                async(Dispatchers.Default) {
                    conn.executeTransaction(cmd, timeoutMs = 2000L)
                }
            }.awaitAll()

            assertEquals(6, results.size)
            assertTrue(results.all { it.isSuccess })
            assertEquals("41 0C 1A F8\r>", results[0].getOrThrow())
            assertEquals("41 0D 3C\r>", results[1].getOrThrow())
            assertEquals("41 05 7B\r>", results[2].getOrThrow())
            assertEquals("41 0C 1A F8\r>", results[3].getOrThrow())
            assertEquals(1, conn.maxObservedReaders.get())
        } finally {
            conn.disconnect()
            runCatching { deviceInFromClient.close() }
            runCatching { deviceOutToClient.close() }
            responderJob.cancel()
        }
    }

    @Test
    fun `BluetoothClassicConnection assembles partial stream chunks until prompt without dropping pre-buffered next reply`() = runBlocking {
        val clientOutToDevice = PipedOutputStream()
        val deviceInFromClient = PipedInputStream(clientOutToDevice, 4096)
        val deviceOutToClient = PipedOutputStream()
        val clientInFromDevice = PipedInputStream(deviceOutToClient, 4096)

        val transport = PipeClassicTransport(clientInFromDevice, clientOutToDevice)
        val conn = BluetoothClassicConnection(
            dispatchers = DefaultDispatcherProvider(),
            connectTimeoutMs = 2000L,
            transportFactory = { Result.success(transport) }
        )

        try {
            assertTrue(conn.connect().isSuccess)
            val engine = Elm327Engine(conn, minCommandGapMs = 0L)

            val writerJob = launch(Dispatchers.IO) {
                // Consume first command "010C\r"
                val cmd1 = readUntilCr(deviceInFromClient)
                assertEquals("010C", cmd1)

                // Deliver fragmented response across 4 chunks + immediate start of second burst
                deviceOutToClient.write("7E8 04 ".toByteArray(Charsets.US_ASCII))
                deviceOutToClient.flush()
                delay(25)
                deviceOutToClient.write("41 0C ".toByteArray(Charsets.US_ASCII))
                deviceOutToClient.flush()
                delay(25)
                deviceOutToClient.write("1A F8\r".toByteArray(Charsets.US_ASCII))
                deviceOutToClient.flush()
                delay(25)
                deviceOutToClient.write(">".toByteArray(Charsets.US_ASCII))
                deviceOutToClient.flush()

                // Consume second command "010D\r" and reply immediately
                val cmd2 = readUntilCr(deviceInFromClient)
                assertEquals("010D", cmd2)
                deviceOutToClient.write("41 0D 28\r>".toByteArray(Charsets.US_ASCII))
                deviceOutToClient.flush()
            }

            val rpmRes = engine.executeCommand("010C", timeoutMs = 2000L).getOrThrow()
            assertTrue(rpmRes is ElmResponseParseResult.Success)
            val rpmReading = ObdPidDecoder.decode(ObdPidRegistry.RPM, rpmRes)
            assertEquals(1726.0, rpmReading.value!!, 0.01)

            val speedRes = engine.executeCommand("010D", timeoutMs = 2000L).getOrThrow()
            assertTrue(speedRes is ElmResponseParseResult.Success)
            val speedReading = ObdPidDecoder.decode(ObdPidRegistry.SPEED, speedRes)
            assertEquals(40.0, speedReading.value!!, 0.01)

            writerJob.join()
        } finally {
            conn.disconnect()
            runCatching { deviceInFromClient.close() }
            runCatching { deviceOutToClient.close() }
        }
    }

    @Test
    fun `BluetoothClassicConnection aborts cleanly on disconnect mid-command and recovers cleanly on reconnect after timeout`() = runBlocking {
        val generation = AtomicInteger(0)
        val openPipePairs = mutableListOf<Triple<PipedInputStream, PipedOutputStream, PipeClassicTransport>>()

        val conn = BluetoothClassicConnection(
            dispatchers = DefaultDispatcherProvider(),
            connectTimeoutMs = 2000L,
            transportFactory = {
                val gen = generation.incrementAndGet()
                val clientOut = PipedOutputStream()
                val devIn = PipedInputStream(clientOut, 4096)
                val devOut = PipedOutputStream()
                val clientIn = PipedInputStream(devOut, 4096)
                val t = PipeClassicTransport(clientIn, clientOut)
                openPipePairs.add(Triple(devIn, devOut, t))

                if (gen == 2) {
                    // Generation 2: send partial response without '>' -> forces timeout
                    devOut.write("7E8 04 41".toByteArray(Charsets.US_ASCII))
                    devOut.flush()
                } else if (gen == 3) {
                    // Generation 3 (reconnected after timeout): respond cleanly with '>'
                    Thread {
                        val cmd = readUntilCr(devIn)
                        if (cmd == "010C") {
                            devOut.write("41 0C 1A F8\r>".toByteArray(Charsets.US_ASCII))
                            devOut.flush()
                        }
                    }.start()
                }
                Result.success(t)
            }
        )

        try {
            // Part A: Disconnect while command is actively awaiting '>' prompt
            assertTrue(conn.connect().isSuccess)
            val inFlight = async(Dispatchers.Default) {
                conn.executeTransaction("010C\r", timeoutMs = 4000L)
            }
            delay(50)
            conn.disconnect()
            val disconnectRes = inFlight.await()
            assertTrue("Expected failure on disconnect during command", disconnectRes.isFailure)
            assertEquals(0, conn.activeReaderCount.get())

            // Part B: Timeout leaving partial residue, followed by reconnect & clean command
            assertTrue(conn.connect().isSuccess)
            val timeoutRes = conn.executeTransaction("010C\r", timeoutMs = 150L)
            assertTrue(timeoutRes.isFailure)
            assertTrue(timeoutRes.exceptionOrNull() is SocketTimeoutException)

            // Reconnect cleanly: old reader torn down, new single reader started, buffer clean
            assertTrue(conn.connect().isSuccess)
            delay(30)
            assertEquals(1, conn.activeReaderCount.get())
            assertEquals(1, conn.maxObservedReaders.get())

            val engine = Elm327Engine(conn, minCommandGapMs = 0L)
            val recovered = engine.executeCommand("010C", timeoutMs = 2000L).getOrThrow()
            assertTrue(recovered is ElmResponseParseResult.Success)
            assertEquals(1726.0, ObdPidDecoder.decode(ObdPidRegistry.RPM, recovered).value!!, 0.01)
        } finally {
            conn.disconnect()
            openPipePairs.forEach { (i, o, t) ->
                runCatching { i.close() }
                runCatching { o.close() }
                t.close()
            }
        }
    }

    // =====================================================================
    // 4. DISCOVERY INVALID BITMAP & HEALTH REPORT NO_COMMUNICATION
    // =====================================================================

    @Test
    fun `malformed 0120 bitmap response never marks upper PIDs UNSUPPORTED_BY_ECU`() = runTest {
        val conn = RecordingScriptedConnection(
            sentCommands = mutableListOf(),
            responses = mapOf(
                "0100" to "41 00 BE 3E B8 13\r>",
                "0120" to "41 20 AA\r>" // Truncated / invalid bitmap payload (not 4 bytes)
            )
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val result = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(engine, "malformed_0120")

        assertEquals("INVALID_RESPONSE", result.bitmapErrorReason)
        assertEquals(0x21, result.unverifiedRangeStartPid)
        assertEquals(SensorAvailability.INVALID_RESPONSE, result.initialRegistry["012F"]?.availability)
        assertEquals(SensorAvailability.INVALID_RESPONSE, result.initialRegistry["0142"]?.availability)
    }

    @Test
    fun `Health Report classifies zero ECU communication as NO_COMMUNICATION and exports Unavailable instead of 0`() {
        val coordinator = SmartAutoScanCoordinator()
        val failedModules = listOf(
            EcuModuleScanResult(
                moduleType = EcuModuleType.ENGINE,
                txAddress = "7E0",
                rxAddress = "7E8",
                protocol = DiagnosticProtocol.ISO_15765_4_CAN,
                status = EcuModuleStatus.NO_RESPONSE
            ),
            EcuModuleScanResult(
                moduleType = EcuModuleType.ABS_ESP,
                txAddress = "760",
                rxAddress = "768",
                protocol = DiagnosticProtocol.ISO_15765_4_CAN,
                status = EcuModuleStatus.SCAN_FAILED
            )
        )
        val failedSensors = listOf(
            SensorReading(
                pid = ObdPidRegistry.RPM,
                availability = SensorAvailability.TIMEOUT
            )
        )

        val report = coordinator.buildHealthReport(
            vehicleProfile = VehicleProfile(),
            adapterInfo = "ELM327 v1.5",
            moduleResults = failedModules,
            storedDtcs = emptyList(),
            pendingDtcs = emptyList(),
            permanentDtcs = emptyList(),
            checkEngineStatus = CheckEngineStatus(emissionsReadyVerdict = "Unavailable — ECU did not respond to 0101"),
            freezeFrameData = FreezeFrameData(),
            mode06Results = emptyList(),
            sensorSnapshot = failedSensors,
            isDemo = false,
            dtcScanSucceeded = false
        )

        assertEquals(ReportHealthStatus.NO_COMMUNICATION, report.healthStatus)
        assertFalse(report.hasCommunication)
        assertFalse(report.dtcScanSucceeded)

        val csv = ReportExporter.buildHealthReportCsv(report)
        assertTrue(csv.contains("FaultCounts,Stored,Unavailable"))
        assertTrue(csv.contains("FaultCounts,Pending,Unavailable"))
        assertTrue(csv.contains("FaultCounts,Permanent,Unavailable"))
        assertTrue(csv.contains("Sensors,SupportedCount,Unavailable"))
        assertTrue(csv.contains("CheckEngine,MIL Status,Unavailable"))
    }

    private fun readUntilCr(input: InputStream): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1 || b == '\r'.code) break
            out.write(b)
        }
        return out.toString(Charsets.US_ASCII.name()).trim()
    }

    private class PipeClassicTransport(
        override val inputStream: InputStream,
        override val outputStream: OutputStream
    ) : ClassicStreamTransport {
        private val open = AtomicBoolean(true)
        override val isConnected: Boolean
            get() = open.get()

        override fun close() {
            if (open.compareAndSet(true, false)) {
                runCatching { inputStream.close() }
                runCatching { outputStream.close() }
            }
        }
    }

    private class RecordingScriptedConnection(
        private val sentCommands: MutableList<String>,
        private val responses: Map<String, String>
    ) : ObdConnection {
        private var lastCmd = ""
        override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
        override suspend fun connect(): Result<Unit> = Result.success(Unit)
        override suspend fun disconnect() {}
        override fun isConnected(): Boolean = true
        override suspend fun sendCommand(command: String): Result<Unit> {
            val clean = command.trim().uppercase()
            lastCmd = clean
            sentCommands.add(clean)
            return Result.success(Unit)
        }

        override suspend fun readResponse(timeoutMs: Long): Result<String> {
            return Result.success(responses[lastCmd] ?: "NO DATA\r>")
        }
    }
}
