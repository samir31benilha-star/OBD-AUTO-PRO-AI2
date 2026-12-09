package com.obdautopro.ai

import com.obdautopro.ai.data.obd.AutoOEMProfileSelector
import com.obdautopro.ai.data.obd.ChevroletSiriusD42Profile
import com.obdautopro.ai.data.obd.D42SignalCategory
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.IsoTpAssembler
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.data.obd.ObdPidDecoder
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.SmartPIDDiscoveryEngine
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.AdapterTier
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.VehicleProfile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class ParserRootCauseAndD42Test {

    // =====================================================================
    // TASK 3: MANDATORY UNIT TESTS A - J
    // =====================================================================

    @Test
    fun `TEST A - Engine RPM 010C decodes 41 0C 1A F8 to 1726 RPM`() {
        val parsed = Elm327Parser.parseResponse("010C", "41 0C 1A F8\r>")
        assertTrue(parsed is ElmResponseParseResult.Success)
        val reading = ObdPidDecoder.decode(ObdPidRegistry.RPM, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertNotNull(reading.value)
        assertEquals(1726.0, reading.value!!, 0.01)
    }

    @Test
    fun `TEST B - Vehicle Speed 010D decodes 41 0D 28 to 40 kmh`() {
        val parsed = Elm327Parser.parseResponse("010D", "41 0D 28\r>")
        assertTrue(parsed is ElmResponseParseResult.Success)
        val reading = ObdPidDecoder.decode(ObdPidRegistry.SPEED, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(40.0, reading.value!!, 0.01)
    }

    @Test
    fun `TEST C - Coolant Temp 0105 decodes 41 05 7B to 83 C`() {
        val parsed = Elm327Parser.parseResponse("0105", "41 05 7B\r>")
        assertTrue(parsed is ElmResponseParseResult.Success)
        val reading = ObdPidDecoder.decode(ObdPidRegistry.COOLANT_TEMP, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(83.0, reading.value!!, 0.01)
    }

    @Test
    fun `TEST D - PID Bitmap 0100 decodes 41 00 BE 3E B8 13 with exact MSB-first bit ordering`() {
        val parsed = Elm327Parser.parseResponse("0100", "41 00 BE 3E B8 13\r>") as ElmResponseParseResult.Success
        val mask = ObdPidDecoder.decodeSupportedPidMaskLines("0100", parsed.lines)
        val expected = setOf(
            "0101", "0103", "0104", "0105", "0106", "0107",
            "010B", "010C", "010D", "010E", "010F",
            "0111", "0113", "0114", "0115",
            "011C", "011F", "0120"
        )
        assertEquals(expected, mask.supportedCodes)
    }

    @Test
    fun `TEST E - NO DATA on 0120 does not classify upper PIDs as UNSUPPORTED_BY_ECU`() = runTest {
        val script = linkedMapOf(
            "0100" to "41 00 BE 3E B8 13\r>",
            "0120" to "NO DATA\r>"
        )
        val conn = ScriptedObdConnection(script)
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val discovery = SmartPIDDiscoveryEngine()

        val result = discovery.discoverLayerAStandardPids(engine, "test_no_data_0120")

        // PIDs verified absent in 0101..0120 bitmap (e.g. 010A Fuel Pressure) remain UNSUPPORTED_BY_ECU
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, result.initialRegistry["010A"]?.availability)
        // Upper PIDs >= 0121 (e.g. 012F Fuel Tank Level, 0142 Control Module Voltage) MUST NOT be UNSUPPORTED_BY_ECU
        assertEquals(SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION, result.initialRegistry["012F"]?.availability)
        assertEquals(SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION, result.initialRegistry["0142"]?.availability)
        assertEquals(0x21, result.unverifiedRangeStartPid)

        // Single PID NO DATA verification also returns NO_RESPONSE, never UNSUPPORTED_BY_ECU
        val singleVerify = ObdPidDecoder.decode(
            ObdPidRegistry.FUEL_LEVEL,
            Elm327Parser.parseResponse("012F", "NO DATA\r>")
        )
        assertEquals(SensorAvailability.NO_RESPONSE, singleVerify.availability)
    }

    @Test
    fun `TEST F - Command echo and guillemets are stripped before decoding`() {
        val raw = "010C\n41 0C 1A F8\n\n\u00AB\u00BB"
        val parsed = Elm327Parser.parseResponse("010C", raw)
        assertTrue(parsed is ElmResponseParseResult.Success)
        val success = parsed as ElmResponseParseResult.Success
        assertEquals(listOf("41 0C 1A F8"), success.lines)
        val reading = ObdPidDecoder.decode(ObdPidRegistry.RPM, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(1726.0, reading.value!!, 0.01)
    }

    @Test
    fun `TEST G - CAN 11-bit header 7E8 04 41 0C 1A F8 decodes cleanly and preserves ECU address`() {
        val parsed = Elm327Parser.parseResponse("010C", "7E8 04 41 0C 1A F8\r>")
        assertTrue(parsed is ElmResponseParseResult.Success)
        val reading = ObdPidDecoder.decode(ObdPidRegistry.RPM, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals("Engine ECU (7E8)", reading.ecuSource)
        assertEquals(1726.0, reading.value!!, 0.01)
        assertEquals(1726.0, reading.ecuResponses["7E8"]!!, 0.01)
    }

    @Test
    fun `TEST H - Multi-ECU response 7E8 and 7E9 are separated and never merged`() {
        val raw = "7E8 04 41 0C 1A F8\r7E9 04 41 0C 13 88\r>"
        val parsed = Elm327Parser.parseResponse("010C", raw)
        assertTrue(parsed is ElmResponseParseResult.Success)

        val combined = ObdPidDecoder.decode(ObdPidRegistry.RPM, parsed)
        assertEquals(SensorAvailability.SUPPORTED, combined.availability)
        assertEquals(2, combined.ecuResponses.size)
        assertEquals(1726.0, combined.ecuResponses["7E8"]!!, 0.01)
        assertEquals(1250.0, combined.ecuResponses["7E9"]!!, 0.01)

        val perEcu = ObdPidDecoder.decodePerEcu(ObdPidRegistry.RPM, parsed)
        assertEquals(2, perEcu.size)
        assertEquals("Engine ECU (7E8)", perEcu[0].ecuSource)
        assertEquals(1726.0, perEcu[0].value!!, 0.01)
        assertEquals("Transmission ECU (7E9)", perEcu[1].ecuSource)
        assertEquals(1250.0, perEcu[1].value!!, 0.01)
    }

    @Test
    fun `TEST I - Invalid response length 41 0C 1A is classified as INVALID_RESPONSE`() {
        val parsed = Elm327Parser.parseResponse("010C", "41 0C 1A\r>")
        assertTrue(parsed is ElmResponseParseResult.Success)
        val reading = ObdPidDecoder.decode(ObdPidRegistry.RPM, parsed)
        assertEquals(SensorAvailability.INVALID_RESPONSE, reading.availability)
        assertNull(reading.value)
    }

    @Test
    fun `TEST J - Timeout is classified as TIMEOUT and never as UNSUPPORTED_BY_ECU`() = runTest {
        val timeoutConn = object : ObdConnection {
            override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
            override suspend fun connect(): Result<Unit> = Result.success(Unit)
            override suspend fun disconnect() {}
            override fun isConnected(): Boolean = true
            override suspend fun sendCommand(command: String): Result<Unit> = Result.success(Unit)
            override suspend fun readResponse(timeoutMs: Long): Result<String> =
                Result.failure(SocketTimeoutException("Timed out waiting for '>' prompt"))
        }
        val engine = Elm327Engine(timeoutConn, minCommandGapMs = 0L)
        val parsed = engine.executeCommandParsed("010C", timeoutMs = 1500L)
        assertTrue(parsed is ElmResponseParseResult.Timeout)

        val reading = ObdPidDecoder.decode(ObdPidRegistry.RPM, parsed)
        assertEquals(SensorAvailability.TIMEOUT, reading.availability)
        assertNull(reading.value)

        // Discovery engine timeout handling: must classify as TIMEOUT, never UNSUPPORTED_BY_ECU
        val engineTimeoutDiscovery = SmartPIDDiscoveryEngine().discoverLayerAStandardPids(engine, "timeout_session")
        assertEquals(SensorAvailability.TIMEOUT, engineTimeoutDiscovery.initialRegistry["010C"]?.availability)
        assertEquals(SensorAvailability.TIMEOUT, engineTimeoutDiscovery.initialRegistry["0142"]?.availability)
    }

    // =====================================================================
    // INDEPENDENT ISO-TP MULTI-FRAME & FRAME INTEGRITY TESTS
    // =====================================================================

    @Test
    fun `ISO-TP preserves stream order across modulo-16 wrap for 16 consecutive frames`() {
        // Total length 0x076 = 118 bytes: 6 bytes in FF + 16 * 7 = 112 bytes in 16 CFs (seq 1..F, 0, 1)
        // Encode consecutive byte indices 0..114 after header (49 04 01) so ANY re-sorting bug is caught immediately.
        val lines = mutableListOf("7E8 10 76 49 04 01 00 01 02") // FF: 49 04 01 + bytes 0, 1, 2
        var nextByte = 3
        for (i in 1..16) {
            val seq = i and 0x0F
            val prefix = "7E8 2${seq.toString(16).uppercase()}"
            val bytes = (0 until 7).map {
                val b = nextByte and 0xFF
                nextByte++
                "%02X".format(b)
            }.joinToString(" ")
            lines.add("$prefix $bytes")
        }

        val frames = IsoTpAssembler.assemble(lines)
        assertEquals(1, frames.size)
        val assembled = frames.first()
        assertTrue(assembled.isComplete)
        assertEquals(0x76, assembled.dataBytes.size)
        // Payload bytes after "49 04 01" must strictly be 0, 1, 2, ..., 114 without CF 0x20/0x21 jumping ahead!
        val payload = assembled.dataBytes.drop(3)
        assertEquals((0 until 115).toList(), payload)
    }

    @Test
    fun `ISO-TP ignores Flow Control 0x3N frames and supports ATH1 indexed multiline`() {
        val raw = """
            7E0 30 00 00
            7E8 10 14 49 02 01 4B 4C 31
            7E8 30 00 0A
            7E8 21 53 46 36 39 54 36 37
            7E8 22 42 31 32 33 34 35 36
        """.trimIndent()
        val parsed = Elm327Parser.parseResponse("0902", raw) as ElmResponseParseResult.Success
        val frames = IsoTpAssembler.assemble(parsed.lines)
        assertEquals(1, frames.size)
        val frame = frames.first()
        assertTrue(frame.isComplete)
        assertEquals(20, frame.dataBytes.size)
        val ascii = IsoTpAssembler.extractAscii(frame.dataBytes, 3)
        assertEquals("KL1SF69T67B123456", ascii)

        // Test ATH1 ELM327 indexed multiline format ("7E8 014", "7E8 0: ...", "7E8 1: ...", "7E8 2: ...")
        val indexedLines = listOf(
            "7E8 014",
            "7E8 0: 49 02 01 4B 4C 31",
            "7E8 1: 53 46 36 39 54 36 37",
            "7E8 2: 42 31 32 33 34 35 36"
        )
        val indexedFrames = IsoTpAssembler.assemble(indexedLines)
        assertEquals(1, indexedFrames.size)
        assertTrue(indexedFrames.first().isComplete)
        assertEquals("KL1SF69T67B123456", IsoTpAssembler.extractAscii(indexedFrames.first().dataBytes, 3))
    }

    @Test
    fun `ISO-TP marks truncated SF and incomplete MF as incomplete and decoder rejects them`() {
        // SF claims 4 bytes (04), only 3 payload bytes follow (41 05 7B) -> truncated!
        val truncatedSf = Elm327Parser.parseResponse("0105", "7E8 04 41 05 7B\r>") as ElmResponseParseResult.Success
        val sfFrames = IsoTpAssembler.assemble(truncatedSf.lines)
        assertFalse(sfFrames.first().isComplete)
        val sfReading = ObdPidDecoder.decode(ObdPidRegistry.COOLANT_TEMP, truncatedSf)
        assertEquals(SensorAvailability.INVALID_RESPONSE, sfReading.availability)

        // Multi-frame missing CF 22
        val incompleteMf = listOf(
            "7E8 10 14 49 02 01 4B 4C 31",
            "7E8 21 53 46 36 39 54 36 37"
        )
        val mfFrames = IsoTpAssembler.assemble(incompleteMf)
        assertFalse(mfFrames.first().isComplete)
    }

    // =====================================================================
    // TASKS 4, 5, 6, 7: CHEVROLET SIRIUS D42 (EN) & AUTO PROFILE SELECTION
    // =====================================================================

    @Test
    fun `Chevrolet Sirius D42 profile defines 56 signals across 6 categories and marks unverified OEM PIDs as DEFINITION REQUIRED`() {
        assertEquals("CHEVROLET_SIRIUS_D42_EN", ChevroletSiriusD42Profile.PROFILE_ID)
        assertEquals("Chevrolet ECU Sirius D42 (EN)", ChevroletSiriusD42Profile.DISPLAY_NAME)
        assertEquals(56, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.size)

        // Verify all 6 requested categories exist
        assertEquals(6, D42SignalCategory.entries.size)
        assertEquals(18, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.count { it.d42Category == D42SignalCategory.ENGINE })
        assertEquals(10, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.count { it.d42Category == D42SignalCategory.AIR })
        assertEquals(10, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.count { it.d42Category == D42SignalCategory.FUEL })
        assertEquals(6, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.count { it.d42Category == D42SignalCategory.CHASSIS })
        assertEquals(6, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.count { it.d42Category == D42SignalCategory.TRANSMISSION })
        assertEquals(6, ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.count { it.d42Category == D42SignalCategory.THERMAL })

        // Verify all 18 specifically required signals exist in the catalog
        val names = ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.map { it.signalName }.toSet()
        listOf(
            "Engine RPM",
            "Engine Coolant Temperature",
            "Intake Air Temperature",
            "Intake Manifold Absolute Pressure",
            "Throttle Position (Absolute)",
            "Timing Advance",
            "Injector Pulse Width Bank 1",
            "Short Term Fuel Trim (Bank 1)",
            "Long Term Fuel Trim (Bank 1)",
            "Oxygen Sensor B1S1 Voltage (D42 Raw)",
            "Oxygen Sensor B1S2 Voltage (D42 Raw)",
            "Control Module / Battery Voltage",
            "Idle Air Control Stepper Position",
            "Vehicle Speed Sensor",
            "Calculated Engine Load",
            "Knock Control Ignition Retard",
            "A/C Evaporator Request Switch",
            "Cooling Fan High-Speed Status"
        ).forEach { expectedName ->
            assertTrue("Missing D42 signal: $expectedName", names.contains(expectedName))
        }

        // Unverified internal KWP local PIDs MUST carry DEFINITION REQUIRED and never have invented conversions
        val iac = ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.first { it.signalName == "Idle Air Control Stepper Position" }
        val inj = ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.first { it.signalName == "Injector Pulse Width Bank 1" }
        val fan = ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS.first { it.signalName == "Cooling Fan High-Speed Status" }
        assertFalse(iac.isDefinitionVerified)
        assertFalse(inj.isDefinitionVerified)
        assertFalse(fan.isDefinitionVerified)
        assertEquals("DEFINITION REQUIRED", iac.verificationStatusLabel)
    }

    @Test
    fun `SmartPIDDiscoveryEngine never transmits unverified DEFINITION REQUIRED commands for Sirius D42`() = runTest {
        val sentCommands = mutableListOf<String>()
        val conn = object : ObdConnection {
            override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
            override suspend fun connect(): Result<Unit> = Result.success(Unit)
            override suspend fun disconnect() {}
            override fun isConnected(): Boolean = true
            override suspend fun sendCommand(command: String): Result<Unit> {
                sentCommands.add(command.trim())
                return Result.success(Unit)
            }
            override suspend fun readResponse(timeoutMs: Long): Result<String> =
                Result.success("41 00 BE 3E B8 13\r>")
        }
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val discovery = SmartPIDDiscoveryEngine()
        val base = discovery.discoverLayerAStandardPids(engine, "d42_safe", "41 00 BE 3E B8 13\r>")
        sentCommands.clear()

        val d42Oem = ChevroletSiriusD42Profile.toOemManufacturerProfile()
        val full = discovery.discoverLayerBOemSensors(
            engine = engine,
            oemProfile = d42Oem,
            protocol = DiagnosticProtocol.KWP2000,
            adapterCapabilities = AdapterCapabilities(
                adapterName = "OBDLink MX+",
                firmwareVersion = "STN2255",
                adapterType = AdapterType.BLUETOOTH_CLASSIC,
                tier = AdapterTier.GENUINE_STN_ELM,
                supportsExtendedCan = true,
                supportsMultiEcuAddressing = true,
                supportsIsoTp = true,
                supportsHighSpeedPolling = true,
                supportsAtSp0 = true,
                supportsAtSt = true,
                canRunUniversalOemDiagnostics = true
            ),
            baseResult = base
        )

        // ZERO commands must be sent for unverified DEFINITION REQUIRED signals!
        assertTrue("Expected zero speculative KWP/UDS commands, sent: $sentCommands", sentCommands.isEmpty())

        // Unverified D42 signals are registered explicitly as DEFINITION_REQUIRED
        val unverifiedEntries = full.initialRegistry.values.filter { it.availability == SensorAvailability.DEFINITION_REQUIRED }
        assertTrue(unverifiedEntries.isNotEmpty())
        assertTrue(unverifiedEntries.all { it.discoveryMethod == "DEFINITION REQUIRED" })
        // Verified Mode 01 Sirius D42 signals (e.g., 010C RPM) remain active from Layer A bitmap
        assertTrue(full.discoveredOemSensors.any { it.requestService == "01" && it.pidOrDid == "0C" })
    }

    @Test
    fun `AutoOEMProfileSelector enforces multi-factor Sirius D42 matching and never auto-selects from Chevrolet brand alone`() {
        val selector = AutoOEMProfileSelector()

        // 1. Chevrolet brand alone (e.g. CAN Chevrolet) -> Generic Chevrolet, NEVER Sirius D42
        val brandOnly = VehicleProfile(
            vin = "1G1ZT51826F100001", // US Chevrolet Malibu (CAN)
            make = "Chevrolet",
            manufacturer = "Chevrolet"
        )
        val brandOnlyOutcome = selector.selectProfile(brandOnly, DiagnosticProtocol.ISO_15765_4_CAN)
        assertEquals("chevrolet", brandOnlyOutcome.selectedProfile.id)
        assertFalse(brandOnlyOutcome.selectedProfile.id == ChevroletSiriusD42Profile.PROFILE_ID)

        // 2. KL1 Daewoo/Chevrolet VIN alone without ECU ID/HW/SW -> NEVER auto-selects Sirius D42!
        val kl1Alone = VehicleProfile(
            vin = "KL1SF69T67B123456",
            make = "Chevrolet",
            manufacturer = "Chevrolet"
        )
        val kl1AloneOutcome = selector.selectProfile(kl1Alone, DiagnosticProtocol.ISO_15765_4_CAN)
        assertFalse(kl1AloneOutcome.selectedProfile.id == ChevroletSiriusD42Profile.PROFILE_ID)

        // 3. Uncertain Chevrolet Aveo/Lacetti on KWP2000 without ECU HW/SW ID -> asks user confirmation!
        val uncertainLacetti = VehicleProfile(
            vin = "KL1SF69T67B123456",
            make = "Chevrolet",
            manufacturer = "Chevrolet",
            model = "Lacetti",
            makeModelYear = "2008 Chevrolet Lacetti 1.6"
        )
        val uncertainOutcome = selector.selectProfile(uncertainLacetti, DiagnosticProtocol.KWP2000)
        assertFalse(uncertainOutcome.selectedProfile.id == ChevroletSiriusD42Profile.PROFILE_ID)
        assertTrue(uncertainOutcome.requiresManualConfirmation)
        assertEquals(ChevroletSiriusD42Profile.PROFILE_ID, uncertainOutcome.confirmationCandidateProfileId)

        // 4. Multi-factor confirmed Sirius D42 (ECU ID + HW/SW + Calibration/VIN) -> auto-selects CHEVROLET_SIRIUS_D42_EN
        val confirmedD42 = VehicleProfile(
            vin = "KL1SF69T67B123456",
            make = "Chevrolet",
            manufacturer = "Chevrolet",
            model = "Lacetti",
            ecuName = "SIEMENS VDO SIRIUS D42",
            hardwareNumber = "96417811",
            softwareNumber = "1BSA_CA42",
            calibrationIds = listOf("3BSN_D42")
        )
        val confirmedOutcome = selector.selectProfile(confirmedD42, DiagnosticProtocol.KWP2000)
        assertEquals(ChevroletSiriusD42Profile.PROFILE_ID, confirmedOutcome.selectedProfile.id)
        assertEquals(IdentificationConfidence.CONFIRMED, confirmedOutcome.confidence)
        assertFalse(confirmedOutcome.requiresManualConfirmation)

        // 5. Manual selection always allows choosing Chevrolet ECU Sirius D42 (EN)
        val manualOutcome = selector.selectProfile(
            vehicleProfile = VehicleProfile(),
            detectedProtocol = DiagnosticProtocol.KWP2000,
            manualOverrideProfileId = ChevroletSiriusD42Profile.PROFILE_ID
        )
        assertEquals(ChevroletSiriusD42Profile.PROFILE_ID, manualOutcome.selectedProfile.id)
        assertTrue(manualOutcome.isManualOverride)
        assertNull(manualOutcome.incompatibleNotice)
    }

    @Test
    fun `Sirius D42 read-only KWP2000 0x1A ECU ID and 0x18 DTC decoder work cleanly`() = runTest {
        val conn = ScriptedObdConnection(
            mapOf(
                "1A80" to "5A 80 53 49 52 49 55 53 20 44 34 32\r>", // "SIRIUS D42"
                "1A90" to "5A 90 4B 4C 31 53 46 36 39 54 36 37 42 31 32 33 34 35 36\r>", // "KL1SF69T67B123456"
                "1A9A" to "5A 9A 31 42 53 41 5F 44 34 32\r>" // "1BSA_D42"
            )
        )
        val engine = Elm327Engine(conn, minCommandGapMs = 0L)
        val ecuId = ChevroletSiriusD42Profile.readKwpEcuIdentification(engine)
        assertEquals("SIRIUS D42", ecuId.ecuSystemName)
        assertEquals("KL1SF69T67B123456", ecuId.vin)
        assertEquals("1BSA_D42", ecuId.calibrationId)

        // Decode KWP2000 service 0x18 (58 <count=2> P0108 + P0341)
        val dtcs = ChevroletSiriusD42Profile.decodeKwp18Dtcs(
            listOf("58 02 01 08 60 03 41 60")
        )
        assertEquals(2, dtcs.size)
        assertEquals("P0108", dtcs[0].code)
        assertEquals("P0341", dtcs[1].code)
        assertEquals(DtcStatusType.STORED, dtcs[0].statusType)
        assertTrue(dtcs[0].info.description.contains("MAP", ignoreCase = true))
    }

    private class ScriptedObdConnection(
        private val responses: Map<String, String>
    ) : ObdConnection {
        private var lastCommand = ""
        override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
        override suspend fun connect(): Result<Unit> = Result.success(Unit)
        override suspend fun disconnect() {}
        override fun isConnected(): Boolean = true
        override suspend fun sendCommand(command: String): Result<Unit> {
            lastCommand = command.trim().uppercase()
            return Result.success(Unit)
        }
        override suspend fun readResponse(timeoutMs: Long): Result<String> {
            return Result.success(responses[lastCommand] ?: "NO DATA\r>")
        }
    }
}
