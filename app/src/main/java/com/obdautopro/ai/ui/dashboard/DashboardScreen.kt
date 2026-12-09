package com.obdautopro.ai.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.R
import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterTier
import com.obdautopro.ai.domain.models.AutoConnectStatus
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.ScanStep
import com.obdautopro.ai.domain.models.ScanStepStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.ui.components.AdapterCapabilityBanner
import com.obdautopro.ai.ui.components.ConfidenceBadge
import com.obdautopro.ai.ui.components.DemoModeBanner
import com.obdautopro.ai.ui.components.HealthStatusBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.components.ObdBrandHeader
import com.obdautopro.ai.ui.components.OemProfilePickerDialog
import com.obdautopro.ai.ui.components.RpmTachometerGauge
import com.obdautopro.ai.ui.components.SupportLevelChip
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.ObdColors
import com.obdautopro.ai.utils.UnitConverter
import com.obdautopro.ai.utils.UnitSystem
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenConnectionManager: () -> Unit,
    onNavigateToLiveData: () -> Unit,
    onNavigateToEcuIo: () -> Unit,
    onNavigateToFullEcuScan: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onNavigateToCheckEngine: () -> Unit,
    onNavigateToFreezeFrame: () -> Unit,
    onNavigateToMode06: () -> Unit,
    onNavigateToReports: () -> Unit,
    onNavigateToTrip: () -> Unit,
    onNavigateToAiMechanic: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    var showManualVehicleDialog by remember { mutableStateOf(false) }
    var showOemPickerDialog by remember { mutableStateOf(false) }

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
                ObdBrandHeader(
                    isDemoMode = state.isDemoMode,
                    adapterType = state.activeAdapter?.type
                )
            }

            if (state.isDemoMode) {
                item { DemoModeBanner() }
            }

            if (state.autoConnectState.status != AutoConnectStatus.IDLE &&
                state.autoConnectState.status != AutoConnectStatus.CONNECTED
            ) {
                item {
                    AutoConnectStatusCard(
                        autoConnectState = state.autoConnectState,
                        onPickAdapter = { viewModel.selectTrustedAdapterCandidate(it) },
                        onOpenConnectionManager = onOpenConnectionManager,
                        onRetryAutoConnect = { viewModel.runAutoConnect() }
                    )
                }
            }

            state.adapterCapabilities?.let { caps ->
                if (caps.tier == AdapterTier.CLONE_ELM_LIMITED || !caps.canRunUniversalOemDiagnostics) {
                    item { AdapterCapabilityBanner(capabilities = caps) }
                }
            }

            item {
                AutoScanHeroCard(
                    state = state,
                    onRunAutoScan = { viewModel.runAutoScanAll() },
                    onCancelScan = { viewModel.cancelAutoScan() },
                    onOpenReport = onNavigateToReports
                )
            }

            item {
                QuickDiagnosticActionsCard(
                    autoConnectLabel = strings.autoConnect,
                    autoIdentifyLabel = strings.autoIdentify,
                    autoOemLabel = strings.autoOemProfile,
                    autoSensorsLabel = strings.autoSensorDiscovery,
                    fullEcuLabel = strings.fullEcuScan,
                    fullDtcLabel = strings.fullDtcScan,
                    onAutoConnect = { viewModel.runAutoConnect() },
                    onAutoIdentify = { viewModel.triggerAutoIdentify() },
                    onOpenOemPicker = { showOemPickerDialog = true },
                    onDiscoverSensors = {
                        viewModel.triggerOemSensorDiscovery()
                        onNavigateToLiveData()
                    },
                    onFullEcuScan = {
                        viewModel.runFullEcuScan()
                        onNavigateToFullEcuScan()
                    },
                    onFullDtcScan = {
                        viewModel.readAllDtcs()
                        onNavigateToDiagnostics()
                    }
                )
            }

            state.latestHealthReport?.let { report ->
                item {
                    HealthStatusBanner(
                        status = report.healthStatus,
                        subtitle = "${report.modulesScannedCount}/${report.totalModulesTarget} ECUs scanned • ${report.storedDtcs.size} stored / ${report.pendingDtcs.size} pending DTCs",
                        modifier = Modifier.clickable(onClick = onNavigateToReports)
                    )
                }
            }

            item {
                ConnectionControlCard(
                    state = state,
                    onConnectClick = onOpenConnectionManager,
                    onDisconnectClick = { viewModel.disconnect() },
                    onRetryClick = { viewModel.retry() },
                    onToggleDemo = { viewModel.setDemoMode(!state.isDemoMode) }
                )
            }

            item {
                VehicleInformationCard(
                    state = state,
                    onEditManual = { showManualVehicleDialog = true },
                    onChooseOemProfile = { showOemPickerDialog = true },
                    onConfirmCandidateProfile = { candidateId ->
                        viewModel.selectManualOemProfile(candidateId)
                    }
                )
            }

            item {
                LiveEngineDashboardCard(
                    readings = state.sensorReadings,
                    dashboardPids = state.dashboardPids,
                    supportedCount = state.supportedSensorsCount,
                    unitSystem = state.unitSystem,
                    isDemoMode = state.isDemoMode,
                    onOpenLiveData = onNavigateToLiveData
                )
            }

            item {
                QuickShortcutsSection(
                    onOpenConnection = onOpenConnectionManager,
                    onOpenLiveData = onNavigateToLiveData,
                    onOpenEcuIo = onNavigateToEcuIo,
                    onOpenFullEcuScan = onNavigateToFullEcuScan,
                    onOpenDiagnostics = onNavigateToDiagnostics,
                    onOpenCheckEngine = onNavigateToCheckEngine,
                    onOpenFreezeFrame = onNavigateToFreezeFrame,
                    onOpenMode06 = onNavigateToMode06,
                    onOpenReports = onNavigateToReports,
                    onOpenTrip = onNavigateToTrip,
                    onOpenAiMechanic = onNavigateToAiMechanic
                )
            }
        }
    }

    if (showManualVehicleDialog) {
        ManualVehicleDialog(
            initialName = state.vehicleProfile.name,
            initialModel = state.vehicleProfile.makeModelYear,
            initialFuel = state.vehicleProfile.fuelType,
            initialVin = state.vehicleProfile.vin,
            selectedOemName = state.matchedOemProfile.manufacturerName,
            onOpenOemPicker = { showOemPickerDialog = true },
            onDismiss = { showManualVehicleDialog = false },
            onSave = { name, model, fuel, vin ->
                viewModel.saveManualVehicleInfo(name, model, fuel, vin)
                showManualVehicleDialog = false
            }
        )
    }

    if (showOemPickerDialog) {
        OemProfilePickerDialog(
            selectedProfileId = state.matchedOemProfile.id,
            onSelect = { profile -> viewModel.selectManualOemProfile(profile.id) },
            onDismiss = { showOemPickerDialog = false }
        )
    }
}

@Composable
private fun AutoScanHeroCard(
    state: DashboardUiState,
    onRunAutoScan: () -> Unit,
    onCancelScan: () -> Unit,
    onOpenReport: () -> Unit
) {
    val completedSteps = state.autoScanSteps.count {
        it.status == ScanStepStatus.COMPLETED || it.status == ScanStepStatus.UNSUPPORTED || it.status == ScanStepStatus.SKIPPED
    }
    val hasStarted = state.isAutoScanRunning || state.autoScanSteps.any { it.status != ScanStepStatus.PENDING }
    val currentRunning = state.autoScanSteps.firstOrNull { it.status == ScanStepStatus.RUNNING }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auto_scan_hero_card"),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SMART FULL VEHICLE DIAGNOSTIC",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObdColors.Primary,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "15-Stage Auto Scan & Health Report",
                        style = MaterialTheme.typography.titleMedium,
                        color = ObdColors.TextPrimary
                    )
                }
                if (state.latestHealthReport != null && !state.isAutoScanRunning) {
                    TextButton(onClick = onOpenReport) {
                        Text("View Report", color = ObdColors.Primary)
                    }
                }
            }

            if (hasStarted) {
                val progress = completedSteps.toFloat() / state.autoScanSteps.size.coerceAtLeast(1)
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = ObdColors.Primary,
                    trackColor = ObdColors.CardElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Text(
                    text = when {
                        state.isAutoScanRunning && currentRunning != null ->
                            "Stage ${currentRunning.stepNumber}/15: ${currentRunning.title} ${if (currentRunning.detail.isNotBlank()) "• ${currentRunning.detail}" else ""}"
                        else ->
                            "Completed $completedSteps/15 stages"
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = ObdColors.TextSecondary
                )

                val recentSteps = state.autoScanSteps.filter { it.status != ScanStepStatus.PENDING }.takeLast(4)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    recentSteps.forEach { step ->
                        AutoScanStepLine(step)
                    }
                }
            } else {
                Text(
                    text = "Automatically verifies adapter, detects protocol, reads VIN, discovers PIDs, scans 12 ECU modules, checks Modes 02/03/06/07/0A, and generates a Vehicle Health Report.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.TextSecondary
                )
            }

            state.actionStatus?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = ObdColors.Primary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (state.isAutoScanRunning) {
                    Button(
                        onClick = onCancelScan,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObdColors.Danger,
                            contentColor = ObdColors.TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("cancel_auto_scan_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("CANCEL AUTO SCAN", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onRunAutoScan,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObdColors.Primary,
                            contentColor = ObdColors.Background
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("auto_scan_all_button")
                    ) {
                        Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hasStarted) "RETRY / RE-RUN AUTO SCAN ALL" else "AUTO SCAN ALL",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoScanStepLine(step: ScanStep) {
    val (color, icon) = when (step.status) {
        ScanStepStatus.COMPLETED -> ObdColors.Success to Icons.Default.CheckCircle
        ScanStepStatus.RUNNING -> ObdColors.Primary to Icons.Default.Refresh
        ScanStepStatus.UNSUPPORTED, ScanStepStatus.SKIPPED -> ObdColors.Warning to Icons.Default.Warning
        ScanStepStatus.FAILED -> ObdColors.Danger to Icons.Default.Error
        ScanStepStatus.PENDING -> ObdColors.TextMuted to Icons.Default.Refresh
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "${step.stepNumber}. ${step.title}",
            style = MaterialTheme.typography.bodyMedium,
            color = ObdColors.TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (step.detail.isNotBlank()) {
            Text(
                text = step.detail,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ConnectionControlCard(
    state: DashboardUiState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onRetryClick: () -> Unit,
    onToggleDemo: () -> Unit
) {
    val isConnectedOrConnecting = state.connectionState is ConnectionState.Connected ||
        state.connectionState is ConnectionState.Connecting

    val adapterStatusLabel = when (val c = state.connectionState) {
        is ConnectionState.Disconnected -> "Disconnected"
        is ConnectionState.Connecting -> "Connecting to ${c.adapterLabel}..."
        is ConnectionState.Connected -> "${c.adapterLabel} (${c.adapterType.shortLabel})"
        is ConnectionState.Error -> "Adapter Error: ${c.message}"
    }

    val ecuStatusLabel = when (val e = state.ecuState) {
        is EcuState.Disconnected -> if (state.isDemoMode) "Simulated ECU (Demo)" else "ECU Not Connected"
        is EcuState.InitializingAdapter -> "Running ELM327 Init (ATZ..ATSP0)"
        is EcuState.DetectingProtocol -> "Detecting Vehicle ECU Protocol..."
        is EcuState.EcuConnected -> "ECU Online • ${e.protocolName}"
        is EcuState.EcuError -> "ECU Error: ${e.message}"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VEHICLE LINK",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObdColors.TextSecondary,
                    letterSpacing = 1.sp
                )
                LinkPhasePill(
                    phase = state.linkPhase,
                    isDemoMode = state.isDemoMode
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusDetailBox(
                    label = "ADAPTER TRANSPORT",
                    value = if (state.isDemoMode) "Demo Generator" else adapterStatusLabel,
                    accent = when {
                        state.isDemoMode -> ObdColors.Warning
                        state.connectionState is ConnectionState.Connected -> ObdColors.Success
                        state.connectionState is ConnectionState.Error -> ObdColors.Danger
                        state.connectionState is ConnectionState.Connecting -> ObdColors.Primary
                        else -> ObdColors.TextMuted
                    },
                    modifier = Modifier.weight(1f)
                )
                StatusDetailBox(
                    label = "VEHICLE ECU",
                    value = ecuStatusLabel,
                    accent = when {
                        state.isDemoMode -> ObdColors.Warning
                        state.ecuState is EcuState.EcuConnected -> ObdColors.Success
                        state.ecuState is EcuState.EcuError -> ObdColors.Danger
                        state.ecuState is EcuState.InitializingAdapter ||
                            state.ecuState is EcuState.DetectingProtocol -> ObdColors.Warning
                        else -> ObdColors.TextMuted
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isConnectedOrConnecting) {
                    Button(
                        onClick = onDisconnectClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObdColors.Danger,
                            contentColor = ObdColors.TextPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("disconnect_adapter_button")
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Disconnect", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = onConnectClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObdColors.Primary,
                            contentColor = ObdColors.Background
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("connect_adapter_button")
                    ) {
                        Icon(Icons.Default.Cable, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connect Adapter", fontWeight = FontWeight.Bold)
                    }
                }

                if (state.connectionState is ConnectionState.Error || state.ecuState is EcuState.EcuError) {
                    OutlinedButton(
                        onClick = onRetryClick,
                        border = BorderStroke(1.dp, ObdColors.Warning),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObdColors.Warning),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("retry_connection_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Retry", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry")
                    }
                } else {
                    OutlinedButton(
                        onClick = onToggleDemo,
                        border = BorderStroke(
                            1.dp,
                            if (state.isDemoMode) ObdColors.Warning else ObdColors.CardBorder
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (state.isDemoMode) ObdColors.Warning else ObdColors.TextSecondary
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("toggle_demo_mode_button")
                    ) {
                        Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.isDemoMode) "Exit Demo" else "Demo")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusDetailBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ObdColors.CardElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ObdColors.TextMuted,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = ObdColors.TextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VehicleInformationCard(
    state: DashboardUiState,
    onEditManual: () -> Unit,
    onChooseOemProfile: () -> Unit,
    onConfirmCandidateProfile: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vehicle_info_card"),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_vehicle_hero),
                    contentDescription = stringResource(id = R.string.cd_vehicle_hero),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    ObdColors.CardSurface.copy(alpha = 0.94f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ConfidenceBadge(confidence = state.vehicleProfile.confidence)
                    IconButton(
                        onClick = onEditManual,
                        modifier = Modifier.testTag("edit_vehicle_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Vehicle Information",
                            tint = ObdColors.Primary
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = ObdColors.Primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = state.vehicleProfile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = ObdColors.TextPrimary
                        )
                    }
                    Text(
                        text = "${state.vehicleProfile.makeModelYear} • ${state.vehicleProfile.fuelType}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObdColors.TextSecondary
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObdColors.CardElevated,
                    border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onChooseOemProfile)
                        .testTag("dashboard_oem_profile_row")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "OEM PROFILE: ${state.matchedOemProfile.manufacturerName} (${state.matchedOemProfile.region.displayName})",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObdColors.Primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            SupportLevelChip(supportLevel = state.matchedOemProfile.oemPidSupport)
                        }
                        state.oemSelectionOutcome?.let { outcome ->
                            Text(
                                text = outcome.selectionReason,
                                fontSize = 11.sp,
                                color = ObdColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            outcome.incompatibleNotice?.let { notice ->
                                Text(
                                    text = notice,
                                    fontSize = 11.sp,
                                    color = ObdColors.Warning
                                )
                            }
                            val candidateId = outcome.confirmationCandidateProfileId
                            if (outcome.requiresManualConfirmation && !candidateId.isNullOrBlank()) {
                                val candidateProfile = com.obdautopro.ai.data.obd.ManufacturerProfileDatabase.findById(candidateId)
                                if (candidateProfile != null && candidateProfile.id != state.matchedOemProfile.id) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onConfirmCandidateProfile(candidateProfile.id) },
                                            border = BorderStroke(1.dp, ObdColors.Primary),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ObdColors.Primary),
                                            modifier = Modifier.testTag("confirm_oem_candidate_button")
                                        ) {
                                            Text("Confirm ${candidateProfile.manufacturerName}", fontSize = 11.sp)
                                        }
                                        TextButton(
                                            onClick = onChooseOemProfile,
                                            modifier = Modifier.testTag("choose_oem_manually_button")
                                        ) {
                                            Text("Select Manually", fontSize = 11.sp, color = ObdColors.TextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("VIN (MODE 09 / UDS)", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextMuted, fontSize = 10.sp)
                        Text(
                            text = state.vehicleProfile.vin.ifBlank { "Unavailable — Tap edit" },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = if (state.vehicleProfile.vin.isNotBlank()) ObdColors.TextPrimary else ObdColors.Warning,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ECU VOLTAGE", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextMuted, fontSize = 10.sp)
                        Text(
                            text = state.diagnosticSession.ecuVoltage,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = ObdColors.Success
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ADAPTER (ATI)", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextMuted, fontSize = 10.sp)
                        Text(
                            text = state.diagnosticSession.adapterHardwareInfo,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = ObdColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PROTOCOL (ATDP)", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextMuted, fontSize = 10.sp)
                        Text(
                            text = state.diagnosticSession.activeProtocol,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = ObdColors.Primary,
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
private fun LiveEngineDashboardCard(
    readings: Map<String, SensorReading>,
    dashboardPids: Set<String>,
    supportedCount: Int,
    unitSystem: UnitSystem,
    isDemoMode: Boolean,
    onOpenLiveData: () -> Unit
) {
    val rpmReading = readings[ObdPidRegistry.RPM.code]
    val tilePidCodes = remember(dashboardPids) {
        val base = dashboardPids.filter { it != ObdPidRegistry.RPM.code }
        if (base.isEmpty()) listOf("010D", "0105", "0111", "0104", "0142", "012F") else base
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_engine_dashboard_card"),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LIVE ENGINE DASHBOARD",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObdColors.TextSecondary,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = if (isDemoMode) "Simulated Telemetry Stream" else "$supportedCount Discovered Sensors Active",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObdColors.TextMuted
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObdColors.CardElevated,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenLiveData)
                        .testTag("view_all_sensors_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "All Sensors",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObdColors.Primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open Live Data",
                            tint = ObdColors.Primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                RpmTachometerGauge(
                    rpm = if (rpmReading?.availability == SensorAvailability.SUPPORTED) rpmReading.value else null,
                    isSimulated = isDemoMode
                )
            }

            tilePidCodes.chunked(2).forEach { rowCodes ->
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowCodes.forEach { pidCode ->
                        val pidDef = ObdPidRegistry.findByCode(pidCode)
                        val reading = readings[pidCode]
                        val title = pidDef?.shortName ?: reading?.pid?.shortName ?: pidCode
                        val icon = when (pidCode) {
                            ObdPidRegistry.FUEL_LEVEL.code,
                            ObdPidRegistry.FUEL_PRESSURE.code,
                            ObdPidRegistry.FUEL_RAIL_PRESSURE.code,
                            ObdPidRegistry.FUEL_RAIL_ABS_PRESSURE.code,
                            ObdPidRegistry.ENGINE_FUEL_RATE.code -> Icons.Default.LocalGasStation
                            ObdPidRegistry.COOLANT_TEMP.code,
                            ObdPidRegistry.INTAKE_AIR_TEMP.code,
                            ObdPidRegistry.AMBIENT_AIR_TEMP.code,
                            ObdPidRegistry.ENGINE_OIL_TEMP.code -> Icons.Default.Thermostat
                            ObdPidRegistry.CONTROL_MODULE_VOLTAGE.code -> Icons.Default.BatteryChargingFull
                            ObdPidRegistry.SPEED.code,
                            ObdPidRegistry.ENGINE_LOAD.code -> Icons.Default.Speed
                            else -> Icons.Default.Timeline
                        }
                        CompactMetricTile(
                            title = title,
                            reading = reading,
                            unitSystem = unitSystem,
                            icon = icon,
                            modifier = Modifier.weight(1f).testTag("dashboard_tile_$pidCode")
                        )
                    }
                    if (rowCodes.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactMetricTile(
    title: String,
    reading: SensorReading?,
    unitSystem: UnitSystem,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val rawValue = reading?.value
    val available = reading?.availability == SensorAvailability.SUPPORTED && rawValue != null
    val formatted = when {
        available && rawValue != null && reading != null -> {
            val (converted, unit) = UnitConverter.formatValue(rawValue, reading.pid.unit, unitSystem)
            val numText = if (reading.pid.decimalPlaces == 0) {
                converted.toInt().toString()
            } else {
                String.format(Locale.US, "%.${reading.pid.decimalPlaces}f", converted)
            }
            if (unit.isNotBlank()) "$numText $unit" else numText
        }
        reading?.availability == SensorAvailability.UNSUPPORTED_BY_ECU -> "Not supported by ECU"
        reading?.availability == SensorAvailability.NO_RESPONSE -> "No Response"
        reading?.availability == SensorAvailability.TIMEOUT -> "Timeout"
        reading?.availability == SensorAvailability.INVALID_RESPONSE -> "Invalid Resp"
        reading?.availability == SensorAvailability.OEM_DATA_REQUIRED -> "OEM Required"
        reading?.availability == SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION -> "Pending Verify"
        reading?.availability == SensorAvailability.DEFINITION_REQUIRED -> "Definition Req"
        reading?.availability == SensorAvailability.ADAPTER_ERROR -> "Adapter Error"
        else -> "---"
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ObdColors.CardElevated,
        border = BorderStroke(1.dp, ObdColors.CardBorder)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (available) ObdColors.Primary else ObdColors.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = ObdColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formatted,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (available) 15.sp else 12.sp,
                color = if (available) ObdColors.TextPrimary else ObdColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (available && reading != null && reading.ecuSource.isNotBlank()) {
                Text(
                    text = reading.ecuSource,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = ObdColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickShortcutsSection(
    onOpenConnection: () -> Unit,
    onOpenLiveData: () -> Unit,
    onOpenEcuIo: () -> Unit,
    onOpenFullEcuScan: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenCheckEngine: () -> Unit,
    onOpenFreezeFrame: () -> Unit,
    onOpenMode06: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenTrip: () -> Unit,
    onOpenAiMechanic: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "DIAGNOSTIC MODULES & TOOLS",
            style = MaterialTheme.typography.labelSmall,
            color = ObdColors.TextSecondary,
            letterSpacing = 1.sp
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard("Adapter Setup", "BT / BLE / Wi-Fi", Icons.Default.Cable, ObdColors.Primary, onOpenConnection, Modifier.weight(1f).testTag("shortcut_adapter"))
            ShortcutCard("Live Sensors", "Auto PID Graph", Icons.Default.Timeline, ObdColors.Success, onOpenLiveData, Modifier.weight(1f).testTag("shortcut_live_data"))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard("Full ECU Scan", "12 Vehicle Modules", Icons.Default.Memory, ObdColors.Primary, onOpenFullEcuScan, Modifier.weight(1f).testTag("shortcut_ecu_scan"))
            ShortcutCard("ECU I/O Monitor", "Read-Only Signals", Icons.Default.SettingsInputComponent, ObdColors.Warning, onOpenEcuIo, Modifier.weight(1f).testTag("shortcut_ecu_io"))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard("DTC Diagnostics", "03 / 07 / 0A / 04", Icons.Default.Build, ObdColors.Danger, onOpenDiagnostics, Modifier.weight(1f).testTag("shortcut_diagnostics"))
            ShortcutCard("Check Engine", "MIL & Readiness", Icons.Default.CheckCircle, ObdColors.Success, onOpenCheckEngine, Modifier.weight(1f).testTag("shortcut_check_engine"))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard("Freeze Frame", "Mode 02 Snapshot", Icons.Default.Analytics, ObdColors.Warning, onOpenFreezeFrame, Modifier.weight(1f).testTag("shortcut_freeze_frame"))
            ShortcutCard("Mode 06 Monitors", "On-Board Limits", Icons.Default.Speed, ObdColors.Primary, onOpenMode06, Modifier.weight(1f).testTag("shortcut_mode06"))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard("Health Reports", "PDF & CSV Export", Icons.Default.Assessment, ObdColors.Success, onOpenReports, Modifier.weight(1f).testTag("shortcut_reports"))
            ShortcutCard("Trip Computer", "Speed & Distance", Icons.Default.Route, ObdColors.Primary, onOpenTrip, Modifier.weight(1f).testTag("shortcut_trip"))
        }

        ShortcutCard(
            title = "AI Mechanic Analysis",
            subtitle = "Multi-language EN / AR / FR Fault Reasoning",
            icon = Icons.Default.Psychology,
            accent = ObdColors.Primary,
            onClick = onOpenAiMechanic,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("shortcut_ai_mechanic")
        )
    }
}

@Composable
private fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ObdColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickDiagnosticActionsCard(
    autoConnectLabel: String,
    autoIdentifyLabel: String,
    autoOemLabel: String,
    autoSensorsLabel: String,
    fullEcuLabel: String,
    fullDtcLabel: String,
    onAutoConnect: () -> Unit,
    onAutoIdentify: () -> Unit,
    onOpenOemPicker: () -> Unit,
    onDiscoverSensors: () -> Unit,
    onFullEcuScan: () -> Unit,
    onFullDtcScan: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth().testTag("quick_actions_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "QUICK DIAGNOSTIC ACTIONS",
                style = MaterialTheme.typography.labelSmall,
                color = ObdColors.TextSecondary,
                letterSpacing = 0.8.sp
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                QuickActionButton(autoConnectLabel, Icons.Default.BluetoothConnected, ObdColors.Primary, onAutoConnect, "qa_auto_connect")
                QuickActionButton(autoIdentifyLabel, Icons.Default.DirectionsCar, ObdColors.Success, onAutoIdentify, "qa_auto_identify")
                QuickActionButton(autoOemLabel, Icons.Default.VerifiedUser, ObdColors.Primary, onOpenOemPicker, "qa_auto_oem")
                QuickActionButton(autoSensorsLabel, Icons.Default.Timeline, ObdColors.Success, onDiscoverSensors, "qa_auto_sensors")
                QuickActionButton(fullEcuLabel, Icons.Default.Memory, ObdColors.Warning, onFullEcuScan, "qa_full_ecu")
                QuickActionButton(fullDtcLabel, Icons.Default.Build, ObdColors.Danger, onFullDtcScan, "qa_full_dtc")
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    tag: String
) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
        modifier = Modifier.height(40.dp).testTag(tag),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun AutoConnectStatusCard(
    autoConnectState: com.obdautopro.ai.domain.models.AutoConnectState,
    onPickAdapter: (AdapterDevice) -> Unit,
    onOpenConnectionManager: () -> Unit,
    onRetryAutoConnect: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().testTag("dashboard_auto_connect_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(autoConnectState.status.label, color = ObdColors.Primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(autoConnectState.statusMessage, color = ObdColors.TextSecondary, fontSize = 12.sp)
                }
                if (autoConnectState.status == AutoConnectStatus.PERMISSION_REQUIRED) {
                    TextButton(onClick = onOpenConnectionManager) {
                        Text("Permissions", color = ObdColors.Warning)
                    }
                } else if (autoConnectState.status == AutoConnectStatus.FAILED) {
                    TextButton(onClick = onRetryAutoConnect) {
                        Text("Retry", color = ObdColors.Primary)
                    }
                }
            }
            if (autoConnectState.status == AutoConnectStatus.AWAITING_USER_CHOICE &&
                autoConnectState.candidateDevices.isNotEmpty()
            ) {
                autoConnectState.candidateDevices.forEach { device ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ObdColors.CardElevated,
                        border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickAdapter(device) }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(device.name, color = ObdColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(device.type.shortLabel, color = ObdColors.Primary, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualVehicleDialog(
    initialName: String,
    initialModel: String,
    initialFuel: String,
    initialVin: String,
    selectedOemName: String,
    onOpenOemPicker: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var model by remember { mutableStateOf(initialModel) }
    var fuel by remember { mutableStateOf(initialFuel) }
    var vin by remember { mutableStateOf(initialVin) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObdColors.CardSurface,
        title = { Text("Vehicle Identification Profile", color = ObdColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "If Mode 09 / UDS VIN is unavailable from the ECU, confirm vehicle brand & details manually.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.TextSecondary
                )
                OutlinedButton(
                    onClick = onOpenOemPicker,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("OEM Profile: $selectedOemName (Tap to change)", fontSize = 12.sp)
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name") }, singleLine = true)
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Make / Model / Year") }, singleLine = true)
                OutlinedTextField(value = fuel, onValueChange = { fuel = it }, label = { Text("Fuel Type") }, singleLine = true)
                OutlinedTextField(value = vin, onValueChange = { vin = it.uppercase() }, label = { Text("VIN (Optional, 17 chars)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, model, fuel, vin) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ObdColors.TextSecondary)
            }
        }
    )
}
