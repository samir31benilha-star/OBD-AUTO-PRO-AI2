package com.obdautopro.ai

import com.obdautopro.ai.data.obd.DtcDatabase
import com.obdautopro.ai.data.obd.DtcDecoder
import com.obdautopro.ai.data.obd.FreezeFrameDecoder
import com.obdautopro.ai.data.obd.Mode06Decoder
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.obd.ReadinessDecoder
import com.obdautopro.ai.domain.models.DtcFamily
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.MonitorTestStatus
import com.obdautopro.ai.domain.models.ReadinessStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcAndReadinessDecoderTest {

    @Test
    fun `decodeDtcBytes decodes Powertrain Body Chassis and Network prefixes`() {
        assertEquals("P0133", DtcDecoder.decodeDtcBytes(0x01, 0x33))
        assertEquals("C0035", DtcDecoder.decodeDtcBytes(0x40, 0x35))
        assertEquals("B0001", DtcDecoder.decodeDtcBytes(0x80, 0x01))
        assertEquals("U0100", DtcDecoder.decodeDtcBytes(0xC1, 0x00))
        assertNull(DtcDecoder.decodeDtcBytes(0x00, 0x00))
    }

    @Test
    fun `decodeObdDtcResponse parses Mode 03 Mode 07 Mode 0A and avoids duplicates`() {
        val mode03 = DtcDecoder.decodeObdDtcResponse(
            lines = listOf("43 02 01 33 01 33 03 00"),
            expectedResponseServiceByte = 0x43,
            statusType = DtcStatusType.STORED,
            milOn = true
        )
        assertEquals(2, mode03.size)
        assertEquals("P0133", mode03[0].code)
        assertTrue(mode03[0].milRequested)
        assertEquals("P0300", mode03[1].code)

        val mode07 = DtcDecoder.decodeObdDtcResponse(
            lines = listOf("47 01 01 71 00 00"),
            expectedResponseServiceByte = 0x47,
            statusType = DtcStatusType.PENDING
        )
        assertEquals(1, mode07.size)
        assertEquals("P0171", mode07.first().code)
        assertEquals(DtcStatusType.PENDING, mode07.first().statusType)

        val mode0A = DtcDecoder.decodeObdDtcResponse(
            lines = listOf("4A 01 04 20"),
            expectedResponseServiceByte = 0x4A,
            statusType = DtcStatusType.PERMANENT
        )
        assertEquals(1, mode0A.size)
        assertEquals("P0420", mode0A.first().code)
        assertEquals(DtcStatusType.PERMANENT, mode0A.first().statusType)
    }

    @Test
    fun `decodeUds1902Response parses UDS 59 02 DTC records`() {
        val dtcs = DtcDecoder.decodeUds1902Response(
            lines = listOf("768 10 0B 59 02 FF 40 35 00 88 00 00 00 00"),
            ecuName = "ABS / ESP"
        )
        assertEquals(1, dtcs.size)
        assertEquals("C0035", dtcs.first().code)
        assertTrue(dtcs.first().milRequested)
        assertEquals(DtcStatusType.STORED, dtcs.first().statusType)
    }

    @Test
    fun `DtcDatabase search matches across P B C U families`() {
        val networkMatches = DtcDatabase.search("Communication").filter { it.family == DtcFamily.NETWORK }
        assertTrue(networkMatches.any { it.code.startsWith("U") })
        assertEquals(DtcFamily.CHASSIS, DtcDatabase.lookup("C0035").family)
        assertEquals(DtcFamily.BODY, DtcDatabase.lookup("B0001").family)
        assertEquals(DtcFamily.POWERTRAIN, DtcDatabase.lookup("P0171").family)
    }

    @Test
    fun `ReadinessDecoder decodes spark and compression ignition PID 0101`() {
        // Spark, MIL ON, 2 DTCs: A=0x82, B=0x07 (Misfire, Fuel, Components supported & ready), C=0x65, D=0x20 (O2 incomplete)
        val spark = ReadinessDecoder.decodePid0101("410182076520")
        assertNotNull(spark)
        assertTrue(spark!!.milOn)
        assertEquals(2, spark.ecuDtcCount)
        assertFalse(spark.isCompressionIgnition)
        assertFalse(spark.isEmissionsReady)
        assertEquals(
            ReadinessStatus.NOT_READY,
            spark.monitors.first { it.name == "O2 Sensor" }.status
        )

        // Compression ignition ready: A=0x00, B=0x0F (diesel bit 0x08 + cont 0..2), C=0xEB, D=0x00
        val diesel = ReadinessDecoder.decodePid0101("4101000FEB00")
        assertNotNull(diesel)
        assertFalse(diesel!!.milOn)
        assertTrue(diesel.isCompressionIgnition)
        assertTrue(diesel.isEmissionsReady)
        assertTrue(diesel.monitors.any { it.name == "PM Filter (DPF)" && it.status == ReadinessStatus.READY })
    }

    @Test
    fun `FreezeFrameDecoder parses Mode 02 DTC and PID snapshot`() {
        val dtc = FreezeFrameDecoder.parseFreezeFrameDtc("4202000171")
        assertEquals("P0171", dtc)

        val rpmEntry = FreezeFrameDecoder.decodeMode02Pid(
            mode02Cmd = "020C",
            mode01EquivalentCode = ObdPidRegistry.RPM.code,
            name = ObdPidRegistry.RPM.name,
            unit = ObdPidRegistry.RPM.unit,
            decimalPlaces = 0,
            expectedBytes = 2,
            rawPayload = "420C001AF8"
        )
        assertNotNull(rpmEntry)
        assertEquals("1726", rpmEntry!!.valueText)
    }

    @Test
    fun `Mode06Decoder classifies PASS and FAIL limits`() {
        // Two 9-byte Mode 06 records after 0x46:
        // Record 1: MID=01 TID=05 UASID=0A (0.001V) Val=01F4 (0.500V) Min=00C8 (0.200V) Max=0384 (0.900V) -> PASS
        // Record 2: MID=21 TID=01 UASID=01 (counts) Val=0064 (100) Min=0000 Max=0032 (50) -> FAIL
        val payload = "46 01 05 0A 01 F4 00 C8 03 84 21 01 01 00 64 00 00 00 32"
        val results = Mode06Decoder.parseCanMode06Response(listOf(payload))
        assertEquals(2, results.size)
        assertEquals(MonitorTestStatus.PASS, results[0].status)
        assertEquals(0.500, results[0].measuredValue, 0.001)
        assertEquals(MonitorTestStatus.FAIL, results[1].status)
        assertEquals(100.0, results[1].measuredValue, 0.1)
    }
}
