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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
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
import com.obdautopro.ai.domain.models.MonitorTestStatus
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors
import java.util.Locale

@Composable
fun Mode06Screen(
    viewModel: DiagnosticsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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
                .testTag("mode06_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mode 06 On-Board Monitors", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("Component Thresholds, Misfire Counts & Catalyst Limits", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            item {
                Button(
                    onClick = { viewModel.readMode06() },
                    colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("read_mode06_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("READ MODE 06 TEST RESULTS", fontWeight = FontWeight.Bold)
                }
            }

            if (state.mode06Results.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = ObdColors.TextMuted, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No Mode 06 Data Loaded", style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                            Text("Tap 'READ MODE 06 TEST RESULTS' above when connected to a CAN/OBD-II ECU.", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                        }
                    }
                }
            } else {
                items(state.mode06Results, key = { it.testId + it.rawHex }) { test ->
                    val statusColor = when (test.status) {
                        MonitorTestStatus.PASS -> ObdColors.Success
                        MonitorTestStatus.FAIL -> ObdColors.Danger
                        MonitorTestStatus.INCOMPLETE -> ObdColors.Warning
                        MonitorTestStatus.UNKNOWN -> ObdColors.TextMuted
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, if (test.status == MonitorTestStatus.FAIL) ObdColors.Danger.copy(alpha = 0.6f) else ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(test.testId, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = ObdColors.Primary)
                                Surface(shape = RoundedCornerShape(6.dp), color = statusColor.copy(alpha = 0.16f)) {
                                    Text(test.status.name, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = statusColor, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                            Text(test.testName, style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                            val minStr = test.minLimit?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                            val maxStr = test.maxLimit?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
                            val measStr = String.format(Locale.US, "%.2f", test.measuredValue)
                            Text(
                                text = "Measured: $measStr ${test.unit}  •  Limits: [$minStr .. $maxStr]",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                color = statusColor
                            )
                        }
                    }
                }
            }
        }
    }
}
