package com.obdautopro.ai.ui.ecuscan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.OemProfileSelectionOutcome
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.DiagnosticSession
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.OemRegion
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FullEcuScanUiState(
    val modules: List<EcuModuleScanResult> = emptyList(),
    val matchedOemProfile: OemManufacturerProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
    val oemSelectionOutcome: OemProfileSelectionOutcome? = null,
    val adapterCapabilities: AdapterCapabilities? = null,
    val allProfilesGrouped: Map<OemRegion, List<OemManufacturerProfile>> = ManufacturerProfileDatabase.allGroupedByRegion(),
    val activeProtocol: String = "Not detected",
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false,
    val statusMessage: String? = null
)

private data class EcuScanMetaBundle(
    val oemProfile: OemManufacturerProfile,
    val outcome: OemProfileSelectionOutcome?,
    val adapterCapabilities: AdapterCapabilities?,
    val session: DiagnosticSession,
    val phase: VehicleLinkPhase
)

class FullEcuScanViewModel(
    private val repository: ObdRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val metaBundleFlow = combine(
        repository.matchedOemProfile,
        repository.oemSelectionOutcome,
        repository.adapterCapabilities,
        repository.diagnosticSession,
        repository.vehicleLinkPhase
    ) { oem, outcome, caps, session, phase ->
        EcuScanMetaBundle(oem, outcome, caps, session, phase)
    }

    val uiState: StateFlow<FullEcuScanUiState> = combine(
        repository.ecuModuleResults,
        metaBundleFlow,
        repository.isDemoMode,
        repository.diagnosticActionStatus
    ) { modules, meta, demo, msg ->
        FullEcuScanUiState(
            modules = modules,
            matchedOemProfile = meta.oemProfile,
            oemSelectionOutcome = meta.outcome,
            adapterCapabilities = meta.adapterCapabilities,
            activeProtocol = meta.session.activeProtocol,
            linkPhase = meta.phase,
            isDemoMode = demo,
            statusMessage = msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FullEcuScanUiState()
    )

    fun runFullEcuScan() = repository.runFullEcuScan()

    fun selectOemProfile(profileId: String) {
        viewModelScope.launch {
            settingsRepository.updateMatchedOemProfileId(profileId)
            repository.selectManualOemProfile(profileId)
        }
    }
}
