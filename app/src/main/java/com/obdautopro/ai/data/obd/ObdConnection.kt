package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.AdapterType

interface ObdConnection {
    val adapterType: AdapterType

    suspend fun connect(): Result<Unit>
    suspend fun disconnect()
    suspend fun sendCommand(command: String): Result<Unit>
    suspend fun readResponse(timeoutMs: Long = 3000L): Result<String>
    fun isConnected(): Boolean

    suspend fun executeTransaction(command: String, timeoutMs: Long = 3000L): Result<String> {
        val sendRes = sendCommand(command)
        if (sendRes.isFailure) {
            return Result.failure(sendRes.exceptionOrNull() ?: IllegalStateException("Send failed"))
        }
        return readResponse(timeoutMs)
    }
}
