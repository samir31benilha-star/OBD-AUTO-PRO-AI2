package com.obdautopro.ai.ui.diagnostics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.ClearDtcResult
import com.obdautopro.ai.domain.models.ClearDtcStatus
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DtcInfo
import com.obdautopro.ai.domain.models.DtcSeverity
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    val allDetected = state.storedDtcs + state.pendingDtcs + state.permanentDtcs

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObdColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("DTC Fault Diagnostics", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("Modes 03 / 07 / 0A / 04 • Searchable P/B/C/U Database", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            // Read & Clear Controls
            item {
                val isClearing = state.clearDtcStatus.isInProgress
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { viewModel.readAllDtcs() },
                                enabled = !isClearing,
                                colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("read_all_dtcs_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("READ DTCs", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showClearConfirmDialog = true },
                                enabled = !isClearing,
                                border = BorderStroke(1.dp, if (isClearing) ObdColors.CardBorder else ObdColors.Danger),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ObdColors.Danger),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("clear_dtcs_button")
                            ) {
                                if (isClearing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ObdColors.Primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("CLEARING...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("CLEAR DTCs (04)", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DtcCountTile("Stored (03)", state.storedDtcs.size, if (state.storedDtcs.isEmpty()) ObdColors.Success else ObdColors.Danger, Modifier.weight(1f))
                            DtcCountTile("Pending (07)", state.pendingDtcs.size, if (state.pendingDtcs.isEmpty()) ObdColors.Success else ObdColors.Warning, Modifier.weight(1f))
                            DtcCountTile("Permanent (0A)", state.permanentDtcs.size, if (state.permanentDtcs.isEmpty()) ObdColors.TextMuted else ObdColors.Danger, Modifier.weight(1f))
                        }

                        if (state.permanentDtcs.isNotEmpty()) {
                            Text(
                                text = "Note: Permanent DTCs (Mode 0A) cannot be erased by Mode 04 scan tools; the ECU clears them automatically after the underlying fault passes its drive-cycle monitor.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObdColors.Warning
                            )
                        }

                        if (state.clearDtcStatus != ClearDtcStatus.IDLE || state.lastClearDtcResult != null) {
                            ClearDtcStatusBanner(
                                status = state.clearDtcStatus,
                                result = state.lastClearDtcResult,
                                fallbackStatusMessage = state.actionStatus
                            )
                        } else {
                            state.actionStatus?.let {
                                Text(it, style = MaterialTheme.typography.labelMedium, color = ObdColors.Primary)
                            }
                        }
                    }
                }
            }

            if (allDetected.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No Stored, Pending, or Permanent DTCs loaded. Tap 'READ DTCs' above while connected to the vehicle ECU (or run Auto Scan All).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObdColors.TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(allDetected, key = { "${it.code}_${it.statusType.name}_${it.ecuSource}" }) { dtc ->
                    DetectedDtcCard(dtc)
                }
            }

            // Searchable DTC Database
            item {
                Text("DTC KNOWLEDGE DATABASE (P / B / C / U)", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary, letterSpacing = 1.sp)
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = state.dtcSearchQuery,
                    onValueChange = { viewModel.updateDtcSearch(it) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    label = { Text("Search code or symptom (e.g. P0171, C0035, U0100)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dtc_search_input")
                )
            }

            items(state.dtcSearchResults.take(12), key = { it.code }) { info ->
                DtcReferenceCard(info)
            }

            // Diagnostic History
            if (state.dtcHistory.isNotEmpty()) {
                item {
                    Text("RECENT DIAGNOSTIC HISTORY", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary, letterSpacing = 1.sp)
                }
                items(state.dtcHistory.take(8)) { h ->
                    val ts = SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(h.timestampMs))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObdColors.CardSurface,
                        border = BorderStroke(1.dp, ObdColors.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${h.action}: ${h.code} (${h.statusType.label})", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = ObdColors.TextPrimary)
                            Text(ts, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = ObdColors.TextMuted)
                        }
                    }
                }
            }

            // Preserved ELM327 Command Console
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Terminal, contentDescription = null, tint = ObdColors.Primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("ELM327 Command Console", style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = state.commandInput,
                                onValueChange = { viewModel.updateCommandInput(it) },
                                label = { Text("AT / PID Command") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("elm_command_input")
                            )
                            Button(
                                onClick = { viewModel.sendCommand() },
                                enabled = !state.isSendingCommand,
                                colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                                modifier = Modifier.height(54.dp).testTag("send_elm_command_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", modifier = Modifier.size(18.dp))
                            }
                        }

                        if (state.commandHistory.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObdColors.Background,
                                border = BorderStroke(1.dp, ObdColors.CardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.commandHistory.forEach { block ->
                                        Text(block, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = ObdColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = ObdColors.CardSurface,
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = ObdColors.Danger) },
            title = { Text("Clear Trouble Codes (Mode 04)?", color = ObdColors.TextPrimary) },
            text = {
                Text(
                    "Clearing DTCs resets Emissions Readiness Monitors and turns off the Check Engine Light until faults recur. Permanent DTCs (Mode 0A) CANNOT be erased by scan tools and will remain until the ECU verifies repair. Automatic rescan runs immediately after Mode 04.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        viewModel.clearDtcs()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Danger)
                ) {
                    Text("Confirm Clear & Rescan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel", color = ObdColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ClearDtcStatusBanner(
    status: ClearDtcStatus,
    result: ClearDtcResult?,
    fallbackStatusMessage: String?
) {
    // Success green ONLY on confirmed post-clear Mode 04 + verification pass
    val (accent, bg, icon) = when (status) {
        ClearDtcStatus.CLEARED_CONFIRMED -> Triple(ObdColors.Success, ObdColors.SuccessContainer, Icons.Default.CheckCircle)
        ClearDtcStatus.CHECKING_CONNECTION,
        ClearDtcStatus.SENDING_MODE_04,
        ClearDtcStatus.ECU_ACCEPTED,
        ClearDtcStatus.VERIFYING -> Triple(ObdColors.Primary, ObdColors.PrimaryContainer, Icons.Default.Refresh)
        ClearDtcStatus.NOT_CONFIRMED -> Triple(ObdColors.Warning, ObdColors.WarningContainer, Icons.Default.Warning)
        ClearDtcStatus.ECU_REJECTED,
        ClearDtcStatus.TIMEOUT,
        ClearDtcStatus.NO_COMMUNICATION -> Triple(ObdColors.Danger, ObdColors.DangerContainer, Icons.Default.Error)
        ClearDtcStatus.IDLE -> Triple(ObdColors.Primary, ObdColors.CardElevated, Icons.Default.Refresh)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().testTag("clear_dtc_status_banner")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status.isInProgress) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                } else {
                    Icon(imageVector = icon, contentDescription = status.label, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = status.label.uppercase(),
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = accent
                )
            }
            val message = result?.message ?: fallbackStatusMessage
            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = ObdColors.TextPrimary
                )
            }
            if (result != null && (result.acceptedEcus.isNotEmpty() || result.rejectedEcus.isNotEmpty())) {
                val ecuParts = buildList {
                    if (result.acceptedEcus.isNotEmpty()) add("Accepted (0x44): ${result.acceptedEcus.joinToString(", ")}")
                    if (result.rejectedEcus.isNotEmpty()) {
                        add("Rejected: ${result.rejectedEcus.joinToString(", ") { "${it.ecuAddress} (${it.detail})" }}")
                    }
                }
                Text(
                    text = ecuParts.joinToString(" • "),
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = ObdColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun DtcCountTile(label: String, count: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.14f)) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count.toString(), fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = ObdColors.TextSecondary)
        }
    }
}

@Composable
private fun DetectedDtcCard(dtc: DetectedDtc) {
    var expanded by remember { mutableStateOf(false) }
    val sevColor = when (dtc.info.severity) {
        DtcSeverity.CRITICAL, DtcSeverity.HIGH -> ObdColors.Danger
        DtcSeverity.MEDIUM -> ObdColors.Warning
        DtcSeverity.LOW -> ObdColors.Primary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, sevColor.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.testTag("detected_dtc_${dtc.code}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(6.dp), color = sevColor.copy(alpha = 0.2f)) {
                        Text(dtc.code, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, color = sevColor, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                    Surface(shape = RoundedCornerShape(6.dp), color = ObdColors.CardElevated) {
                        Text(dtc.statusType.label, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = ObdColors.TextSecondary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                    }
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = "Expand", tint = ObdColors.TextSecondary)
            }
            Text(dtc.info.description, style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
            Text("${dtc.ecuSource} • ${dtc.info.family.label} • Severity: ${dtc.info.severity.label}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.TextMuted)

            if (expanded) {
                DtcDetailsBody(dtc.info)
            }
        }
    }
}

@Composable
private fun DtcReferenceCard(info: DtcInfo) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${info.code} • ${info.family.label}", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, color = ObdColors.Primary, fontSize = 13.sp)
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = ObdColors.TextSecondary)
            }
            Text(info.description, style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextPrimary)
            if (expanded) {
                DtcDetailsBody(info)
            }
        }
    }
}

@Composable
private fun DtcDetailsBody(info: DtcInfo) {
    Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Possible Causes: ${info.possibleCauses.joinToString("; ")}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.TextSecondary)
        Text("Symptoms: ${info.symptoms.joinToString("; ")}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.TextSecondary)
        Text("Diagnostic Procedure: ${info.diagnosticProcedure.joinToString(" -> ")}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.TextPrimary)
        Text("Recommended Tests: ${info.recommendedTests.joinToString("; ")}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.Primary)
        Text("Repair Guidance: ${info.repairSuggestions.joinToString("; ")}", style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.Success)
    }
}
