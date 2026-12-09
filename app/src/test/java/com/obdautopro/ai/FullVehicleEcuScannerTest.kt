package com.obdautopro.ai

import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.FullVehicleEcuScanner
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.ManufacturerProfile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class AddressAwareFakeElmConnection : ObdConnection {
    override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
    private var connected = true
    private var currentTx = "7DF"
    private var lastCommand = ""

    override suspend fun connect(): Result<Unit> {
        connected = true
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        connected = false
    }

    override suspend fun sendCommand(command: String): Result<Unit> {
        val cmd = command.trim().uppercase()
        lastCommand = cmd
        if (cmd.startsWith("ATSH ")) {
            currentTx = cmd.removePrefix("ATSH ").trim()
        }
        return Result.success(Unit)
    }

    override suspend fun readResponse(timeoutMs: Long): Result<String> {
        val resp = when {
            lastCommand.startsWith("AT") -> "OK\r>"
            // Engine ECU (7E0): UDS 1001 positive, 19028F has P0171
            currentTx == "7E0" && lastCommand == "1001" -> "7E8 02 50 01\r>"
            currentTx == "7E0" && lastCommand == "19028F" -> "7E8 07 59 02 FF 01 71 00 08\r>"
            // ABS ECU (760): Security/condition NRC 33 on 1001 and NRC 33 on 1902 -> NOT_ACCESSIBLE
            currentTx == "760" && lastCommand == "1001" -> "768 03 7F 10 33\r>"
            currentTx == "760" && lastCommand == "19028F" -> "768 03 7F 19 33\r>"
            // Airbag (772): responds 5001, but 1902 returns 7F 19 11 -> FOUND_UNSUPPORTED
            currentTx == "772" && lastCommand == "1001" -> "77A 02 50 01\r>"
            currentTx == "772" && lastCommand == "19028F" -> "77A 03 7F 19 11\r>"
            else -> "NO DATA\r>"
        }
        return Result.success(resp)
    }

    override fun isConnected(): Boolean = connected
}

class FullVehicleEcuScannerTest {

    @Test
    fun `CAN scan classifies FOUND_AND_SCANNED, NOT_ACCESSIBLE, FOUND_UNSUPPORTED, and NO_RESPONSE`() = runTest {
        val engine = Elm327Engine(AddressAwareFakeElmConnection(), minCommandGapMs = 0L)
        val scanner = FullVehicleEcuScanner()

        val results = scanner.scanAllModules(
            engine = engine,
            protocolString = "AUTO, ISO 15765-4 (CAN 11/500)",
            manufacturerProfile = ManufacturerProfile.GENERIC_OBD,
            timeoutMs = 500L
        )

        assertEquals(EcuModuleType.entries.size, results.size)

        val engineRes = results.first { it.moduleType == EcuModuleType.ENGINE }
        assertEquals(EcuModuleStatus.FOUND_AND_SCANNED, engineRes.status)
        assertEquals(listOf("P0171"), engineRes.dtcsFound.map { it.code })

        val absRes = results.first { it.moduleType == EcuModuleType.ABS_ESP }
        assertEquals(EcuModuleStatus.NOT_ACCESSIBLE, absRes.status)

        val airbagRes = results.first { it.moduleType == EcuModuleType.AIRBAG_SRS }
        assertEquals(EcuModuleStatus.FOUND_UNSUPPORTED, airbagRes.status)

        val tpmsRes = results.first { it.moduleType == EcuModuleType.TPMS }
        assertEquals(EcuModuleStatus.NO_RESPONSE, tpmsRes.status)
    }

    @Test
    fun `KWP2000 non-CAN scan marks non-engine modules NOT_ACCESSIBLE honestly`() = runTest {
        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf("03" to "43 00 00\r>")
        )
        fake.connect()
        val engine = Elm327Engine(fake, minCommandGapMs = 0L)
        val scanner = FullVehicleEcuScanner()

        val results = scanner.scanAllModules(
            engine = engine,
            protocolString = "ISO 14230-4 (KWP2000)",
            manufacturerProfile = ManufacturerProfile.GENERIC_OBD,
            timeoutMs = 500L
        )

        val engineRes = results.first { it.moduleType == EcuModuleType.ENGINE }
        assertEquals(EcuModuleStatus.FOUND_AND_SCANNED, engineRes.status)
        assertTrue(results.filter { it.moduleType != EcuModuleType.ENGINE }.all {
            it.status == EcuModuleStatus.NOT_ACCESSIBLE
        })
    }
}
