package com.obdautopro.ai.ui.sensors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.data.repository.AppSettings
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.domain.models.DataSourceType
import com.obdautopro.ai.domain.models.FuelLevelDiagnosticSnapshot
import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.PidCategory
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorFilterMode
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.SensorSample
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.utils.ReportExporter
import com.obdautopro.ai.utils.UnitSystem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LiveDataUiState(
    val allReadings: List<SensorReading> = emptyList(),
    val filteredReadings: List<SensorReading> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: PidCategory? = null,
    val showFavoritesOnly: Boolean = false,
    val filterMode: SensorFilterMode = SensorFilterMode.ALL,
    val matchedOemProfile: OemManufacturerProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
    val favoritePids: Set<String> = emptySet(),
    val dashboardPids: Set<String> = AppSettings.DEFAULT_DASHBOARD_PIDS,
    val selectedChartPids: Set<String> = setOf("010C", "010D"),
    val compactLayout: Boolean = false,
    val showDigitalGaugeView: Boolean = false,
    val isPollingPaused: Boolean = false,
    val isRecording: Boolean = false,
    val recordedSamplesCount: Int = 0,
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false,
    val pollingIntervalMs: Long = 500L,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val statusMessage: String? = null,
    val fuelDiagnostic: FuelLevelDiagnosticSnapshot = FuelLevelDiagnosticSnapshot()
)

private data class LiveRepoBundle(
    val readingsMap: Map<String, SensorReading>,
    val catalogPids: List<ObdPid>,
    val matchedOemProfile: OemManufacturerProfile,
    val phase: VehicleLinkPhase,
    val demo: Boolean,
    val paused: Boolean,
    val statusMsg: String?,
    val fuelDiagnostic: FuelLevelDiagnosticSnapshot
)

private data class LiveUiFilterBundle(
    val query: String,
    val cat: PidCategory?,
    val favOnly: Boolean,
    val filterMode: SensorFilterMode,
    val chartPids: Set<String>,
    val gaugeView: Boolean,
    val recording: Boolean,
    val recordedMap: Map<String, List<SensorSample>>
)

class LiveDataViewModel(
    private val repository: ObdRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow<PidCategory?>(null)
    private val showFavoritesOnly = MutableStateFlow(false)
    private val filterMode = MutableStateFlow(SensorFilterMode.ALL)
    private val selectedChartPids = MutableStateFlow(setOf("010C", "010D"))
    private val showDigitalGaugeView = MutableStateFlow(false)
    private val isRecording = MutableStateFlow(false)
    private val recordedSamples = MutableStateFlow<Map<String, List<SensorSample>>>(emptyMap())

    private val repoBundleFlow = combine(
        repository.sensorReadings,
        repository.catalogPids,
        repository.matchedOemProfile,
        repository.vehicleLinkPhase,
        repository.isDemoMode,
        repository.isPollingPaused,
        repository.diagnosticActionStatus,
        repository.fuelLevelDiagnostic
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val readings = values[0] as Map<String, SensorReading>
        @Suppress("UNCHECKED_CAST")
        val catalog = values[1] as List<ObdPid>
        val oemProfile = values[2] as OemManufacturerProfile
        val phase = values[3] as VehicleLinkPhase
        val demo = values[4] as Boolean
        val paused = values[5] as Boolean
        val statusMsg = values[6] as String?
        val fuelDiag = values[7] as FuelLevelDiagnosticSnapshot
        LiveRepoBundle(readings, catalog, oemProfile, phase, demo, paused, statusMsg, fuelDiag)
    }

    private val filterBundleFlow = combine(
        searchQuery,
        selectedCategory,
        showFavoritesOnly,
        filterMode,
        selectedChartPids,
        showDigitalGaugeView,
        isRecording,
        recordedSamples
    ) { values ->
        val query = values[0] as String
        val cat = values[1] as PidCategory?
        val favOnly = values[2] as Boolean
        val mode = values[3] as SensorFilterMode
        @Suppress("UNCHECKED_CAST")
        val chartPids = values[4] as Set<String>
        val gaugeView = values[5] as Boolean
        val recording = values[6] as Boolean
        @Suppress("UNCHECKED_CAST")
        val recordedMap = values[7] as Map<String, List<SensorSample>>
        LiveUiFilterBundle(query, cat, favOnly, mode, chartPids, gaugeView, recording, recordedMap)
    }

    val uiState: StateFlow<LiveDataUiState> = combine(
        repoBundleFlow,
        filterBundleFlow,
        settingsRepository.settings
    ) { repo, ui, settings ->
        if (ui.recording) {
            appendRecordingSnapshot(repo.readingsMap)
        }

        val catalog = (repo.catalogPids + ObdPidRegistry.ALL_EXTENSIBLE_PIDS).distinctBy { it.code }
        val ordered = catalog.map { pid ->
            repo.readingsMap[pid.code] ?: SensorReading(
                pid = pid,
                availability = if (pid.isManufacturerSpecific) {
                    SensorAvailability.OEM_DATA_REQUIRED
                } else {
                    SensorAvailability.NOT_YET_TESTED
                },
                dataSource = if (pid.isManufacturerSpecific) {
                    DataSourceType.MANUFACTURER_UDS
                } else {
                    DataSourceType.STANDARD_OBD
                }
            )
        }

        val q = ui.query.trim().uppercase()
        val filtered = ordered.filter { r ->
            val matchesQuery = q.isEmpty() ||
                r.pid.name.uppercase().contains(q) ||
                r.pid.code.contains(q) ||
                r.pid.category.displayName.uppercase().contains(q) ||
                r.ecuSource.uppercase().contains(q)
            val matchesCat = ui.cat == null || r.pid.category == ui.cat
            val matchesFav = !ui.favOnly || settings.favoritePids.contains(r.pid.code)
            val matchesMode = when (ui.filterMode) {
                SensorFilterMode.ALL -> true
                SensorFilterMode.SUPPORTED -> r.availability == SensorAvailability.SUPPORTED
                SensorFilterMode.UNSUPPORTED -> r.availability == SensorAvailability.UNSUPPORTED_BY_ECU ||
                    r.availability == SensorAvailability.OEM_DATA_REQUIRED ||
                    r.availability == SensorAvailability.DEFINITION_REQUIRED
                SensorFilterMode.OEM -> r.pid.isManufacturerSpecific ||
                    r.dataSource == DataSourceType.MANUFACTURER_UDS ||
                    r.dataSource == DataSourceType.KWP2000_OEM
                SensorFilterMode.NO_RESPONSE -> r.availability == SensorAvailability.NO_RESPONSE ||
                    r.availability == SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION ||
                    r.availability == SensorAvailability.TIMEOUT ||
                    r.availability == SensorAvailability.INVALID_RESPONSE ||
                    r.availability == SensorAvailability.ADAPTER_ERROR
            }
            matchesQuery && matchesCat && matchesFav && matchesMode
        }

        LiveDataUiState(
            allReadings = ordered,
            filteredReadings = filtered,
            searchQuery = ui.query,
            selectedCategory = ui.cat,
            showFavoritesOnly = ui.favOnly,
            filterMode = ui.filterMode,
            matchedOemProfile = repo.matchedOemProfile,
            favoritePids = settings.favoritePids,
            dashboardPids = settings.dashboardPids,
            selectedChartPids = ui.chartPids,
            compactLayout = settings.compactLiveLayout,
            showDigitalGaugeView = ui.gaugeView,
            isPollingPaused = repo.paused,
            isRecording = ui.recording,
            recordedSamplesCount = ui.recordedMap.values.sumOf { it.size },
            linkPhase = repo.phase,
            isDemoMode = repo.demo,
            pollingIntervalMs = settings.pollingIntervalMs,
            unitSystem = settings.unitSystem,
            statusMessage = repo.statusMsg,
            fuelDiagnostic = repo.fuelDiagnostic
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LiveDataUiState()
    )

    private fun appendRecordingSnapshot(readingsMap: Map<String, SensorReading>) {
        val current = recordedSamples.value.toMutableMap()
        readingsMap.values.forEach { r ->
            if (r.availability == SensorAvailability.SUPPORTED && r.value != null) {
                val list = current[r.pid.code].orEmpty()
                if (list.lastOrNull()?.timestampMs != r.timestampMs) {
                    current[r.pid.code] = (list + SensorSample(r.timestampMs, r.value)).takeLast(500)
                }
            }
        }
        recordedSamples.value = current
    }

    fun setPollingInterval(intervalMs: Long) {
        viewModelScope.launch { settingsRepository.updatePollingInterval(intervalMs) }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectCategory(category: PidCategory?) {
        selectedCategory.value = category
    }

    fun toggleFavoritesOnly() {
        showFavoritesOnly.value = !showFavoritesOnly.value
    }

    fun selectFilterMode(mode: SensorFilterMode) {
        filterMode.value = mode
    }

    fun toggleFavoritePid(code: String) {
        viewModelScope.launch {
            settingsRepository.toggleFavoritePid(code)
            syncPriorityPids()
        }
    }

    fun toggleDashboardPid(code: String) {
        viewModelScope.launch {
            settingsRepository.toggleDashboardPid(code)
            syncPriorityPids()
        }
    }

    fun toggleChartPid(code: String) {
        val current = selectedChartPids.value.toMutableSet()
        if (!current.add(code)) {
            current.remove(code)
        } else if (current.size > 4) {
            current.remove(current.first())
        }
        selectedChartPids.value = current
        syncPriorityPids()
    }

    fun toggleCompactLayout() {
        viewModelScope.launch {
            settingsRepository.updateCompactLiveLayout(!uiState.value.compactLayout)
        }
    }

    fun toggleGaugeView() {
        showDigitalGaugeView.value = !showDigitalGaugeView.value
    }

    fun togglePauseResume() {
        repository.toggleLivePollingPause()
    }

    fun toggleRecording() {
        val next = !isRecording.value
        if (next) {
            recordedSamples.value = emptyMap()
        }
        isRecording.value = next
    }

    fun scanAllAvailableSensors() {
        repository.triggerOemSensorDiscovery()
    }

    fun rediscoverSensors() {
        repository.rediscoverSensors()
    }

    fun verifyFuelLevelNow() {
        repository.verifyFuelLevelNow()
    }

    fun buildCsvExportContent(): String {
        return ReportExporter.buildLiveDataRecordingCsv(
            readings = uiState.value.allReadings,
            recordedSamples = recordedSamples.value
        )
    }

    private fun syncPriorityPids() {
        val wantedCodes = (selectedChartPids.value + uiState.value.dashboardPids + uiState.value.favoritePids)
        val pids = (uiState.value.allReadings.map { it.pid } + ObdPidRegistry.ALL_STANDARD_PIDS)
            .distinctBy { it.code }
            .filter { it.code in wantedCodes }
        if (pids.isNotEmpty()) {
            repository.setLivePriorityPids(pids)
        }
    }
}
