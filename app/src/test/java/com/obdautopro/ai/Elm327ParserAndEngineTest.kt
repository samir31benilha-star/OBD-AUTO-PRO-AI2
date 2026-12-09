package com.obdautopro.ai

import com.obdautopro.ai.data.obd.Elm327Engine
import com.obdautopro.ai.data.obd.Elm327Parser
import com.obdautopro.ai.data.obd.ElmResponseParseResult
import com.obdautopro.ai.data.obd.ObdConnection
import com.obdautopro.ai.domain.models.AdapterType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeElmObdConnection(
    private val responsesByCommand: Map<String, String>
) : ObdConnection {
    override val adapterType: AdapterType = AdapterType.BLUETOOTH_CLASSIC
    private var connected = false
    private var lastCommand = ""
    val sentCommands = mutableListOf<String>()

    override suspend fun connect(): Result<Unit> {
        connected = true
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        connected = false
    }

    override suspend fun sendCommand(command: String): Result<Unit> {
        lastCommand = command.trim().uppercase()
        sentCommands.add(lastCommand)
        return Result.success(Unit)
    }

    override suspend fun readResponse(timeoutMs: Long): Result<String> {
        val resp = responsesByCommand[lastCommand] ?: "?\r>"
        return Result.success(resp)
    }

    override fun isConnected(): Boolean = connected
}

class Elm327ParserAndEngineTest {

    @Test
    fun `parseResponse strips echoed command, SEARCHING, and prompt`() {
        val raw = "010C\rSEARCHING...\r41 0C 1A F8\r\r>"
        val parsed = Elm327Parser.parseResponse("010C", raw)
        assertTrue(parsed is ElmResponseParseResult.Success)
        val success = parsed as ElmResponseParseResult.Success
        assertEquals("41 0C 1A F8", success.cleanedPayload)
    }

    @Test
    fun `parseResponse detects ELM327 error tokens`() {
        val unable = Elm327Parser.parseResponse("0100", "SEARCHING...\rUNABLE TO CONNECT\r>")
        val canErr = Elm327Parser.parseResponse("010C", "CAN ERROR\r>")
        val unknown = Elm327Parser.parseResponse("ATFOO", "?\r>")

        assertTrue(unable is ElmResponseParseResult.ElmError)
        assertEquals("UNABLE TO CONNECT", (unable as ElmResponseParseResult.ElmError).errorCode)

        assertTrue(canErr is ElmResponseParseResult.ElmError)
        assertEquals("CAN ERROR", (canErr as ElmResponseParseResult.ElmError).errorCode)

        assertTrue(unknown is ElmResponseParseResult.ElmError)
    }

    @Test
    fun `engine runs exact ATZ-ATSP0 initialization sequence and detects ECU`() = runTest {
        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf(
                "ATZ" to "ATZ\r\rELM327 v1.5\r>",
                "ATE0" to "ATE0\rOK\r>",
                "ATL0" to "OK\r>",
                "ATS0" to "OK\r>",
                "ATH0" to "OK\r>",
                "ATSP0" to "OK\r>",
                "ATI" to "ELM327 v1.5\r>",
                "0100" to "SEARCHING...\r4100BE1FA813\r>",
                "ATDP" to "AUTO, ISO 15765-4 (CAN 11/500)\r>"
            )
        )
        fake.connect()
        val engine = Elm327Engine(fake)

        val initRes = engine.initializeAdapter()
        assertTrue(initRes.isSuccess)
        assertEquals("ELM327 v1.5", initRes.getOrNull())

        val ecuRes = engine.detectVehicleEcu(initRes.getOrThrow())
        assertTrue(ecuRes.isSuccess)
        assertEquals("AUTO, ISO 15765-4 (CAN 11/500)", ecuRes.getOrNull()?.protocolDescription)
        assertEquals(
            listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "ATI", "0100", "ATDP"),
            fake.sentCommands
        )
    }

    @Test
    fun `engine separates adapter init success from ECU failure`() = runTest {
        val fake = FakeElmObdConnection(
            responsesByCommand = mapOf(
                "ATZ" to "ELM327 v1.5\r>",
                "ATE0" to "OK\r>",
                "ATL0" to "OK\r>",
                "ATS0" to "OK\r>",
                "ATH0" to "OK\r>",
                "ATSP0" to "OK\r>",
                "ATI" to "ELM327 v1.5\r>",
                "0100" to "SEARCHING...\rUNABLE TO CONNECT\r>"
            )
        )
        fake.connect()
        val engine = Elm327Engine(fake)

        val initRes = engine.initializeAdapter()
        assertTrue(initRes.isSuccess)

        val ecuRes = engine.detectVehicleEcu(initRes.getOrThrow())
        assertTrue(ecuRes.isFailure)
        assertTrue(ecuRes.exceptionOrNull()?.message?.contains("UNABLE TO CONNECT") == true)
    }
}
