package com.obdautopro.ai

import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.ObdPidDecoder
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.domain.models.SensorAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdPidDecoderTest {

    @Test
    fun `decode 010C RPM spaced and unspaced`() {
        val spaced = ElmResponseParseResult.Success("41 0C 1A F8", listOf("41 0C 1A F8"))
        val unspaced = ElmResponseParseResult.Success("410C1AF8", listOf("410C1AF8"))

        val r1 = ObdPidDecoder.decode(ObdPidRegistry.RPM, spaced)
        val r2 = ObdPidDecoder.decode(ObdPidRegistry.RPM, unspaced)

        // (0x1A * 256 + 0xF8) / 4 = (26 * 256 + 248) / 4 = 6904 / 4 = 1726.0
        assertEquals(SensorAvailability.SUPPORTED, r1.availability)
        assertEquals(1726.0, r1.value!!, 0.01)
        assertEquals(1726.0, r2.value!!, 0.01)
    }

    @Test
    fun `decode 010D Speed`() {
        val parsed = ElmResponseParseResult.Success("410D5A", listOf("410D5A"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.SPEED, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(90.0, reading.value!!, 0.01)
    }

    @Test
    fun `decode 0105 Coolant Temperature`() {
        val parsed = ElmResponseParseResult.Success("410582", listOf("410582"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.COOLANT_TEMP, parsed)
        // 0x82 = 130; 130 - 40 = 90 C
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(90.0, reading.value!!, 0.01)
    }

    @Test
    fun `decode 010F Intake Air Temperature`() {
        val parsed = ElmResponseParseResult.Success("410F41", listOf("410F41"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.INTAKE_AIR_TEMP, parsed)
        // 0x41 = 65; 65 - 40 = 25 C
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(25.0, reading.value!!, 0.01)
    }

    @Test
    fun `decode 0111 Throttle Position`() {
        val parsed = ElmResponseParseResult.Success("411180", listOf("411180"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.THROTTLE_POSITION, parsed)
        // 128 * 100 / 255 = 50.196%
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(50.196, reading.value!!, 0.05)
    }

    @Test
    fun `decode 0104 Engine Load`() {
        val parsed = ElmResponseParseResult.Success("4104FF", listOf("4104FF"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.ENGINE_LOAD, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(100.0, reading.value!!, 0.01)
    }

    @Test
    fun `decode 010B MAP`() {
        val parsed = ElmResponseParseResult.Success("410B65", listOf("410B65"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.MAP, parsed)
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(101.0, reading.value!!, 0.01)
    }

    @Test
    fun `decode 0142 Control Module Voltage`() {
        val parsed = ElmResponseParseResult.Success("41423778", listOf("41423778"))
        val reading = ObdPidDecoder.decode(ObdPidRegistry.CONTROL_MODULE_VOLTAGE, parsed)
        // (0x37 * 256 + 0x78) / 1000 = (55 * 256 + 120) / 1000 = 14200 / 1000 = 14.2 V
        assertEquals(SensorAvailability.SUPPORTED, reading.availability)
        assertEquals(14.2, reading.value!!, 0.001)
    }

    @Test
    fun `decode Phase 2 extended PIDs STFT MAF Timing O2 DPF and Gear`() {
        val stft = ObdPidDecoder.decode(
            ObdPidRegistry.STFT_B1,
            ElmResponseParseResult.Success("410688", listOf("410688"))
        )
        // (136 - 128) * 100 / 128 = 6.25%
        assertEquals(SensorAvailability.SUPPORTED, stft.availability)
        assertEquals(6.25, stft.value!!, 0.01)

        val ltft = ObdPidDecoder.decode(
            ObdPidRegistry.LTFT_B1,
            ElmResponseParseResult.Success("410778", listOf("410778"))
        )
        // (120 - 128) * 100 / 128 = -6.25%
        assertEquals(-6.25, ltft.value!!, 0.01)

        val maf = ObdPidDecoder.decode(
            ObdPidRegistry.MAF,
            ElmResponseParseResult.Success("41100514", listOf("41100514"))
        )
        // (5 * 256 + 20) / 100 = 13.00 g/s
        assertEquals(13.0, maf.value!!, 0.01)

        val timing = ObdPidDecoder.decode(
            ObdPidRegistry.TIMING_ADVANCE,
            ElmResponseParseResult.Success("410E9E", listOf("410E9E"))
        )
        // 158 / 2 - 64 = 15.0 deg
        assertEquals(15.0, timing.value!!, 0.01)

        val o2 = ObdPidDecoder.decode(
            ObdPidRegistry.O2_B1S1,
            ElmResponseParseResult.Success("41145A80", listOf("41145A80"))
        )
        // 0x5A / 200 = 90 / 200 = 0.45 V
        assertEquals(0.45, o2.value!!, 0.005)

        val dpf = ObdPidDecoder.decode(
            ObdPidRegistry.DPF_DIFF_PRESSURE,
            ElmResponseParseResult.Success("417A0190", listOf("417A0190"))
        )
        // (256 + 144) * 0.01 = 4.00 kPa
        assertEquals(4.0, dpf.value!!, 0.01)

        val gear = ObdPidDecoder.decode(
            ObdPidRegistry.TRANSMISSION_ACTUAL_GEAR,
            ElmResponseParseResult.Success("41A400000400", listOf("41A400000400"))
        )
        assertEquals(4.0, gear.value!!, 0.01)
    }

    @Test
    fun `decodeFuelTypeCode maps standard SAE J1979 codes`() {
        assertEquals("Gasoline", ObdPidDecoder.decodeFuelTypeCode(0x01))
        assertEquals("Diesel", ObdPidDecoder.decodeFuelTypeCode(0x04))
        assertEquals("Hybrid Gasoline", ObdPidDecoder.decodeFuelTypeCode(0x11))
    }

    @Test
    fun `negative response and NO DATA map cleanly with null value`() {
        val noData = ElmResponseParseResult.ElmError("NO DATA", "NO DATA")
        val negResp = ElmResponseParseResult.Success("7F0112", listOf("7F0112"))

        val r1 = ObdPidDecoder.decode(ObdPidRegistry.MAP, noData)
        val r2 = ObdPidDecoder.decode(ObdPidRegistry.MAP, negResp)
        assertEquals(SensorAvailability.NO_RESPONSE, r1.availability)
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, r2.availability)
        assertNull(r1.value)
        assertNull(r2.value)
    }

    @Test
    fun `truncated or malformed hex maps to INVALID_RESPONSE`() {
        val shortRpm = ElmResponseParseResult.Success("410C1A", listOf("410C1A"))
        val badHex = ElmResponseParseResult.Success("410CZZZZ", listOf("410CZZZZ"))

        assertEquals(SensorAvailability.INVALID_RESPONSE, ObdPidDecoder.decode(ObdPidRegistry.RPM, shortRpm).availability)
        assertEquals(SensorAvailability.INVALID_RESPONSE, ObdPidDecoder.decode(ObdPidRegistry.RPM, badHex).availability)
    }

    @Test
    fun `decodeSupportedPidMask parses 0100 bitmask accurately`() {
        val supported = ObdPidDecoder.decodeSupportedPidMask("0100", "4100BE1FA813")
        // 0xBE = 1011 1110 -> PIDs 01, 03, 04, 05, 06, 07 supported
        assertTrue(supported.contains("0104"))
        assertTrue(supported.contains("0105"))
        // 0x1F = 0001 1111 -> PIDs 0C, 0D, 0E, 0F, 10 supported
        assertTrue(supported.contains("010C"))
        assertTrue(supported.contains("010D"))
        assertTrue(supported.contains("010F"))
        // 0xA8 = 1010 1000 -> PID 11 supported
        assertTrue(supported.contains("0111"))
    }
}
