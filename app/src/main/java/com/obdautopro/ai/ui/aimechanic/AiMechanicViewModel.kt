package com.obdautopro.ai.ui.aimechanic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.AiDiagnosticAnalysis
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AiMechanicUiState(
    val analysis: AiDiagnosticAnalysis? = null,
    val isAnalyzing: Boolean = false,
    val selectedLanguage: AiLanguage = AiLanguage.ENGLISH,
    val storedDtcCount: Int = 0,
    val pendingDtcCount: Int = 0,
    val ecuModulesScanned: Int = 0,
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false
)

class AiMechanicViewModel(
    private val repository: ObdRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val uiState: StateFlow<AiMechanicUiState> = combine(
        repository.aiAnalysis,
        repository.isAnalyzingAi,
        settingsRepository.settings,
        repository.storedDtcs,
        repository.pendingDtcs,
        repository.ecuModuleResults,
        repository.vehicleLinkPhase,
        repository.isDemoMode
    ) { values ->
        val analysis = values[0] as AiDiagnosticAnalysis?
        val analyzing = values[1] as Boolean
        val settings = values[2] as com.obdautopro.ai.data.repository.AppSettings
        @Suppress("UNCHECKED_CAST")
        val stored = values[3] as List<*>
        @Suppress("UNCHECKED_CAST")
        val pending = values[4] as List<*>
        @Suppress("UNCHECKED_CAST")
        val modules = values[5] as List<*>
        val phase = values[6] as VehicleLinkPhase
        val demo = values[7] as Boolean

        AiMechanicUiState(
            analysis = analysis,
            isAnalyzing = analyzing,
            selectedLanguage = settings.aiLanguage,
            storedDtcCount = stored.size,
            pendingDtcCount = pending.size,
            ecuModulesScanned = modules.size,
            linkPhase = phase,
            isDemoMode = demo
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AiMechanicUiState()
    )

    fun selectLanguage(language: AiLanguage) {
        viewModelScope.launch {
            settingsRepository.updateAiLanguage(language)
            if (uiState.value.analysis != null) {
                repository.runAiAnalysis(language)
            }
        }
    }

    fun runAnalysis() {
        repository.runAiAnalysis(uiState.value.selectedLanguage)
    }
}
