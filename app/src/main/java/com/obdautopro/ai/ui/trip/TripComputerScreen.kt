package com.obdautopro.ai.ui.trip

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.components.Phase2ComingSoonCard
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors
import com.obdautopro.ai.utils.UnitConverter
import java.util.Locale

@Composable
fun TripComputerScreen(
    viewModel: TripViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val trip = state.tripSession

    val (distanceVal, distanceUnit) = UnitConverter.formatDistanceKm(trip.distanceKm, state.unitSystem)
    val (avgSpeedVal, speedUnit) = UnitConverter.formatValue(trip.averageSpeedKmh, "km/h", state.unitSystem)
    val (maxSpeedVal, _) = UnitConverter.formatValue(trip.maxSpeedKmh, "km/h", state.unitSystem)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObdColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Trip Computer",
                            style = MaterialTheme.typography.headlineSmall,
                            color = ObdColors.TextPrimary
                        )
                        Text(
                            text = if (trip.isActive) "Session Active" else "Waiting for ECU or Demo Mode",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObdColors.TextSecondary
                        )
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TripMetricCard(
                        label = "TRIP DISTANCE",
                        value = String.format(Locale.US, "%.2f", distanceVal),
                        unit = distanceUnit,
                        modifier = Modifier.weight(1f)
                    )
                    TripMetricCard(
                        label = "ELAPSED TIME",
                        value = formatDuration(trip.elapsedSeconds),
                        unit = "h:m:s",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TripMetricCard(
                        label = "AVG SPEED",
                        value = String.format(Locale.US, "%.1f", avgSpeedVal),
                        unit = speedUnit,
                        modifier = Modifier.weight(1f)
                    )
                    TripMetricCard(
                        label = "MAX SPEED",
                        value = String.format(Locale.US, "%.0f", maxSpeedVal),
                        unit = speedUnit,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TripMetricCard(
                        label = "PEAK RPM",
                        value = trip.maxRpm.toInt().toString(),
                        unit = "rpm",
                        modifier = Modifier.weight(1f)
                    )
                    TripMetricCard(
                        label = "DRIVE / IDLE",
                        value = "${trip.drivingSeconds}s / ${trip.idleSeconds}s",
                        unit = "time",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = { viewModel.resetTrip() },
                    border = BorderStroke(1.dp, ObdColors.Primary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObdColors.Primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reset_trip_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset Trip Session", fontWeight = FontWeight.SemiBold)
                }
            }

            item {
                Text(
                    text = "PHASE 2 TRIP ANALYTICS",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObdColors.TextSecondary,
                    letterSpacing = 1.sp
                )
            }

            item {
                Phase2ComingSoonCard(
                    title = "Instant & Average Fuel Economy",
                    description = "MAF/MAP-derived L/100km and MPG consumption tracking with trip cost estimation.",
                    icon = Icons.Default.LocalGasStation
                )
            }

            item {
                Phase2ComingSoonCard(
                    title = "Route Telemetry History & CSV Export",
                    description = "Saved drive logs with sensor timeline replay and CSV/JSON export.",
                    icon = Icons.Default.Map
                )
            }
        }
    }
}

@Composable
private fun TripMetricCard(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ObdColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = ObdColors.TextPrimary
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.Primary,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
}
