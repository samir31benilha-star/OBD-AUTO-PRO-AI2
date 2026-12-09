package com.obdautopro.ai

import com.obdautopro.ai.data.obd.IsoTpAssembler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IsoTpAssemblerTest {

    @Test
    fun `assemble handles ELM327 indexed multiline VIN frames`() {
        val lines = listOf(
            "014",
            "0: 49 02 01 4A 54 44",
            "1: 4B 41 52 46 55 37 4C",
            "2: 33 30 30 31 32 33 34"
        )
        val frames = IsoTpAssembler.assemble(lines)
        assertEquals(1, frames.size)
        val frame = frames.first()
        assertTrue(frame.isComplete)
        assertEquals(0x14, frame.dataBytes.size)
        assertEquals(0x49, frame.dataBytes[0])
        assertEquals(0x02, frame.dataBytes[1])
        val vin = IsoTpAssembler.extractAscii(frame.dataBytes, skipPrefixCount = 3)
        assertEquals("JTDKARFU7L3001234", vin)
    }

    @Test
    fun `assemble handles raw CAN ATH1 FirstFrame and ConsecutiveFrames`() {
        val lines = listOf(
            "7E8 10 14 49 02 01 4A 54 44",
            "7E8 21 4B 41 52 46 55 37 4C",
            "7E8 22 33 30 30 31 32 33 34"
        )
        val frames = IsoTpAssembler.assemble(lines)
        assertEquals(1, frames.size)
        val frame = frames.first()
        assertEquals("7E8", frame.ecuAddress)
        assertTrue(frame.isComplete)
        assertEquals(0x14, frame.dataBytes.size)
        assertEquals("JTDKARFU7L3001234", IsoTpAssembler.extractAscii(frame.dataBytes, skipPrefixCount = 3))
    }

    @Test
    fun `assemble handles unheadered single-frame payload`() {
        val frames = IsoTpAssembler.assemble(listOf("41 0C 1A F8"))
        assertEquals(1, frames.size)
        assertEquals(listOf(0x41, 0x0C, 0x1A, 0xF8), frames.first().dataBytes)
        assertTrue(frames.first().isComplete)
    }
}
