package com.obdautopro.ai

import com.obdautopro.ai.data.obd.AutoSensorDiscoveryEngine
import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.domain.models.SensorAvailability
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSensorDiscoveryTest {

    @Test
    fun `discoverStandardPids chains 0100 to 0120 to 0140 and stops when bit 32 is zero`() = runTest {
        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf(
                // 0100 -> BE 1F A8 13 (bit 32 = 1 -> 0120 supported)
                "0100" to "4100BE1FA813\r>",
                // 0120 -> 80 01 80 01 (PID 21, 2F, 31, 40 supported -> bit 32 = 1 -> 0140 supported)
                "0120" to "412080018001\r>",
                // 0140 -> 40 00 00 00 (PID 42 supported; bit 32 = 0 -> stop chain before 0160)
                "0140" to "414040000000\r>",
                "0160" to "4160FFFFFFFF\r>"
            )
        )
        fake.connect()
        val engine = Elm327Engine(fake)
        val discovery = AutoSensorDiscoveryEngine()

        val result = discovery.discoverStandardPids(engine, sessionKey = "s1")

        assertTrue(result.supportedMode01Codes.contains("010C"))
        assertTrue(result.supportedMode01Codes.contains("0121"))
        assertTrue(result.supportedMode01Codes.contains("0142"))
        // Should never have queried 0160 because 0140 bit-32 was 0
        assertFalse(fake.sentCommands.contains("0160"))
        assertFalse(result.supportedMode01Codes.contains("0161"))

        // Unsupported sensor must have UNSUPPORTED_BY_ECU availability and null value (never 0)
        val dpfReading = result.initialRegistry[ObdPidRegistry.DPF_DIFF_PRESSURE.code]
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, dpfReading?.availability)
        assertNull(dpfReading?.value)

        // Supported sensor starts as NOT_YET_TESTED until polled
        val rpmReading = result.initialRegistry[ObdPidRegistry.RPM.code]
        assertEquals(SensorAvailability.NOT_YET_TESTED, rpmReading?.availability)
        assertNull(rpmReading?.value)
    }
}
