package com.obdautopro.ai.ui.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.TripSession
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.utils.UnitSystem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class TripUiState(
    val tripSession: TripSession = TripSession(),
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false,
    val unitSystem: UnitSystem = UnitSystem.METRIC
)

class TripViewModel(
    private val repository: ObdRepository,
    settingsRepository: SettingsRepository
) : ViewModel() {

    val uiState: StateFlow<TripUiState> = combine(
        repository.tripSession,
        repository.vehicleLinkPhase,
        repository.isDemoMode,
        settingsRepository.settings
    ) { trip, phase, demo, settings ->
        TripUiState(
            tripSession = trip,
            linkPhase = phase,
            isDemoMode = demo,
            unitSystem = settings.unitSystem
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TripUiState()
    )

    fun resetTrip() = repository.resetTrip()
}
