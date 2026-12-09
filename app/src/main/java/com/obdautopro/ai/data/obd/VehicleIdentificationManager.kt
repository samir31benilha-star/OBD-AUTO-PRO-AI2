package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.VehicleProfile

data class VehicleIdentificationResult(
    val profile: VehicleProfile,
    val supportedMode09Pids: Set<String>,
    val requiresManualVehicleInput: Boolean,
    val rawEcuResponses: Map<String, String>
)

/**
 * Facade preserved for existing callers, delegating to UniversalVehicleIdentificationEngine.
 */
class VehicleIdentificationManager(
    private val universalEngine: UniversalVehicleIdentificationEngine = UniversalVehicleIdentificationEngine()
) {
    suspend fun identifyVehicle(
        engine: Elm327Engine,
        protocolName: String,
        supportedMode01Pids: Set<String>,
        existingProfile: VehicleProfile
    ): VehicleIdentificationResult {
        val res = universalEngine.identifyVehicle(
            engine = engine,
            protocolName = protocolName,
            supportedMode01Pids = supportedMode01Pids,
            existingProfile = existingProfile
        )
        return VehicleIdentificationResult(
            profile = res.profile,
            supportedMode09Pids = res.supportedMode09Pids,
            requiresManualVehicleInput = res.requiresManualVehicleInput,
            rawEcuResponses = res.rawEcuResponses
        )
    }

    fun extractVinFromMode09(lines: List<String>): String =
        universalEngine.extractVinFromMode09(lines)
}
