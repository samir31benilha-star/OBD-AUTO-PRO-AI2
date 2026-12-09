package com.obdautopro.ai.ui.ecuscan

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
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Memory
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
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.ui.components.AdapterCapabilityBanner
import com.obdautopro.ai.ui.components.ConfidenceBadge
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.components.OemProfilePickerDialog
import com.obdautopro.ai.ui.components.SupportLevelChip
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.ObdColors

@Composable
fun FullEcuScanScreen(
    viewModel: FullEcuScanViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    var showOemPicker by remember { mutableStateOf(false) }

    val scannedCount = state.modules.count { it.status == EcuModuleStatus.FOUND_AND_SCANNED }
    val unsupportedCount = state.modules.count { it.status == EcuModuleStatus.FOUND_UNSUPPORTED }
    val noRespCount = state.modules.count {
        it.status == EcuModuleStatus.NO_RESPONSE || it.status == EcuModuleStatus.NOT_ACCESSIBLE || it.status == EcuModuleStatus.SCAN_FAILED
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
                .testTag("full_ecu_scan_screen"),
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
                        Text("Full Vehicle ECU Scanner", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("ISO 15765-4 CAN • UDS ISO 14229 • KWP2000 • ISO 9141-2", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            state.adapterCapabilities?.let { caps ->
                item { AdapterCapabilityBanner(capabilities = caps) }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("ACTIVE OEM DIAGNOSTIC PROFILE", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = state.matchedOemProfile.manufacturerName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ObdColors.TextPrimary
                                    )
                                    SupportLevelChip(supportLevel = state.matchedOemProfile.udsMultiEcuSupport)
                                    state.oemSelectionOutcome?.let {
                                        ConfidenceBadge(confidence = it.confidence)
                                    }
                                }
                                Text(
                                    text = "${state.matchedOemProfile.region.displayName} • ${state.matchedOemProfile.vehicleCompatibility}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = ObdColors.TextSecondary
                                )
                            }
                            OutlinedButton(
                                onClick = { showOemPicker = true },
                                modifier = Modifier.height(44.dp).testTag("ecu_scan_choose_oem_button")
                            ) {
                                Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("35+ OEMs", fontSize = 12.sp)
                            }
                        }

                        state.oemSelectionOutcome?.incompatibleNotice?.let { notice ->
                            Text(notice, color = ObdColors.Warning, fontSize = 12.sp)
                        }

                        Button(
                            onClick = { viewModel.runFullEcuScan() },
                            colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_full_ecu_scan_button")
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.fullEcuScan, fontWeight = FontWeight.Bold)
                        }

                        state.statusMessage?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = ObdColors.Primary)
                        }

                        if (state.modules.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                EcuSummaryChip("Scanned", "$scannedCount/${state.modules.size}", ObdColors.Success, Modifier.weight(1f))
                                EcuSummaryChip("Unsupported", "$unsupportedCount", ObdColors.Warning, Modifier.weight(1f))
                                EcuSummaryChip("No Resp/Closed", "$noRespCount", ObdColors.TextMuted, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (state.modules.isEmpty()) {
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
                            Icon(Icons.Default.Memory, contentDescription = null, tint = ObdColors.TextMuted, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Modules Not Tested Yet", style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary)
                            Text(
                                "Tap '${strings.fullEcuScan}' above. Unreachable modules are reported honestly as No Response or Not Accessible — never marked fault-free.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObdColors.TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(state.modules, key = { it.moduleType.name }) { mod ->
                    EcuModuleCard(mod)
                }
            }
        }
    }

    if (showOemPicker) {
        OemProfilePickerDialog(
            selectedProfileId = state.matchedOemProfile.id,
            onSelect = { profile -> viewModel.selectOemProfile(profile.id) },
            onDismiss = { showOemPicker = false }
        )
    }
}

@Composable
private fun EcuSummaryChip(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.14f)) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary)
        }
    }
}

@Composable
private fun EcuModuleCard(mod: EcuModuleScanResult) {
    val statusColor = when (mod.status) {
        EcuModuleStatus.FOUND_AND_SCANNED -> if (mod.dtcsFound.isEmpty()) ObdColors.Success else ObdColors.Danger
        EcuModuleStatus.FOUND_UNSUPPORTED -> ObdColors.Warning
        EcuModuleStatus.SCAN_FAILED -> ObdColors.Danger
        else -> ObdColors.TextMuted
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth().testTag("ecu_module_${mod.moduleType.name}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(mod.moduleType.displayName, style = MaterialTheme.typography.titleSmall, color = ObdColors.TextPrimary, modifier = Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(6.dp), color = statusColor.copy(alpha = 0.16f)) {
                    Text(
                        text = mod.status.label,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = "TX ${mod.txAddress} -> RX ${mod.rxAddress} • ${mod.protocol.displayName}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = ObdColors.Primary
            )
            if (mod.note.isNotBlank()) {
                Text(mod.note, style = MaterialTheme.typography.bodyMedium, fontSize = 12.sp, color = ObdColors.TextSecondary)
            }
            if (mod.dtcsFound.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(8.dp), color = ObdColors.DangerContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        mod.dtcsFound.forEach { dtc ->
                            Text("${dtc.code}: ${dtc.info.description}", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = ObdColors.Danger)
                        }
                    }
                }
            }
        }
    }
}
