package com.obdautopro.ai.data.repository

import com.obdautopro.ai.domain.models.AiDiagnosticAnalysis
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.FreezeFrameData
import com.obdautopro.ai.domain.models.Mode06TestResult
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.VehicleProfile

data class DiagnosticAnalysisInput(
    val vehicleProfile: VehicleProfile,
    val storedDtcs: List<DetectedDtc>,
    val pendingDtcs: List<DetectedDtc>,
    val permanentDtcs: List<DetectedDtc>,
    val checkEngineStatus: CheckEngineStatus,
    val freezeFrameData: FreezeFrameData,
    val mode06Results: List<Mode06TestResult>,
    val moduleResults: List<EcuModuleScanResult>,
    val liveReadings: List<SensorReading>,
    val isDemoMode: Boolean,
    val language: AiLanguage
)

/**
 * Abstraction for AI vehicle diagnostic analysis.
 * Designed so a Firebase AI Logic (Gemini) implementation can be swapped in when Firebase is enabled.
 */
interface AiAnalysisRepository {
    suspend fun analyzeDiagnostics(input: DiagnosticAnalysisInput): AiDiagnosticAnalysis
}
