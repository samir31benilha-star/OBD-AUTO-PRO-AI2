package com.obdautopro.ai.ui.reports

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.ReportHealthStatus
import com.obdautopro.ai.domain.models.VehicleHealthReport
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.HealthStatusBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors
import com.obdautopro.ai.utils.ReportExporter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val report = state.latestReport

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null && report != null) {
            val res = ReportExporter.writeHealthReportPdfToUri(context, uri, report)
            Toast.makeText(
                context,
                if (res.isSuccess) "PDF Health Report exported" else "PDF export failed: ${res.exceptionOrNull()?.message}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val csvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null && report != null) {
            val csv = ReportExporter.buildHealthReportCsv(report)
            val res = ReportExporter.writeTextToUri(context, uri, csv)
            Toast.makeText(
                context,
                if (res.isSuccess) "CSV Health Report exported" else "CSV export failed: ${res.exceptionOrNull()?.message}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObdColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp)
                .testTag("reports_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Vehicle Health Reports", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("Structured Diagnostics & PDF / CSV Export", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            if (report == null) {
                item {
                    HealthStatusBanner(
                        status = ReportHealthStatus.GRAY,
                        subtitle = "Run Auto Scan All to build a full Vehicle Health Report with module coverage, DTCs, readiness, and sensor snapshot."
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.runAutoScanToGenerateReport() },
                        colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_health_report_button")
                    ) {
                        Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GENERATE REPORT (AUTO SCAN ALL)", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                item {
                    HealthStatusBanner(
                        status = report.healthStatus,
                        subtitle = "Report ${report.reportId} • ${report.vehicleProfile.makeModelYear}"
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { pdfLauncher.launch("OBDAutoPro_${report.reportId}.pdf") },
                            colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_report_pdf_button")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("EXPORT PDF", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { csvLauncher.launch("OBDAutoPro_${report.reportId}.csv") },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_report_csv_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("EXPORT CSV", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                item {
                    ReportBreakdownCard(report)
                }
            }

            if (state.savedHistory.isNotEmpty()) {
                item {
                    Text("SAVED REPORT HISTORY", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary, letterSpacing = 1.sp)
                }
                items(state.savedHistory.take(10), key = { it.reportId + it.generatedAtMs }) { hist ->
                    val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(hist.generatedAtMs))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${hist.reportId} • ${hist.vehicleProfile.makeModelYear}", style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                                val dtcText = if (hist.hasCommunication && hist.dtcScanSucceeded) {
                                    "${hist.checkEngineStatus.storedCount} stored DTCs"
                                } else {
                                    "DTC scan unavailable"
                                }
                                Text("$ts • ${hist.modulesScannedCount}/${hist.totalModulesTarget} ECUs • $dtcText", fontSize = 11.sp, color = ObdColors.TextSecondary)
                            }
                            Surface(shape = RoundedCornerShape(6.dp), color = ObdColors.CardElevated) {
                                Text(hist.healthStatus.name, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = ObdColors.Primary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportBreakdownCard(report: VehicleHealthReport) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Assessment, contentDescription = null, tint = ObdColors.Primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Report Summary", style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
            }
            ReportRow("VIN", report.vehicleProfile.vin.ifBlank { "Unavailable" })
            ReportRow("Manufacturer / Year", "${report.vehicleProfile.manufacturer} / ${report.vehicleProfile.modelYear}")
            ReportRow("Adapter / Protocol", "${report.adapterInfo} • ${report.vehicleProfile.protocolName}")
            ReportRow("ECUs Scanned", "${report.modulesScannedCount}/${report.totalModulesTarget} (${report.modulesNoResponseCount} unreachable)")
            val milFaultText = if (report.hasCommunication && report.dtcScanSucceeded) {
                "${if (report.checkEngineStatus.milOn) "MIL ON" else "MIL OFF"} • Stored ${report.storedDtcs.size} / Pending ${report.pendingDtcs.size} / Perm ${report.permanentDtcs.size}"
            } else {
                "Unavailable (ECU did not respond)"
            }
            ReportRow("MIL & Faults", milFaultText)
            ReportRow("Readiness Verdict", report.checkEngineStatus.emissionsReadyVerdict.ifBlank { "Unavailable" })
            val sensorSummaryText = if (report.hasCommunication) {
                "${report.totalSupportedSensors} supported PIDs captured"
            } else {
                "Unavailable (No ECU communication)"
            }
            ReportRow("Live Sensors", sensorSummaryText)
            if (report.aiSummary.isNotBlank()) {
                ReportRow("AI Summary", report.aiSummary)
            }
        }
    }
}

@Composable
private fun ReportRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary, modifier = Modifier.weight(0.38f))
        Text(value, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = ObdColors.TextPrimary, modifier = Modifier.weight(0.62f))
    }
}
