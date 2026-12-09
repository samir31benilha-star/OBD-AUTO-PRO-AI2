package com.obdautopro.ai.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.obdautopro.ai.domain.models.CheckEngineStatus
import com.obdautopro.ai.domain.models.DtcHistoryEntry
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.ReportHealthStatus
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.domain.models.VehicleProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.diagnosticHistoryDataStore: DataStore<Preferences> by preferencesDataStore(name = "obd_diagnostic_history")

/**
 * Local DataStore persistence for DTC detection/clear events and saved Vehicle Health Reports.
 */
class DiagnosticHistoryStore(private val context: Context) {

    private val DTC_HISTORY_JSON = stringPreferencesKey("dtc_history_json")
    private val REPORTS_SUMMARY_JSON = stringPreferencesKey("health_reports_json")

    val dtcHistory: Flow<List<DtcHistoryEntry>> = context.diagnosticHistoryDataStore.data.map { prefs ->
        parseDtcHistory(prefs[DTC_HISTORY_JSON])
    }

    val savedReportSummaries: Flow<List<VehicleHealthReport>> = context.diagnosticHistoryDataStore.data.map { prefs ->
        parseReportSummaries(prefs[REPORTS_SUMMARY_JSON])
    }

    suspend fun appendDtcEvents(entries: List<DtcHistoryEntry>) {
        if (entries.isEmpty()) return
        context.diagnosticHistoryDataStore.edit { prefs ->
            val current = parseDtcHistory(prefs[DTC_HISTORY_JSON])
            val updated = (entries + current).take(100)
            prefs[DTC_HISTORY_JSON] = serializeDtcHistory(updated)
        }
    }

    suspend fun saveHealthReportSummary(report: VehicleHealthReport) {
        context.diagnosticHistoryDataStore.edit { prefs ->
            val current = parseReportSummaries(prefs[REPORTS_SUMMARY_JSON]).toMutableList()
            current.removeAll { it.reportId == report.reportId }
            current.add(0, report)
            prefs[REPORTS_SUMMARY_JSON] = serializeReportSummaries(current.take(20))
        }
    }

    suspend fun clearAllHistory() {
        context.diagnosticHistoryDataStore.edit { prefs ->
            prefs.remove(DTC_HISTORY_JSON)
            prefs.remove(REPORTS_SUMMARY_JSON)
        }
    }

    private fun serializeDtcHistory(list: List<DtcHistoryEntry>): String {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("code", e.code)
                    put("ecuSource", e.ecuSource)
                    put("statusType", e.statusType.name)
                    put("timestampMs", e.timestampMs)
                    put("action", e.action)
                }
            )
        }
        return arr.toString()
    }

    private fun parseDtcHistory(raw: String?): List<DtcHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DtcHistoryEntry(
                            code = o.optString("code"),
                            ecuSource = o.optString("ecuSource"),
                            statusType = runCatching {
                                DtcStatusType.valueOf(o.optString("statusType"))
                            }.getOrDefault(DtcStatusType.STORED),
                            timestampMs = o.optLong("timestampMs"),
                            action = o.optString("action", "DETECTED")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeReportSummaries(reports: List<VehicleHealthReport>): String {
        val arr = JSONArray()
        reports.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("reportId", r.reportId)
                    put("generatedAtMs", r.generatedAtMs)
                    put("vehicleName", r.vehicleProfile.makeModelYear)
                    put("vin", r.vehicleProfile.vin)
                    put("protocol", r.vehicleProfile.protocolName)
                    put("adapterInfo", r.adapterInfo)
                    put("healthStatus", r.healthStatus.name)
                    put("totalModulesTarget", r.totalModulesTarget)
                    put("modulesScannedCount", r.modulesScannedCount)
                    put("modulesUnsupportedCount", r.modulesUnsupportedCount)
                    put("modulesNoResponseCount", r.modulesNoResponseCount)
                    put("totalSupportedSensors", r.totalSupportedSensors)
                    put("storedCount", r.storedDtcs.size)
                    put("pendingCount", r.pendingDtcs.size)
                    put("permanentCount", r.permanentDtcs.size)
                    put("milOn", r.checkEngineStatus.milOn)
                    put("verdict", r.checkEngineStatus.emissionsReadyVerdict)
                    put("aiSummary", r.aiSummary)
                    put("isDemo", r.isDemo)
                }
            )
        }
        return arr.toString()
    }

    private fun parseReportSummaries(raw: String?): List<VehicleHealthReport> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val stored = o.optInt("storedCount", 0)
                    val pending = o.optInt("pendingCount", 0)
                    val perm = o.optInt("permanentCount", 0)
                    add(
                        VehicleHealthReport(
                            reportId = o.optString("reportId"),
                            generatedAtMs = o.optLong("generatedAtMs"),
                            vehicleProfile = VehicleProfile(
                                vin = o.optString("vin"),
                                makeModelYear = o.optString("vehicleName", "Vehicle"),
                                protocolName = o.optString("protocol", "")
                            ),
                            adapterInfo = o.optString("adapterInfo"),
                            healthStatus = runCatching {
                                ReportHealthStatus.valueOf(o.optString("healthStatus"))
                            }.getOrDefault(ReportHealthStatus.GRAY),
                            totalModulesTarget = o.optInt("totalModulesTarget"),
                            modulesScannedCount = o.optInt("modulesScannedCount"),
                            modulesUnsupportedCount = o.optInt("modulesUnsupportedCount"),
                            modulesNoResponseCount = o.optInt("modulesNoResponseCount"),
                            totalSupportedSensors = o.optInt("totalSupportedSensors"),
                            checkEngineStatus = CheckEngineStatus(
                                milOn = o.optBoolean("milOn"),
                                storedCount = stored,
                                pendingCount = pending,
                                permanentCount = perm,
                                emissionsReadyVerdict = o.optString("verdict")
                            ),
                            aiSummary = o.optString("aiSummary"),
                            isDemo = o.optBoolean("isDemo", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
