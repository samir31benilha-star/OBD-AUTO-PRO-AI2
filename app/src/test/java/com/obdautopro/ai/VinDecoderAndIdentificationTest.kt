package com.obdautopro.ai

import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.VehicleIdentificationManager
import com.obdautopro.ai.data.obd.VinDecoder
import com.obdautopro.ai.domain.models.VehicleProfile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VinDecoderAndIdentificationTest {

    @Test
    fun `VinDecoder validates ISO 3779 rules and decodes manufacturer and year`() {
        assertFalse(VinDecoder.isValidVin("SHORTVIN"))
        // I, O, Q are illegal in ISO 3779 VINs
        assertFalse(VinDecoder.isValidVin("1HGCM82633A00435I"))
        assertTrue(VinDecoder.isValidVin("JTDKARFU7L3001234"))

        val toyota = VinDecoder.decode("JTDKARFU7L3001234")
        assertTrue(toyota.isValid)
        assertEquals("Toyota", toyota.manufacturer)
        assertEquals("2020", toyota.modelYear)
        assertEquals("Asia (Japan)", toyota.region)

        val vw = VinDecoder.decode("WVWZZZ1KZAM654321")
        assertTrue(vw.isValid)
        assertEquals("Volkswagen", vw.manufacturer)
        assertEquals("2010", vw.modelYear)
        assertEquals("Europe", vw.region)
    }

    @Test
    fun `VehicleIdentificationManager flags missing VIN for manual entry without inventing specs`() = runTest {
        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf(
                "0900" to "49000140000000\r>",
                "0902" to "NO DATA\r>",
                "0904" to "NO DATA\r>",
                "090A" to "NO DATA\r>"
            )
        )
        fake.connect()
        val engine = Elm327Engine(fake)
        val manager = VehicleIdentificationManager()

        val result = manager.identifyVehicle(
            engine = engine,
            protocolName = "ISO 15765-4 (CAN 11/500)",
            supportedMode01Pids = setOf("010C"),
            existingProfile = VehicleProfile()
        )

        assertTrue(result.requiresManualVehicleInput)
        assertEquals("", result.profile.vin)
        assertEquals("Not identified", result.profile.manufacturer)
    }

    @Test
    fun `VehicleIdentificationManager retrieves multiline Mode 09 VIN, Cal ID, ECU Name, and Fuel Type`() = runTest {
        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf(
                "0900" to "49000155400000\r>",
                "0902" to "014\r0: 49 02 01 4A 54 44\r1: 4B 41 52 46 55 37 4C\r2: 33 30 30 31 32 33 34\r>",
                "0904" to "0: 49 04 01 38 39 36\r1: 36 33 2D 34 37 33 31\r>",
                "090A" to "0: 49 0A 01 45 43 4D\r1: 2D 45 6E 67 69 6E 65\r>",
                "0151" to "415111\r>"
            )
        )
        fake.connect()
        val engine = Elm327Engine(fake)
        val manager = VehicleIdentificationManager()

        val result = manager.identifyVehicle(
            engine = engine,
            protocolName = "ISO 15765-4 (CAN 11/500)",
            supportedMode01Pids = setOf("010C", "0151"),
            existingProfile = VehicleProfile()
        )

        assertFalse(result.requiresManualVehicleInput)
        assertEquals("JTDKARFU7L3001234", result.profile.vin)
        assertEquals("Toyota", result.profile.manufacturer)
        assertEquals("2020", result.profile.modelYear)
        assertEquals("Hybrid Gasoline", result.profile.fuelType)
        assertEquals("ECM-Engine", result.profile.ecuName)
        assertTrue(result.profile.calibrationIds.contains("89663-4731"))
    }
}
