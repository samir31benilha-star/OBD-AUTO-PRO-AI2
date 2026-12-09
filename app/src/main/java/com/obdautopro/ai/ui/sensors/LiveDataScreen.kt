package com.obdautopro.ai.ui.sensors

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.FuelLevelDiagnosticSnapshot
import com.obdautopro.ai.domain.models.PidCategory
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorFilterMode
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.components.SensorAvailabilityBadge
import com.obdautopro.ai.ui.components.SupportLevelChip
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.ObdColors
import com.obdautopro.ai.utils.ReportExporter
import com.obdautopro.ai.utils.UnitConverter
import com.obdautopro.ai.utils.UnitSystem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CHART_SERIES_COLORS = listOf(
    ObdColors.Primary,
    ObdColors.Success,
    ObdColors.Warning,
    Color(0xFFA855F7)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveDataScreen(
    viewModel: LiveDataViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val refreshOptions = listOf(100L, 250L, 500L, 1000L, 2000L)

    val csvExporterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val content = viewModel.buildCsvExportContent()
            val res = ReportExporter.writeTextToUri(context, uri, content)
            Toast.makeText(
                context,
                if (res.isSuccess) "Live telemetry CSV exported" else "CSV export failed: ${res.exceptionOrNull()?.message}",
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
                .widthIn(max = 820.dp),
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
                        Text(
                            text = strings.liveSensorExplorer,
                            style = MaterialTheme.typography.headlineSmall,
                            color = ObdColors.TextPrimary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${state.matchedOemProfile.manufacturerName} • ${state.allReadings.count { it.availability == SensorAvailability.SUPPORTED }} supported",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObdColors.TextSecondary
                            )
                            SupportLevelChip(supportLevel = state.matchedOemProfile.oemPidSupport)
                        }
                    }
                    LinkPhasePill(phase = state.linkPhase, isDemoMode = state.isDemoMode)
                }
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            // Control Bar: Scan All Sensors, Pause/Resume, Record, Export CSV, Gauge/Layout toggles
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { viewModel.scanAllAvailableSensors() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ObdColors.Primary,
                                    contentColor = ObdColors.Background
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scan_all_sensors_button")
                            ) {
                                Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.autoSensorDiscovery, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { viewModel.rediscoverSensors() },
                                border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ObdColors.Primary),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("rediscover_sensors_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rediscover Sensors", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.togglePauseResume() },
                                modifier = Modifier.height(44.dp).testTag("pause_resume_polling_button")
                            ) {
                                Icon(
                                    imageVector = if (state.isPollingPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (state.isPollingPaused) "Resume" else "Pause", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = { viewModel.toggleRecording() },
                                border = BorderStroke(1.dp, if (state.isRecording) ObdColors.Danger else ObdColors.CardBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (state.isRecording) ObdColors.Danger else ObdColors.TextPrimary
                                ),
                                modifier = Modifier.height(44.dp).testTag("record_telemetry_button")
                            ) {
                                Icon(
                                    imageVector = if (state.isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    if (state.isRecording) "Stop (${state.recordedSamplesCount})" else "Record",
                                    fontSize = 12.sp
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    csvExporterLauncher.launch("obd_live_data_${System.currentTimeMillis()}.csv")
                                },
                                modifier = Modifier.height(44.dp).testTag("export_live_csv_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("CSV", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = { viewModel.toggleGaugeView() },
                                modifier = Modifier.height(44.dp)
                            ) {
                                Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (state.showDigitalGaugeView) "List" else "Gauges", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = { viewModel.toggleCompactLayout() },
                                modifier = Modifier.height(44.dp)
                            ) {
                                Icon(Icons.Default.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (state.compactLayout) "Full" else "Compact", fontSize = 12.sp)
                            }
                        }

                        state.statusMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.labelMedium, color = ObdColors.Primary)
                        }

                        Text(
                            text = "POLLING INTERVAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObdColors.TextSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            refreshOptions.forEach { ms ->
                                FilterChip(
                                    selected = state.pollingIntervalMs == ms,
                                    onClick = { viewModel.setPollingInterval(ms) },
                                    label = { Text("${ms}ms", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ObdColors.PrimaryContainer,
                                        selectedLabelColor = ObdColors.Primary
                                    ),
                                    modifier = Modifier.testTag("refresh_chip_$ms")
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Raw ECU & Fuel Level (012F) Diagnostic Panel
            item {
                FuelDiagnosticDebugCard(
                    snapshot = state.fuelDiagnostic,
                    isDemoMode = state.isDemoMode,
                    onVerifyFuelLevel = { viewModel.verifyFuelLevelNow() }
                )
            }

            // Multi-Sensor Real-Time Graph Card
            val chartReadings = state.allReadings.filter { it.pid.code in state.selectedChartPids }
            if (chartReadings.isNotEmpty()) {
                item {
                    MultiSensorLiveGraphCard(
                        chartReadings = chartReadings,
                        unitSystem = state.unitSystem
                    )
                }
            }

            // Search, Status Filter Mode Pills & Category Grouping Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text("Search sensors by name, PID, ECU, or category") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("sensor_search_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SensorFilterMode.entries) { mode ->
                            FilterChip(
                                selected = state.filterMode == mode,
                                onClick = { viewModel.selectFilterMode(mode) },
                                label = { Text(mode.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ObdColors.PrimaryContainer,
                                    selectedLabelColor = ObdColors.Primary
                                ),
                                modifier = Modifier.testTag("sensor_filter_${mode.name.lowercase()}")
                            )
                        }
                        item {
                            FilterChip(
                                selected = state.showFavoritesOnly,
                                onClick = { viewModel.toggleFavoritesOnly() },
                                label = { Text("Favorites (${state.favoritePids.size})", fontSize = 12.sp) }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.selectedCategory == null,
                                onClick = { viewModel.selectCategory(null) },
                                label = { Text("All Categories", fontSize = 12.sp) }
                            )
                        }
                        items(PidCategory.entries) { category ->
                            FilterChip(
                                selected = state.selectedCategory == category,
                                onClick = {
                                    viewModel.selectCategory(if (state.selectedCategory == category) null else category)
                                },
                                label = { Text(category.displayName, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            items(state.filteredReadings, key = { it.pid.code }) { reading ->
                SensorPidCard(
                    reading = reading,
                    unitSystem = state.unitSystem,
                    isFavorite = state.favoritePids.contains(reading.pid.code),
                    isPinnedToDashboard = state.dashboardPids.contains(reading.pid.code),
                    isInChart = state.selectedChartPids.contains(reading.pid.code),
                    compact = state.compactLayout,
                    gaugeStyle = state.showDigitalGaugeView,
                    onToggleFavorite = { viewModel.toggleFavoritePid(reading.pid.code) },
                    onToggleDashboardPin = { viewModel.toggleDashboardPid(reading.pid.code) },
                    onToggleChart = { viewModel.toggleChartPid(reading.pid.code) }
                )
            }
        }
    }
}

@Composable
private fun MultiSensorLiveGraphCard(
    chartReadings: List<SensorReading>,
    unitSystem: UnitSystem
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth().testTag("multi_sensor_graph_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ShowChart, contentDescription = null, tint = ObdColors.Primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("MULTI-AXIS REAL-TIME GRAPH", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary)
                }
                Text("Normalized 0–100% scale", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextMuted)
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObdColors.Background)
                    .padding(8.dp)
            ) {
                val w = size.width
                val h = size.height
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    drawLine(
                        color = ObdColors.CardBorder,
                        start = Offset(0f, h * frac),
                        end = Offset(w, h * frac),
                        strokeWidth = 1f
                    )
                }

                chartReadings.forEachIndexed { idx, reading ->
                    val color = CHART_SERIES_COLORS[idx % CHART_SERIES_COLORS.size]
                    val pts = reading.history
                    if (pts.size >= 2) {
                        val range = (reading.pid.maxValue - reading.pid.minValue).coerceAtLeast(1.0)
                        val path = Path()
                        pts.forEachIndexed { i, sample ->
                            val x = (i.toFloat() / (pts.size - 1).coerceAtLeast(1)) * w
                            val norm = ((sample.value - reading.pid.minValue) / range).toFloat().coerceIn(0f, 1f)
                            val y = h - (norm * h)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path = path, color = color, style = Stroke(width = 3.5f))
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                chartReadings.forEachIndexed { idx, r ->
                    val color = CHART_SERIES_COLORS[idx % CHART_SERIES_COLORS.size]
                    val valStr = if (r.availability == SensorAvailability.SUPPORTED && r.value != null) {
                        val (v, u) = UnitConverter.formatValue(r.value, r.pid.unit, unitSystem)
                        String.format(Locale.US, "%.${r.pid.decimalPlaces}f %s", v, u)
                    } else "---"
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(modifier = Modifier.size(8.dp).background(color, RoundedCornerShape(2.dp)))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${r.pid.shortName}: $valStr",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = ObdColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorPidCard(
    reading: SensorReading,
    unitSystem: UnitSystem,
    isFavorite: Boolean,
    isPinnedToDashboard: Boolean,
    isInChart: Boolean,
    compact: Boolean,
    gaugeStyle: Boolean,
    onToggleFavorite: () -> Unit,
    onToggleDashboardPin: () -> Unit,
    onToggleChart: () -> Unit
) {
    val rawValue = reading.value
    val available = reading.availability == SensorAvailability.SUPPORTED && rawValue != null

    val (displayValue, displayUnit) = if (available && rawValue != null) {
        UnitConverter.formatValue(rawValue, reading.pid.unit, unitSystem)
    } else {
        0.0 to UnitConverter.formatValue(0.0, reading.pid.unit, unitSystem).second
    }

    val formattedNumber = when {
        available -> {
            if (reading.pid.decimalPlaces == 0) displayValue.toInt().toString()
            else String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", displayValue)
        }
        reading.availability == SensorAvailability.UNSUPPORTED_BY_ECU -> "Not supported by ECU"
        reading.availability == SensorAvailability.NO_RESPONSE -> "NO RESP"
        reading.availability == SensorAvailability.TIMEOUT -> "TIMEOUT"
        reading.availability == SensorAvailability.INVALID_RESPONSE -> "INVALID"
        reading.availability == SensorAvailability.OEM_DATA_REQUIRED -> "OEM REQ"
        reading.availability == SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION -> "PENDING"
        reading.availability == SensorAvailability.DEFINITION_REQUIRED -> "DEFINITION REQUIRED"
        reading.availability == SensorAvailability.ADAPTER_ERROR -> "ADAPTER ERR"
        else -> "---"
    }

    val progress = if (available && rawValue != null) {
        ((rawValue - reading.pid.minValue) / (reading.pid.maxValue - reading.pid.minValue).coerceAtLeast(1.0))
            .toFloat()
            .coerceIn(0f, 1f)
    } else 0f

    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(reading.timestampMs))

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pid_card_${reading.pid.code}"),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, if (isInChart) ObdColors.Primary.copy(alpha = 0.6f) else ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(shape = RoundedCornerShape(6.dp), color = ObdColors.CardElevated) {
                            Text(
                                text = reading.pid.code,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = ObdColors.Primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (reading.pid.isManufacturerSpecific) {
                            Surface(shape = RoundedCornerShape(6.dp), color = ObdColors.PrimaryContainer) {
                                Text(
                                    text = "OEM",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = ObdColors.Primary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = reading.pid.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = ObdColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!compact) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${reading.pid.category.displayName} • ${reading.ecuSource} • ${reading.discoveryMethod}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObdColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleChart) {
                        Icon(
                            imageVector = Icons.Default.ShowChart,
                            contentDescription = "Plot in graph",
                            tint = if (isInChart) ObdColors.Primary else ObdColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleDashboardPin,
                        modifier = Modifier.testTag("pin_dashboard_${reading.pid.code}")
                    ) {
                        Icon(
                            imageVector = if (isPinnedToDashboard) Icons.Default.Dashboard else Icons.Outlined.Dashboard,
                            contentDescription = if (isPinnedToDashboard) "Pinned to dashboard" else "Pin to dashboard",
                            tint = if (isPinnedToDashboard) ObdColors.Success else ObdColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Favorite sensor",
                            tint = if (isFavorite) ObdColors.Warning else ObdColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SensorAvailabilityBadge(
                        availability = reading.availability,
                        isSimulated = reading.isSimulated
                    )
                    if (!compact && !available &&
                        reading.discoveryMethod.isNotBlank() &&
                        reading.discoveryMethod != "Not tested" &&
                        reading.discoveryMethod != "Not yet tested"
                    ) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${reading.discoveryMethod} • $timeStr",
                            fontSize = 11.sp,
                            color = ObdColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!compact && available) {
                        Spacer(modifier = Modifier.height(4.dp))
                        val minStr = reading.minObserved?.let {
                            String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", UnitConverter.formatValue(it, reading.pid.unit, unitSystem).first)
                        } ?: "--"
                        val maxStr = reading.maxObserved?.let {
                            String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", UnitConverter.formatValue(it, reading.pid.unit, unitSystem).first)
                        } ?: "--"
                        val avgStr = reading.averageObserved?.let {
                            String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", UnitConverter.formatValue(it, reading.pid.unit, unitSystem).first)
                        } ?: "--"
                        Text(
                            text = "Min $minStr • Avg $avgStr • Max $maxStr | ${String.format(Locale.US, "%.1f", reading.updateFrequencyHz)}Hz • $timeStr",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = ObdColors.TextSecondary
                        )
                        if (reading.ecuResponses.size > 1) {
                            val perEcuSummary = reading.ecuResponses.entries.joinToString(" • ") { (ecu, v) ->
                                val (converted, u) = UnitConverter.formatValue(v, reading.pid.unit, unitSystem)
                                val num = if (reading.pid.decimalPlaces == 0) converted.toInt().toString()
                                else String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", converted)
                                "$ecu: $num $u"
                            }
                            Text(
                                text = "ECUs: $perEcuSummary",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = ObdColors.Primary
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = formattedNumber,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (available) 22.sp else 14.sp,
                        color = if (available) ObdColors.TextPrimary else ObdColors.TextMuted
                    )
                    if (available && displayUnit.isNotBlank()) {
                        Text(
                            text = " $displayUnit",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObdColors.TextSecondary,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }
            }

            if (available && (gaugeStyle || reading.history.size >= 2)) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    color = if (reading.isSimulated) ObdColors.Warning else ObdColors.Primary,
                    trackColor = ObdColors.CardElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (gaugeStyle) 10.dp else 5.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }
        }
    }
}

@Composable
private fun FuelDiagnosticDebugCard(
    snapshot: FuelLevelDiagnosticSnapshot,
    isDemoMode: Boolean,
    onVerifyFuelLevel: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val bitmap2fStatus = when (snapshot.pid2FSupportedByBitmap) {
        true -> "Supported (Bit 2F = 1 in 0120 bitmap)"
        false -> "Not reported (Bit 2F = 0 in 0120 bitmap)"
        null -> "Unknown / Pending verification"
    }
    val byteASummary = snapshot.parsedByteA012F?.let { a ->
        "0x%02X (%d dec)".format(a, a)
    } ?: "Not decoded"
    val fuelPercentSummary = snapshot.calculatedFuelPercent?.let { pct ->
        String.format(Locale.US, "%.1f%%", pct)
    } ?: "Unavailable"
    val pidListSummary = if (snapshot.parsed0120To013FPids.isEmpty()) {
        "None"
    } else {
        snapshot.parsed0120To013FPids.joinToString(", ")
    }
    val lastUpdatedText = if (snapshot.lastUpdatedMs > 0L) {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(snapshot.lastUpdatedMs))
    } else {
        "Not queried yet"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("raw_fuel_diagnostic_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("raw_fuel_diagnostic_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = ObdColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "RAW ECU & FUEL LEVEL (012F) DIAGNOSTICS",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObdColors.TextSecondary
                        )
                        Text(
                            text = "Fuel: $fuelPercentSummary • ${snapshot.availability.label} • Header: ${snapshot.ecuResponseHeader}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = ObdColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse raw fuel diagnostics" else "Expand raw fuel diagnostics",
                    tint = ObdColors.TextSecondary
                )
            }

            if (expanded) {
                HorizontalDivider(color = ObdColors.CardBorder)
                DebugKeyValueRow("Connection State", snapshot.connectionStateLabel)
                DebugKeyValueRow("Detected Protocol", snapshot.detectedProtocol)
                DebugKeyValueRow("ECU Response Header", snapshot.ecuResponseHeader)
                DebugKeyValueRow("Raw 0100 Response", snapshot.raw0100Response)
                DebugKeyValueRow("Raw 0120 Response", snapshot.raw0120Response)
                DebugKeyValueRow("Supported PIDs (0120–013F)", pidListSummary)
                DebugKeyValueRow("PID 2F Bitmap Support", bitmap2fStatus)
                DebugKeyValueRow("Raw 012F Response", snapshot.raw012FResponse)
                DebugKeyValueRow("Parsed Byte A (012F)", byteASummary)
                DebugKeyValueRow("Calculated Fuel Level %", fuelPercentSummary)
                DebugKeyValueRow(
                    "Availability & Reason",
                    buildString {
                        append(snapshot.availability.label)
                        snapshot.failureReason?.takeIf { it.isNotBlank() }?.let {
                            append(" — ")
                            append(it)
                        }
                        append(" (Updated: ")
                        append(lastUpdatedText)
                        append(")")
                    }
                )

                OutlinedButton(
                    onClick = onVerifyFuelLevel,
                    enabled = !snapshot.isManualVerificationInProgress && !isDemoMode,
                    border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObdColors.Primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("verify_fuel_012f_button")
                ) {
                    if (snapshot.isManualVerificationInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ObdColors.Primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.LocalGasStation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (snapshot.isManualVerificationInProgress) {
                            "Testing 012F..."
                        } else {
                            "Verify 012F Fuel Level Now"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugKeyValueRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = ObdColors.TextMuted,
            fontSize = 10.sp
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            color = ObdColors.TextPrimary
        )
    }
}

