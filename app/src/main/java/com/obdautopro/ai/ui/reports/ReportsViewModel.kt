package com.obdautopro.ai.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ReportsUiState(
    val latestReport: VehicleHealthReport? = null,
    val savedHistory: List<VehicleHealthReport> = emptyList(),
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false
)

class ReportsViewModel(
    private val repository: ObdRepository
) : ViewModel() {

    val uiState: StateFlow<ReportsUiState> = combine(
        repository.latestHealthReport,
        repository.savedReportSummaries,
        repository.vehicleLinkPhase,
        repository.isDemoMode
    ) { latest, history, phase, demo ->
        ReportsUiState(
            latestReport = latest,
            savedHistory = history,
            linkPhase = phase,
            isDemoMode = demo
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReportsUiState()
    )

    fun runAutoScanToGenerateReport() {
        repository.runAutoScanAll()
    }
}
