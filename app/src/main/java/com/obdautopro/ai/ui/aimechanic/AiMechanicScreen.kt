package com.obdautopro.ai.ui.aimechanic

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.theme.ObdColors

@Composable
fun AiMechanicScreen(
    viewModel: AiMechanicViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val layoutDir = if (state.selectedLanguage == AiLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr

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
                .testTag("ai_mechanic_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Vehicle Analysis", style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                        Text("Root-Cause Reasoning • EN / العربية / Français", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            // Explicit Firebase AI Logic Requirement Notice (since Firebase setup was declined)
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObdColors.WarningContainer,
                    border = BorderStroke(1.dp, ObdColors.Warning.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().testTag("ai_placeholder_notice")
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = ObdColors.Warning, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Offline Diagnostic Placeholder Active",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObdColors.Warning,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Gemini AI in Android apps here requires Firebase AI Logic. Because Firebase setup was declined, AI Mechanic currently provides local rule-assisted placeholder analysis. Enable Firebase AI Logic to connect live Gemini reasoning.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = ObdColors.TextPrimary
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ANALYSIS LANGUAGE", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = state.selectedLanguage == lang,
                                    onClick = { viewModel.selectLanguage(lang) },
                                    label = { Text(lang.displayName) },
                                    modifier = Modifier.testTag("ai_lang_${lang.code}")
                                )
                            }
                        }

                        Button(
                            onClick = { viewModel.runAnalysis() },
                            enabled = !state.isAnalyzing,
                            colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_ai_analysis_button")
                        ) {
                            if (state.isAnalyzing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ObdColors.Background, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("ANALYZING DIAGNOSTICS...")
                            } else {
                                Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("ANALYZE COMPLETE SCAN DATA", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            val analysis = state.analysis
            if (analysis != null) {
                item {
                    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AnalysisSectionCard(
                                title = "Confirmed ECU Data (Observed)",
                                lines = analysis.confirmedFindings,
                                accent = ObdColors.Success
                            )
                            AnalysisSectionCard(
                                title = "Diagnostic Priority & Summary",
                                lines = listOf(analysis.diagnosticPriority, analysis.faultCombinationSummary),
                                accent = ObdColors.Primary
                            )
                            AnalysisSectionCard(
                                title = "Live Sensor & Mode 06 Abnormalities",
                                lines = analysis.sensorAbnormalityNotes,
                                accent = ObdColors.Warning
                            )
                            AnalysisSectionCard(
                                title = "Probable Causes (Diagnostic Hypotheses)",
                                lines = analysis.probableCauses,
                                accent = ObdColors.Warning
                            )
                            AnalysisSectionCard(
                                title = "Step-by-Step Inspection",
                                lines = analysis.stepByStepInspection,
                                accent = ObdColors.Primary
                            )
                            AnalysisSectionCard(
                                title = "Recommended Physical Measurements",
                                lines = analysis.recommendedMeasurements,
                                accent = ObdColors.Primary
                            )
                            AnalysisSectionCard(
                                title = "Repair Guidance",
                                lines = analysis.repairGuidance,
                                accent = ObdColors.Success
                            )
                            if (analysis.safetyWarnings.isNotEmpty()) {
                                AnalysisSectionCard(
                                    title = "Safety & Compliance Warnings",
                                    lines = analysis.safetyWarnings,
                                    accent = ObdColors.Danger,
                                    isWarning = true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalysisSectionCard(
    title: String,
    lines: List<String>,
    accent: androidx.compose.ui.graphics.Color,
    isWarning: Boolean = false
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isWarning) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(title, style = MaterialTheme.typography.titleSmall, color = accent, fontWeight = FontWeight.Bold)
            }
            lines.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextPrimary)
            }
        }
    }
}
