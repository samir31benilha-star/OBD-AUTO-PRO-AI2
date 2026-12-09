package com.obdautopro.ai.ui.ecuio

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.EcuIoCategory
import com.obdautopro.ai.domain.models.EcuIoParameter
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.components.SensorAvailabilityBadge
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors

@Composable
fun EcuIoMonitorScreen(
    viewModel: EcuIoMonitorViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        if (state.parameters.isEmpty()) {
            viewModel.refreshIoMonitor()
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
                .testTag("ecu_io_monitor_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ECU Input / Output Monitor", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("Read-Only Digital, Analog, Actuator Feedback & UDS DIDs", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            // Safety Notice: Read-Only Mode
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObdColors.PrimaryContainer,
                    border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = ObdColors.Primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "READ-ONLY SAFETY MODE: Bidirectional actuator activation & UDS write services (0x2F / 0x2E) are safely disabled.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObdColors.TextPrimary
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = { viewModel.refreshIoMonitor() },
                    colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("refresh_ecu_io_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("REFRESH ECU INPUTS & UDS DIDs", fontWeight = FontWeight.Bold)
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.selectedCategory == null,
                            onClick = { viewModel.selectCategory(null) },
                            label = { Text("All (${state.parameters.size})") }
                        )
                    }
                    items(EcuIoCategory.entries) { cat ->
                        FilterChip(
                            selected = state.selectedCategory == cat,
                            onClick = { viewModel.selectCategory(if (state.selectedCategory == cat) null else cat) },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }

            if (state.parameters.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.SettingsInputComponent, contentDescription = null, tint = ObdColors.TextMuted, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No ECU I/O signals loaded yet", style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                            Text("Connect an adapter or tap Refresh above.", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                        }
                    }
                }
            } else {
                items(state.parameters, key = { it.id }) { param ->
                    EcuIoParameterCard(param)
                }
            }
        }
    }
}

@Composable
private fun EcuIoParameterCard(param: EcuIoParameter) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth().testTag("ecu_io_card_${param.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(6.dp), color = ObdColors.CardElevated) {
                        Text(
                            text = param.identifier,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = ObdColors.Primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(6.dp), color = ObdColors.CardElevated) {
                        Text(
                            text = if (param.isStandardObd) "STANDARD OBD" else "MANUFACTURER UDS",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = ObdColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                SensorAvailabilityBadge(availability = param.availability)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(param.name, style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                    Text("${param.ecuModule} • ${param.category.label}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.TextMuted)
                }
                Text(
                    text = if (param.unit.isNotBlank() && param.currentValue != "Unsupported" && param.currentValue != "Not Tested") {
                        "${param.currentValue} ${param.unit}"
                    } else param.currentValue,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = ObdColors.TextPrimary
                )
            }

            if (param.note.isNotBlank()) {
                Text(param.note, style = MaterialTheme.typography.bodyMedium, fontSize = 11.sp, color = ObdColors.TextSecondary)
            }
        }
    }
}
