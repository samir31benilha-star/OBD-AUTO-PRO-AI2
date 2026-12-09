package com.obdautopro.ai.ui.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.obdautopro.ai.data.obd.DtcDatabase
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.ClearDtcResult
import com.obdautopro.ai.domain.models.ClearDtcStatus
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticSession
import com.obdautopro.ai.domain.models.DtcHistoryEntry
import com.obdautopro.ai.domain.models.DtcInfo
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.domain.usecases.SendDiagnosticCommandUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DiagnosticsUiState(
    val session: DiagnosticSession = DiagnosticSession(),
    val ecuState: EcuState = EcuState.Disconnected,
    val linkPhase: VehicleLinkPhase = VehicleLinkPhase.DISCONNECTED,
    val isDemoMode: Boolean = false,
    val storedDtcs: List<DetectedDtc> = emptyList(),
    val pendingDtcs: List<DetectedDtc> = emptyList(),
    val permanentDtcs: List<DetectedDtc> = emptyList(),
    val checkEngineStatus: CheckEngineStatus = CheckEngineStatus(),
    val freezeFrameData: FreezeFrameData = FreezeFrameData(),
    val mode06Results: List<Mode06TestResult> = emptyList(),
    val dtcHistory: List<DtcHistoryEntry> = emptyList(),
    val dtcSearchQuery: String = "",
    val dtcSearchResults: List<DtcInfo> = DtcDatabase.allEntries(),
    val commandInput: String = "ATI",
    val commandHistory: List<String> = emptyList(),
    val isSendingCommand: Boolean = false,
    val actionStatus: String? = null,
    val clearDtcStatus: ClearDtcStatus = ClearDtcStatus.IDLE,
    val lastClearDtcResult: ClearDtcResult? = null
)

class DiagnosticsViewModel(
    private val repository: ObdRepository,
    private val sendCommandUseCase: SendDiagnosticCommandUseCase
) : ViewModel() {

    private val commandInput = MutableStateFlow("ATI")
    private val commandHistory = MutableStateFlow<List<String>>(emptyList())
    private val isSending = MutableStateFlow(false)
    private val dtcSearchQuery = MutableStateFlow("")

    val uiState: StateFlow<DiagnosticsUiState> = combine(
        repository.diagnosticSession,
        repository.ecuState,
        repository.vehicleLinkPhase,
        repository.isDemoMode,
        repository.storedDtcs,
        repository.pendingDtcs,
        repository.permanentDtcs,
        repository.checkEngineStatus,
        repository.freezeFrameData,
        repository.mode06Results,
        repository.dtcHistory,
        dtcSearchQuery,
        commandInput,
        commandHistory,
        isSending,
        repository.diagnosticActionStatus,
        repository.clearDtcStatus,
        repository.lastClearDtcResult
    ) { values ->
        val session = values[0] as DiagnosticSession
        val ecu = values[1] as EcuState
        val phase = values[2] as VehicleLinkPhase
        val demo = values[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val stored = values[4] as List<DetectedDtc>
        @Suppress("UNCHECKED_CAST")
        val pending = values[5] as List<DetectedDtc>
        @Suppress("UNCHECKED_CAST")
        val permanent = values[6] as List<DetectedDtc>
        val ce = values[7] as CheckEngineStatus
        val ff = values[8] as FreezeFrameData
        @Suppress("UNCHECKED_CAST")
        val m06 = values[9] as List<Mode06TestResult>
        @Suppress("UNCHECKED_CAST")
        val historyEntries = values[10] as List<DtcHistoryEntry>
        val searchQ = values[11] as String
        val input = values[12] as String
        @Suppress("UNCHECKED_CAST")
        val history = values[13] as List<String>
        val sending = values[14] as Boolean
        val statusMsg = values[15] as String?
        val clearStatus = values[16] as ClearDtcStatus
        val clearResult = values[17] as ClearDtcResult?

        DiagnosticsUiState(
            session = session,
            ecuState = ecu,
            linkPhase = phase,
            isDemoMode = demo,
            storedDtcs = stored,
            pendingDtcs = pending,
            permanentDtcs = permanent,
            checkEngineStatus = ce,
            freezeFrameData = ff,
            mode06Results = m06,
            dtcHistory = historyEntries,
            dtcSearchQuery = searchQ,
            dtcSearchResults = DtcDatabase.search(searchQ),
            commandInput = input,
            commandHistory = history,
            isSendingCommand = sending,
            actionStatus = statusMsg,
            clearDtcStatus = clearStatus,
            lastClearDtcResult = clearResult
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DiagnosticsUiState()
    )

    fun readAllDtcs() = repository.readAllDtcsAndCheckEngine()

    fun clearDtcs() = repository.clearStoredAndPendingDtcs()

    fun readFreezeFrame() = repository.readFreezeFrame()

    fun readMode06() = repository.readMode06()

    fun updateDtcSearch(query: String) {
        dtcSearchQuery.value = query
    }

    fun updateCommandInput(value: String) {
        commandInput.value = value.uppercase()
    }

    fun sendCommand() {
        val cmd = commandInput.value.trim()
        if (cmd.isEmpty() || isSending.value) return

        viewModelScope.launch {
            isSending.value = true
            val result = sendCommandUseCase(cmd)
            val entry = if (result.isSuccess) {
                "> $cmd\n${result.getOrThrow()}"
            } else {
                "> $cmd\nERROR: ${result.exceptionOrNull()?.message}"
            }
            commandHistory.value = (commandHistory.value + entry).takeLast(20)
            isSending.value = false
        }
    }
}
