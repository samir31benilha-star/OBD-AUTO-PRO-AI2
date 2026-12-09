package com.obdautopro.ai

import com.obdautopro.ai.utils.HexUtils
import com.obdautopro.ai.utils.UnitConverter
import com.obdautopro.ai.utils.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitConverterAndHexUtilsTest {

    @Test
    fun `UnitConverter converts metric speed, temperature, pressure, and distance to imperial`() {
        val (mph, mphUnit) = UnitConverter.formatValue(100.0, "km/h", UnitSystem.IMPERIAL)
        assertEquals(62.137, mph, 0.05)
        assertEquals("mph", mphUnit)

        val (fahrenheit, fUnit) = UnitConverter.formatValue(90.0, "°C", UnitSystem.IMPERIAL)
        assertEquals(194.0, fahrenheit, 0.01)
        assertEquals("°F", fUnit)

        val (psi, psiUnit) = UnitConverter.formatValue(100.0, "kPa", UnitSystem.IMPERIAL)
        assertEquals(14.504, psi, 0.05)
        assertEquals("psi", psiUnit)

        val (miles, distUnit) = UnitConverter.formatDistanceKm(10.0, UnitSystem.IMPERIAL)
        assertEquals(6.214, miles, 0.05)
        assertEquals("mi", distUnit)
    }

    @Test
    fun `HexUtils parses valid hex and rejects odd or invalid hex strings`() {
        assertEquals(listOf(0x41, 0x0C, 0x1A, 0xF8), HexUtils.parseHexBytes("41 0C 1A F8"))
        assertNull(HexUtils.parseHexBytes("410C1"))
        assertNull(HexUtils.parseHexBytes("410G"))
    }
}
