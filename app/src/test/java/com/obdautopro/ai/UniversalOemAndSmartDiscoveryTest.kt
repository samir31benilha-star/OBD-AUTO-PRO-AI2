package com.obdautopro.ai

import com.obdautopro.ai.data.obd.AdapterCapabilityManager
import com.obdautopro.ai.data.obd.AutoOEMProfileSelector
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.data.obd.ObdPidDecoder
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.SmartPIDDiscoveryEngine
import com.obdautopro.ai.data.obd.UniversalVehicleIdentificationEngine
import com.obdautopro.ai.data.obd.VinDecoder
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterTier
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.AutoConnectStatus
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.OemRegion
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.TrustedAdapterRecord
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.services.AdapterDiscoveryPort
import com.obdautopro.ai.services.AutoAdapterConnectionManager
import com.obdautopro.ai.utils.AdapterFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalOemAndSmartDiscoveryTest {

    @Test
    fun `ManufacturerProfileDatabase includes all 36 OEM profiles including Chevrolet Sirius D42 across all 6 regions`() {
        assertEquals(36, ManufacturerProfileDatabase.ALL_PROFILES.size)
        val expectedIds = setOf(
            // American (7)
            "ford", "chevrolet", "gmc", "cadillac", "jeep", "dodge", "chrysler",
            // French (5)
            "peugeot", "citroen", "renault", "dacia", "ds_automobiles",
            // German (6)
            "volkswagen", "audi", "bmw", "mercedes_benz", "opel", "porsche",
            // Japanese (8)
            "toyota", "lexus", "honda", "nissan", "mazda", "subaru", "suzuki", "mitsubishi",
            // Korean (3)
            "hyundai", "kia", "genesis",
            // Other European & Asian (6) + Specific Chevrolet ECU Sirius D42 (EN)
            "volvo", "fiat", "alfa_romeo", "skoda", "seat", "isuzu",
            "CHEVROLET_SIRIUS_D42_EN"
        )
        assertEquals(expectedIds, ManufacturerProfileDatabase.ALL_PROFILES.map { it.id }.toSet())
        assertEquals(6, OemRegion.entries.size)
    }

    @Test
    fun `Elm327Parser handles BUS INIT OK and partial multi-ECU NO DATA accurately`() {
        val busInitOk = Elm327Parser.parseResponse("0100", "BUS INIT: ...OK\r41 00 BE 1F A8 13\r>")
        assertTrue(busInitOk is ElmResponseParseResult.Success)
        assertEquals(listOf("41 00 BE 1F A8 13"), (busInitOk as ElmResponseParseResult.Success).lines)

        // Multi-ECU response where one ECU sends NO DATA while another answers 41 0C 1A F8
        val partialNoData = Elm327Parser.parseResponse("010C", "7E8 04 41 0C 1A F8\r7E9 NO DATA\r>")
        assertTrue(partialNoData is ElmResponseParseResult.Success)
        assertEquals(listOf("7E8 04 41 0C 1A F8"), (partialNoData as ElmResponseParseResult.Success).lines)

        // Pure NO DATA stays ElmError
        val pureNoData = Elm327Parser.parseResponse("0142", "NO DATA\r>")
        assertTrue(pureNoData is ElmResponseParseResult.ElmError)
    }

    @Test
    fun `ObdPidDecoder parses CAN headered bitmaps byte-aligned and distinguishes 8 SensorAvailability states`() {
        // Ensure '4100' inside CAN header + length byte does not misalign or break when multiple ECUs reply
        val lines = listOf(
            "7E8 06 41 00 BE 1F A8 13",
            "7E9 06 41 00 80 00 00 01"
        )
        val decoded = ObdPidDecoder.decodeSupportedPidMaskLines("0100", lines)
        assertTrue(decoded.supportedCodes.contains("0101"))
        assertTrue(decoded.supportedCodes.contains("010C"))
        assertTrue(decoded.supportedCodes.contains("0120"))
        assertEquals("Engine ECU (7E8)", decoded.ecuSourcesByPid["010C"])

        // Multi-ECU 7F01 negative response on one ECU + valid 410C on Engine ECU still succeeds
        val mixedNegAndSuccess = ElmResponseParseResult.Success(
            cleanedPayload = "7E9 03 7F 01 12\n7E8 04 41 0C 1A F8",
            lines = listOf("7E9 03 7F 01 12", "7E8 04 41 0C 1A F8")
        )
        val rpm = ObdPidDecoder.decode(ObdPidRegistry.RPM, mixedNegAndSuccess)
        assertEquals(SensorAvailability.SUPPORTED, rpm.availability)
        assertEquals(1726.0, rpm.value ?: 0.0, 0.1)

        // Error state differentiation
        assertEquals(
            SensorAvailability.TIMEOUT,
            ObdPidDecoder.decode(ObdPidRegistry.RPM, ElmResponseParseResult.ElmError("TIMEOUT", "timeout")).availability
        )
        assertEquals(
            SensorAvailability.ADAPTER_ERROR,
            ObdPidDecoder.decode(ObdPidRegistry.RPM, ElmResponseParseResult.ElmError("CAN ERROR", "CAN ERROR")).availability
        )
        assertEquals(
            SensorAvailability.NO_RESPONSE,
            ObdPidDecoder.decode(ObdPidRegistry.RPM, ElmResponseParseResult.ElmError("NO DATA", "NO DATA")).availability
        )
        assertEquals(
            SensorAvailability.UNSUPPORTED_BY_ECU,
            ObdPidDecoder.decode(ObdPidRegistry.RPM, ElmResponseParseResult.Success("7E8 03 7F 01 12", listOf("7E8 03 7F 01 12"))).availability
        )
    }

    @Test
    fun `SmartPIDDiscoveryEngine runs Layer A standard bitmaps and Layer B matched OEM UDS DIDs`() = runTest {
        val fordProfile = ManufacturerProfileDatabase.findById("ford")!!
        val responses = mutableMapOf(
            "0100" to "4100BE1FA811\r>",
            "0120" to "412000000000\r>",
            "ATH1" to "OK\r>",
            "ATH0" to "OK\r>",
            "ATSH 7E0" to "OK\r>",
            "ATSH 7E1" to "OK\r>",
            "ATSH 760" to "OK\r>",
            "ATSH 726" to "OK\r>",
            "ATCRA 7E8" to "OK\r>",
            "ATCRA 7E9" to "OK\r>",
            "ATCRA 768" to "OK\r>",
            "ATCRA 72E" to "OK\r>",
            "ATSH 7DF" to "OK\r>",
            "ATCR" to "OK\r>"
        )
        // Respond to Ford Transmission ATF DID (221E1C -> 62 1E 1C 05 14 -> (1300 * 0.1) - 40 = 90.0°C)
        fordProfile.oemSensors.forEach { def ->
            val cmd = "${def.requestService}${def.pidOrDid}".uppercase()
            responses[cmd] = when (def.pidOrDid.uppercase()) {
                "1E1C" -> "7E9 05 62 1E 1C 05 14\r>"
                else -> "7E8 03 7F 22 31\r>" // Request out of range -> UNSUPPORTED_BY_ECU
            }
        }

        val fake = FakeElmObdConnection(responses)
        fake.connect()
        val engine = Elm327Engine(fake, minCommandGapMs = 0L)
        val discovery = SmartPIDDiscoveryEngine()

        val layerA = discovery.discoverLayerAStandardPids(engine, sessionKey = "ford_test")
        assertTrue(layerA.supportedMode01Codes.contains("010C"))
        assertFalse(layerA.supportedMode01Codes.contains("0142"))

        val layerB = discovery.discoverLayerBOemSensors(
            engine = engine,
            oemProfile = fordProfile,
            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
            adapterCapabilities = null,
            baseResult = layerA
        )
        val atfPid = fordProfile.oemSensors.first { it.pidOrDid == "1E1C" }.toObdPid()
        val atfReading = layerB.initialRegistry[atfPid.code]
        assertNotNull(atfReading)
        assertEquals(SensorAvailability.SUPPORTED, atfReading?.availability)
        assertEquals(90.0, atfReading?.value ?: 0.0, 0.1)

        // Unsupported OEM DID must never fake 0.0
        val sootPid = fordProfile.oemSensors.first { it.pidOrDid != "1E1C" }.toObdPid()
        val sootReading = layerB.initialRegistry[sootPid.code]
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, sootReading?.availability)
        assertNull(sootReading?.value)
    }

    @Test
    fun `UniversalVehicleIdentificationEngine falls back to UDS 22 F190 VIN and AutoOEMProfileSelector enforces ISO 9141-2 guard`() = runTest {
        // Peugeot VIN: VF3... (17 chars)
        val peugeotVin = "VF3LCBHZHFS123456"
        val vinBytesHex = peugeotVin.toByteArray(Charsets.US_ASCII).joinToString(" ") { String.format("%02X", it) }
        val udsVinFrame = "7E8 10 14 62 F1 90 $vinBytesHex"

        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf(
                "0900" to "NO DATA\r>",
                "0902" to "NO DATA\r>",
                "22F190" to "$udsVinFrame\r>",
                "0904" to "NO DATA\r>",
                "090A" to "NO DATA\r>",
                "22F18C" to "7E8 09 62 F1 8C 42 4F 53 43 48 31\r>"
            )
        )
        fake.connect()
        val engine = Elm327Engine(fake, minCommandGapMs = 0L)
        val idEngine = UniversalVehicleIdentificationEngine()

        val result = idEngine.identifyVehicle(
            engine = engine,
            protocolName = "ISO 15765-4 (CAN 11/500)",
            supportedMode01Pids = setOf("010C"),
            existingProfile = VehicleProfile()
        )

        assertEquals(peugeotVin, result.profile.vin)
        assertEquals("Peugeot", result.profile.manufacturer)
        assertEquals("peugeot", result.profile.matchedOemProfileId)
        assertEquals(IdentificationConfidence.CONFIRMED, result.profile.confidence)
        assertFalse(result.requiresManualVehicleInput)

        // Check AutoOEMProfileSelector matches Peugeot cleanly on CAN, and disables CAN-only UDS DIDs on ISO 9141-2
        val selector = AutoOEMProfileSelector()
        val canOutcome = selector.selectProfile(result.profile, DiagnosticProtocol.ISO_15765_4_CAN)
        assertEquals("peugeot", canOutcome.selectedProfile.id)
        assertTrue(canOutcome.selectedProfile.oemSensors.isNotEmpty())
        assertNull(canOutcome.incompatibleNotice)

        val fordProfile = VehicleProfile(vin = "1FA6P8CF5H5123456", manufacturer = "Ford", make = "Ford", confidence = IdentificationConfidence.CONFIRMED)
        val legacyOutcome = selector.selectProfile(fordProfile, DiagnosticProtocol.ISO_9141_2)
        assertEquals("ford", legacyOutcome.selectedProfile.id)
        assertTrue(legacyOutcome.selectedProfile.oemSensors.isEmpty())
        assertNotNull(legacyOutcome.incompatibleNotice)
    }

    @Test
    fun `AdapterCapabilityManager differentiates Genuine STN from Limited ELM327 Clone`() = runTest {
        val stnFake = FakeElmObdConnection(
            mapOf(
                "ATH1" to "OK\r>",
                "ATSH 7E0" to "OK\r>",
                "ATCRA 7E8" to "OK\r>",
                "ATST 32" to "OK\r>",
                "ATSP0" to "OK\r>",
                "ATSH 7DF" to "OK\r>",
                "ATCR" to "OK\r>",
                "ATH0" to "OK\r>"
            )
        )
        stnFake.connect()
        val capMgr = AdapterCapabilityManager()
        val stnCaps = capMgr.detectCapabilities(
            engine = Elm327Engine(stnFake, minCommandGapMs = 0L),
            adapterName = "OBDLink MX+",
            firmwareVersion = "STN2255 v4.2",
            adapterType = AdapterType.BLUETOOTH_CLASSIC
        )
        assertEquals(AdapterTier.GENUINE_STN_ELM, stnCaps.tier)
        assertTrue(stnCaps.canRunUniversalOemDiagnostics)
        assertTrue(stnCaps.supportsMultiEcuAddressing)

        val cloneFake = FakeElmObdConnection(
            mapOf(
                "ATH1" to "OK\r>",
                "ATSH 7E0" to "?\r>",
                "ATCRA 7E8" to "?\r>",
                "ATST 32" to "?\r>",
                "ATSP0" to "OK\r>",
                "ATSH 7DF" to "OK\r>",
                "ATCR" to "OK\r>",
                "ATH0" to "OK\r>"
            )
        )
        cloneFake.connect()
        val cloneCaps = capMgr.detectCapabilities(
            engine = Elm327Engine(cloneFake, minCommandGapMs = 0L),
            adapterName = "OBDII v2.1",
            firmwareVersion = "ELM327 v2.1",
            adapterType = AdapterType.BLUETOOTH_CLASSIC
        )
        assertEquals(AdapterTier.CLONE_ELM_LIMITED, cloneCaps.tier)
        assertFalse(cloneCaps.canRunUniversalOemDiagnostics)
        assertTrue(cloneCaps.warnings.isNotEmpty())
    }

    @Test
    fun `AdapterFilter rejects arbitrary Bluetooth peripherals and AutoAdapterConnectionManager respects priority`() = runTest {
        val airpods = AdapterDevice("1", "AirPods Pro", "AA:BB:CC:DD:EE:01", AdapterType.BLUETOOTH_CLASSIC, isPaired = true)
        val galaxyWatch = AdapterDevice("2", "Galaxy Watch 6", "AA:BB:CC:DD:EE:02", AdapterType.BLUETOOTH_LE)
        val veepeak = AdapterDevice("3", "Veepeak OBDCheck BLE+", "AA:BB:CC:DD:EE:03", AdapterType.BLUETOOTH_LE)
        val obdLink = AdapterDevice("4", "OBDLink LX", "AA:BB:CC:DD:EE:04", AdapterType.BLUETOOTH_CLASSIC, isPaired = true)

        val vlinker = AdapterDevice("5", "Vgate vLinker MC", "AA:BB:CC:DD:EE:05", AdapterType.BLUETOOTH_LE)

        assertFalse(AdapterFilter.isCompatibleObdAdapter(airpods))
        assertFalse(AdapterFilter.isCompatibleObdAdapter(galaxyWatch))
        assertTrue(AdapterFilter.isCompatibleObdAdapter(veepeak))
        assertTrue(AdapterFilter.isCompatibleObdAdapter(obdLink))

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var connectedTo: AdapterDevice? = null
        var scanStopped = false
        var connState: ConnectionState = ConnectionState.Disconnected
        var pairedClassic = listOf(airpods, obdLink)
        var bleScanList = listOf(galaxyWatch, veepeak)

        val port = object : AdapterDiscoveryPort {
            override fun hasBluetoothPermissionsAndEnabled(): Boolean = true
            override fun getPairedClassicDevices(): List<AdapterDevice> = pairedClassic
            override suspend fun scanCompatibleBleAdapters(durationMs: Long): List<AdapterDevice> = bleScanList
            override fun stopScanning() { scanStopped = true }
            override suspend fun isWifiAdapterReachable(config: WifiConfig): Boolean = false
        }

        val autoMgr = AutoAdapterConnectionManager(
            scope = scope,
            discoveryPort = port,
            isAlreadyConnected = { connState is ConnectionState.Connected },
            onConnectAdapter = { connectedTo = it },
            onSaveTrustedAdapter = {},
            onClearTrustedAdapter = {},
            currentConnectionState = { connState },
            isDemoMode = { false }
        )

        // Priority 1: Trusted BLE adapter overrides paired bonded Classic list
        autoMgr.updatePreferences(
            trustedAdapter = TrustedAdapterRecord("3", veepeak.name, veepeak.address, AdapterType.BLUETOOTH_LE, 100L),
            autoReconnect = true,
            wifiConfig = WifiConfig()
        )
        autoMgr.attemptAutoConnect(forceEvenIfManualOverride = true)
        assertEquals(veepeak.address, connectedTo?.address)

        // Priority 2: With no trusted adapter, single bonded compatible Classic adapter is selected
        autoMgr.updatePreferences(trustedAdapter = null, autoReconnect = true, wifiConfig = WifiConfig())
        autoMgr.attemptAutoConnect(forceEvenIfManualOverride = true)
        assertEquals(obdLink.address, connectedTo?.address)

        // When multiple unknown compatible BLE adapters exist and no trusted/bonded device is chosen, ask user once
        pairedClassic = listOf(airpods)
        bleScanList = listOf(galaxyWatch, veepeak, vlinker)
        autoMgr.attemptAutoConnect(forceEvenIfManualOverride = true)
        assertEquals(AutoConnectStatus.AWAITING_USER_CHOICE, autoMgr.state.value.status)
        assertEquals(2, autoMgr.state.value.candidateDevices.size)

        // When already connected, stop scanning immediately
        connState = ConnectionState.Connected(veepeak.name, AdapterType.BLUETOOTH_LE)
        autoMgr.attemptAutoConnect(forceEvenIfManualOverride = true)
        assertTrue(scanStopped)
        assertEquals(AutoConnectStatus.CONNECTED, autoMgr.state.value.status)

        scope.cancel()
    }
}
