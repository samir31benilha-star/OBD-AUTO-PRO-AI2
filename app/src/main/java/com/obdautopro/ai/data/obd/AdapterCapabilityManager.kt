package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.AdapterTier
import com.obdautopro.ai.domain.models.AdapterType

/**
 * Probes real ELM327 / STN hardware capabilities using safe non-destructive AT commands
 * (ATH1, ATSH, ATCRA, ATST, ATSP0) to classify Genuine/STN vs Standard v1.x vs Limited Clones.
 */
class AdapterCapabilityManager {

    suspend fun detectCapabilities(
        engine: Elm327Engine,
        adapterName: String,
        firmwareVersion: String,
        adapterType: AdapterType
    ): AdapterCapabilities {
        val ath1Ok = testAtCommand(engine, "ATH1")
        val atshOk = testAtCommand(engine, "ATSH 7E0")
        val atcraOk = testAtCommand(engine, "ATCRA 7E8")
        val atstOk = testAtCommand(engine, "ATST 32")
        val atsp0Ok = testAtCommand(engine, "ATSP0")

        // Restore clean defaults
        engine.resetDefaultAddressing()
        engine.setHeadersEnabled(false)

        val upperId = "$adapterName $firmwareVersion".uppercase()
        val looksStn = upperId.contains("STN") ||
            upperId.contains("OBDLINK") ||
            upperId.contains("VGATE") ||
            upperId.contains("ICAR") ||
            upperId.contains("VLINKER")

        val multiEcuOk = ath1Ok && atshOk && atcraOk
        val tier = when {
            !multiEcuOk || !atsp0Ok -> AdapterTier.CLONE_ELM_LIMITED
            adapterType == AdapterType.WIFI -> AdapterTier.WIFI_OBD
            looksStn && atstOk -> AdapterTier.GENUINE_STN_ELM
            upperId.contains("V1.3") || upperId.contains("V1.4") || upperId.contains("V1.5") ->
                AdapterTier.STANDARD_ELM_V1X
            looksStn -> AdapterTier.GENUINE_STN_ELM
            upperId.contains("V2.1") && !atstOk -> AdapterTier.CLONE_ELM_LIMITED
            else -> AdapterTier.STANDARD_ELM_V1X
        }

        val warnings = mutableListOf<String>()
        if (!ath1Ok) warnings.add("Adapter rejected ATH1 (CAN header visibility limited).")
        if (!atshOk || !atcraOk) {
            warnings.add("Limited ELM327 clone: lacks ATSH/ATCRA addressing — multi-ECU & OEM UDS module scans restricted.")
        }
        if (!atstOk) warnings.add("Adapter rejected ATST timing control — polling speed may be slower.")
        if (tier == AdapterTier.CLONE_ELM_LIMITED && warnings.isEmpty()) {
            warnings.add("Adapter flagged as limited clone; only standard OBD-II emissions polling is guaranteed.")
        }

        return AdapterCapabilities(
            adapterName = adapterName,
            firmwareVersion = firmwareVersion,
            adapterType = adapterType,
            tier = tier,
            supportsExtendedCan = multiEcuOk,
            supportsMultiEcuAddressing = multiEcuOk,
            supportsIsoTp = ath1Ok && atshOk,
            supportsHighSpeedPolling = (tier == AdapterTier.GENUINE_STN_ELM || tier == AdapterTier.WIFI_OBD) && atstOk,
            supportsAtSp0 = atsp0Ok,
            supportsAtSt = atstOk,
            canRunUniversalOemDiagnostics = multiEcuOk && atsp0Ok,
            warnings = warnings
        )
    }

    private suspend fun testAtCommand(engine: Elm327Engine, cmd: String): Boolean {
        val res = engine.executeCommand(cmd, timeoutMs = 1800L).getOrNull()
        return res is ElmResponseParseResult.Success
    }
}
