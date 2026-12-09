package com.obdautopro.ai.ui.diagnostics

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.ReadinessMonitor
import com.obdautopro.ai.domain.models.ReadinessStatus
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors

@Composable
fun CheckEngineScreen(
    viewModel: DiagnosticsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ce = state.checkEngineStatus
    val milColor = if (ce.milOn) ObdColors.Danger else ObdColors.Success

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
                .testTag("check_engine_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Check Engine Monitor", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("MIL Status (0101), DTC Counts & Emissions Readiness", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            item {
                Button(
                    onClick = { viewModel.readAllDtcs() },
                    colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("refresh_check_engine_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("SCAN MIL & EMISSIONS READINESS", fontWeight = FontWeight.Bold)
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, milColor.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (ce.milOn) Icons.Default.Warning else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = milColor,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (ce.milOn) "CHECK ENGINE LIGHT: ON (MIL ACTIVE)" else "CHECK ENGINE LIGHT: OFF",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = milColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (ce.isCompressionIgnition) "Ignition Type: Compression (Diesel)" else "Ignition Type: Spark (Gasoline / Hybrid)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ObdColors.TextSecondary
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            CeStatTile("Stored", ce.storedCount.toString(), Modifier.weight(1f))
                            CeStatTile("Pending", ce.pendingCount.toString(), Modifier.weight(1f))
                            CeStatTile("Permanent", ce.permanentCount.toString(), Modifier.weight(1f))
                            CeStatTile("Freeze Fr.", if (ce.freezeFrameAvailable) "YES" else "NO", Modifier.weight(1f))
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ce.isEmissionsReady) ObdColors.SuccessContainer else ObdColors.WarningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Emissions Test Verdict: ${ce.emissionsReadyVerdict}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (ce.isEmissionsReady) ObdColors.Success else ObdColors.Warning,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            item {
                Text("I/M EMISSIONS READINESS MONITORS", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary, letterSpacing = 1.sp)
            }

            if (ce.monitors.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No readiness monitor data loaded yet. Tap 'SCAN MIL & EMISSIONS READINESS' above.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObdColors.TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(ce.monitors, key = { it.name }) { monitor ->
                    ReadinessMonitorRow(monitor)
                }
            }
        }
    }
}

@Composable
private fun CeStatTile(label: String, value: String, modifier: Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = ObdColors.CardElevated) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, color = ObdColors.TextPrimary, fontSize = 15.sp)
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = ObdColors.TextSecondary)
        }
    }
}

@Composable
private fun ReadinessMonitorRow(monitor: ReadinessMonitor) {
    val color = when (monitor.status) {
        ReadinessStatus.READY -> ObdColors.Success
        ReadinessStatus.NOT_READY -> ObdColors.Warning
        ReadinessStatus.UNSUPPORTED -> ObdColors.TextMuted
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(monitor.name, style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                Text(if (monitor.isContinuous) "Continuous Monitor" else "Non-Continuous Trip Monitor", fontSize = 11.sp, color = ObdColors.TextMuted)
            }
            Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.16f)) {
                Text(
                    text = monitor.status.label,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = color,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
