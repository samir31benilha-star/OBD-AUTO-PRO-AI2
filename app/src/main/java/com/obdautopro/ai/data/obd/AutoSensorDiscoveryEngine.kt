package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.SensorReading

data class PidDiscoveryResult(
    val supportedMode01Codes: Set<String>,
    val discoveredSensors: List<ObdPid>,
    val unsupportedSensors: List<ObdPid>,
    val initialRegistry: Map<String, SensorReading>
)

/**
 * Preserved Phase 2 facade delegating to SmartPIDDiscoveryEngine Layer A.
 */
class AutoSensorDiscoveryEngine(
    private val smartDiscovery: SmartPIDDiscoveryEngine = SmartPIDDiscoveryEngine()
) {
    companion object {
        val BITMAP_CHAIN = SmartPIDDiscoveryEngine.BITMAP_CHAIN
    }

    suspend fun discoverStandardPids(
        engine: Elm327Engine,
        sessionKey: String,
        initial0100Raw: String? = null
    ): PidDiscoveryResult {
        val result = smartDiscovery.discoverLayerAStandardPids(engine, sessionKey, initial0100Raw)
        return PidDiscoveryResult(
            supportedMode01Codes = result.supportedMode01Codes,
            discoveredSensors = result.discoveredStandardPids,
            unsupportedSensors = result.unsupportedStandardPids,
            initialRegistry = result.initialRegistry
        )
    }

    fun clearCache() {
        smartDiscovery.clearCache()
    }
}
