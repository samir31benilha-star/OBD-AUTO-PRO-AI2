package com.obdautopro.ai.ui.ecuio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.domain.models.EcuIoCategory
import com.obdautopro.ai.domain.models.EcuIoParameter
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class EcuIoUiState(
    val parameters: List<EcuIoParameter> = emptyList(),
    val selectedCategory: EcuIoCategory? = null,
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false
)

class EcuIoMonitorViewModel(
    private val repository: ObdRepository
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<EcuIoCategory?>(null)

    val uiState: StateFlow<EcuIoUiState> = combine(
        repository.ecuIoParameters,
        selectedCategory,
        repository.vehicleLinkPhase,
        repository.isDemoMode
    ) { params, category, phase, demo ->
        val filtered = if (category == null) params else params.filter { it.category == category }
        EcuIoUiState(
            parameters = filtered,
            selectedCategory = category,
            linkPhase = phase,
            isDemoMode = demo
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = EcuIoUiState()
    )

    fun refreshIoMonitor() {
        repository.refreshEcuIoMonitor()
    }

    fun selectCategory(category: EcuIoCategory?) {
        selectedCategory.value = category
    }
}
