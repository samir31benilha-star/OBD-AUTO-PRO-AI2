package com.obdautopro.ai

import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.services.ObdConnectionManager
import com.obdautopro.ai.utils.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStateTest {

    private val testDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
    }

    @Test
    fun `VehicleLinkPhase resolves all 7 required states accurately`() {
        assertEquals(
            VehicleLinkPhase.DISCONNECTED,
            VehicleLinkPhase.resolve(ConnectionState.Disconnected, EcuState.Disconnected)
        )
        assertEquals(
            VehicleLinkPhase.ADAPTER_CONNECTING,
            VehicleLinkPhase.resolve(ConnectionState.Connecting("OBDII"), EcuState.Disconnected)
        )
        assertEquals(
            VehicleLinkPhase.ADAPTER_CONNECTED,
            VehicleLinkPhase.resolve(
                ConnectionState.Connected("OBDII", AdapterType.BLUETOOTH_CLASSIC),
                EcuState.Disconnected
            )
        )
        assertEquals(
            VehicleLinkPhase.INITIALIZING_ADAPTER,
            VehicleLinkPhase.resolve(
                ConnectionState.Connected("OBDII", AdapterType.BLUETOOTH_CLASSIC),
                EcuState.InitializingAdapter
            )
        )
        assertEquals(
            VehicleLinkPhase.DETECTING_ECU_PROTOCOL,
            VehicleLinkPhase.resolve(
                ConnectionState.Connected("OBDII", AdapterType.BLUETOOTH_CLASSIC),
                EcuState.DetectingProtocol
            )
        )
        assertEquals(
            VehicleLinkPhase.ECU_CONNECTED,
            VehicleLinkPhase.resolve(
                ConnectionState.Connected("OBDII", AdapterType.BLUETOOTH_CLASSIC),
                EcuState.EcuConnected("ELM327 v1.5", "ISO 15765-4")
            )
        )
        assertEquals(
            VehicleLinkPhase.ECU_COMMUNICATION_ERROR,
            VehicleLinkPhase.resolve(
                ConnectionState.Connected("OBDII", AdapterType.BLUETOOTH_CLASSIC),
                EcuState.EcuError("UNABLE TO CONNECT")
            )
        )
    }

    @Test
    fun `ObdConnectionManager connects adapter, reaches ECU_CONNECTED, and streams real PIDs`() = runBlocking {
        val fakeConnection = FakeElmObdConnection(
            responsesByCommand = mapOf(
                "ATZ" to "ELM327 v1.5\r>",
                "ATE0" to "OK\r>",
                "ATL0" to "OK\r>",
                "ATS0" to "OK\r>",
                "ATH0" to "OK\r>",
                "ATSP0" to "OK\r>",
                "ATI" to "ELM327 v1.5\r>",
                "ATRV" to "14.1V\r>",
                "0100" to "4100BE1FA813\r>",
                "0120" to "412000000001\r>",
                "0140" to "414040000000\r>",
                "ATDP" to "AUTO, ISO 15765-4 (CAN 11/500)\r>",
                "010C" to "410C1AF8\r>",
                "010D" to "410D50\r>",
                "0105" to "410582\r>",
                "010F" to "410F41\r>",
                "0111" to "411180\r>",
                "0104" to "41047F\r>",
                "010B" to "410B65\r>",
                "0142" to "41423778\r>"
            )
        )

        val manager = ObdConnectionManager(
            dispatchers = testDispatchers,
            connectionFactory = { _, _, _ -> fakeConnection }
        )
        val device = AdapterDevice("1", "Veepeak", "00:11:22:33:44:55", AdapterType.BLUETOOTH_CLASSIC)

        manager.connect(device)
        var attempts = 0
        while (attempts < 70 &&
            (manager.ecuState.value !is EcuState.EcuConnected ||
                manager.sensorReadings.value[ObdPidRegistry.RPM.code]?.availability != SensorAvailability.SUPPORTED)
        ) {
            delay(50)
            attempts++
        }

        assertTrue(manager.connectionState.value is ConnectionState.Connected)
        assertTrue(manager.ecuState.value is EcuState.EcuConnected)
        assertEquals(VehicleLinkPhase.ECU_CONNECTED, manager.vehicleLinkPhase.value)

        val rpm = manager.sensorReadings.value[ObdPidRegistry.RPM.code]
        assertEquals(SensorAvailability.SUPPORTED, rpm?.availability)
        assertEquals(1726.0, rpm?.value ?: 0.0, 0.1)
        assertFalse(rpm?.isSimulated ?: true)

        // Unsupported Diesel PID must remain UNSUPPORTED_BY_ECU with null value (never 0)
        val dpf = manager.sensorReadings.value[ObdPidRegistry.DPF_DIFF_PRESSURE.code]
        assertEquals(SensorAvailability.UNSUPPORTED_BY_ECU, dpf?.availability)
        assertNull(dpf?.value)

        manager.disconnect()
        delay(200)
        assertEquals(VehicleLinkPhase.DISCONNECTED, manager.vehicleLinkPhase.value)
    }

    @Test
    fun `Demo Mode stays isolated, supports Smart Auto Scan, and clears readings on exit`() = runBlocking {
        val manager = ObdConnectionManager(
            dispatchers = testDispatchers,
            connectionFactory = { _, _, _ -> FakeElmObdConnection(emptyMap()) }
        )

        manager.setDemoMode(true)
        delay(500)

        assertTrue(manager.isDemoMode.value)
        assertTrue(manager.connectionState.value is ConnectionState.Disconnected)
        val demoRpm = manager.sensorReadings.value[ObdPidRegistry.RPM.code]
        assertEquals(SensorAvailability.SUPPORTED, demoRpm?.availability)
        assertTrue(demoRpm?.isSimulated == true)

        manager.runAutoScanAll()
        delay(2600)
        assertNotNull(manager.latestHealthReport.value)
        assertEquals(15, manager.autoScanSteps.value.size)

        manager.setDemoMode(false)
        delay(200)

        assertFalse(manager.isDemoMode.value)
        val afterExit = manager.sensorReadings.value[ObdPidRegistry.RPM.code]
        assertEquals(SensorAvailability.NOT_YET_TESTED, afterExit?.availability)
    }
}
