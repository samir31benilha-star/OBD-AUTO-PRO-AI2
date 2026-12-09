package com.obdautopro.ai.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.repository.AppSettings
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.AutoConnectState
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.domain.models.ConnectionLogEntry
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.domain.usecases.ToggleDemoModeUseCase
import com.obdautopro.ai.utils.UnitSystem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val isDemoMode: Boolean = false,
    val matchedOemProfile: OemManufacturerProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
    val autoConnectState: AutoConnectState = AutoConnectState(),
    val logs: List<ConnectionLogEntry> = emptyList(),
    val savedProfiles: List<VehicleProfile> = emptyList()
)

class SettingsViewModel(
    private val repository: ObdRepository,
    private val settingsRepository: SettingsRepository,
    private val toggleDemoModeUseCase: ToggleDemoModeUseCase
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        repository.isDemoMode,
        repository.matchedOemProfile,
        repository.autoConnectState,
        repository.connectionLogs,
        repository.savedProfiles
    ) { values ->
        val settings = values[0] as AppSettings
        val demo = values[1] as Boolean
        val oem = values[2] as OemManufacturerProfile
        val autoConn = values[3] as AutoConnectState
        @Suppress("UNCHECKED_CAST")
        val logs = values[4] as List<ConnectionLogEntry>
        @Suppress("UNCHECKED_CAST")
        val profiles = values[5] as List<VehicleProfile>
        SettingsUiState(
            settings = settings,
            isDemoMode = demo,
            matchedOemProfile = oem,
            autoConnectState = autoConn,
            logs = logs,
            savedProfiles = profiles
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun setDemoMode(enabled: Boolean) = toggleDemoModeUseCase(enabled)

    fun setAiLanguage(language: AiLanguage) {
        viewModelScope.launch { settingsRepository.updateAiLanguage(language) }
    }

    fun setUnitSystem(system: UnitSystem) {
        viewModelScope.launch { settingsRepository.updateUnitSystem(system) }
    }

    fun setManufacturerProfile(profile: ManufacturerProfile) {
        viewModelScope.launch { settingsRepository.updateManufacturerProfile(profile) }
    }

    fun selectOemProfile(profileId: String) {
        viewModelScope.launch {
            settingsRepository.updateMatchedOemProfileId(profileId)
            repository.selectManualOemProfile(profileId)
        }
    }

    fun forgetTrustedAdapter() {
        viewModelScope.launch {
            settingsRepository.clearTrustedAdapter()
            repository.forgetTrustedAdapter()
        }
    }

    fun setEcuTimeout(timeoutMs: Long) {
        viewModelScope.launch { settingsRepository.updateEcuTimeout(timeoutMs) }
    }

    fun setPollingInterval(intervalMs: Long) {
        viewModelScope.launch { settingsRepository.updatePollingInterval(intervalMs) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.updateAutoReconnect(enabled) }
    }

    fun saveVehicleProfile(name: String, model: String, fuel: String, vin: String) {
        viewModelScope.launch {
            settingsRepository.updateVehicleProfile(name, model, fuel, vin)
            repository.updateManualVehicleProfile(
                VehicleProfile(
                    id = vin.ifBlank { "manual" },
                    name = name.ifBlank { "Primary Vehicle" },
                    vin = vin.trim().uppercase(),
                    makeModelYear = model.ifBlank { "OBD-II Vehicle" },
                    fuelType = fuel.ifBlank { "Gasoline" },
                    isManualOverride = true
                )
            )
        }
    }

    fun selectSavedProfile(profile: VehicleProfile) {
        viewModelScope.launch {
            settingsRepository.updateVehicleProfile(profile.name, profile.makeModelYear, profile.fuelType, profile.vin)
            repository.updateManualVehicleProfile(profile)
        }
    }

    fun saveWifiDefaults(host: String, port: Int) {
        viewModelScope.launch { settingsRepository.updateWifiConfig(host, port) }
    }

    fun saveBleConfig(config: BleAdapterConfig) {
        viewModelScope.launch { settingsRepository.updateBleConfig(config) }
    }

    fun clearLogs() = repository.clearLogs()
}
