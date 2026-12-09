package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.OemManufacturerProfile

/**
 * Preserved Phase 2 ECU scanner facade delegating to OEMFullSystemScanner.
 */
class FullVehicleEcuScanner(
    private val oemScanner: OEMFullSystemScanner = OEMFullSystemScanner()
) {
    suspend fun scanAllModules(
        engine: Elm327Engine,
        protocolString: String,
        manufacturerProfile: ManufacturerProfile,
        timeoutMs: Long = 2200L,
        onModuleProgress: (EcuModuleScanResult) -> Unit = {}
    ): List<EcuModuleScanResult> {
        val oemProfile = ManufacturerProfileDatabase.findByLegacyProfile(manufacturerProfile)
        return oemScanner.scanAllModules(
            engine = engine,
            protocolString = protocolString,
            oemProfile = oemProfile,
            adapterCapabilities = null,
            timeoutMs = timeoutMs,
            onModuleProgress = onModuleProgress
        )
    }

    suspend fun scanAllModules(
        engine: Elm327Engine,
        protocolString: String,
        oemProfile: OemManufacturerProfile,
        adapterCapabilities: AdapterCapabilities? = null,
        timeoutMs: Long = 2200L,
        onModuleProgress: (EcuModuleScanResult) -> Unit = {}
    ): List<EcuModuleScanResult> {
        return oemScanner.scanAllModules(
            engine = engine,
            protocolString = protocolString,
            oemProfile = oemProfile,
            adapterCapabilities = adapterCapabilities,
            timeoutMs = timeoutMs,
            onModuleProgress = onModuleProgress
        )
    }

    fun detectProtocolEnum(protocolString: String): DiagnosticProtocol =
        oemScanner.detectProtocolEnum(protocolString)
}
