package com.obdautopro.ai.ui.connection

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.AutoConnectStatus
import com.obdautopro.ai.domain.models.ConnectionLogEntry
import com.obdautopro.ai.domain.models.ConnectionState
import com.obdautopro.ai.domain.models.EcuState
import com.obdautopro.ai.domain.models.LogSeverity
import com.obdautopro.ai.permissions.PermissionManager
import com.obdautopro.ai.ui.components.AdapterCapabilityBanner
import com.obdautopro.ai.ui.components.LinkPhasePill
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.ObdColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(
    viewModel: ConnectionViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var permissionRevision by remember { mutableIntStateOf(0) }

    val classicPerms = remember(permissionRevision) { PermissionManager.requiredBluetoothClassicPermissions() }
    val bleScanPerms = remember(permissionRevision) { PermissionManager.requiredBluetoothScanPermissions() }

    val hasClassicPerms = remember(permissionRevision) {
        PermissionManager.hasPermissions(context, classicPerms)
    }
    val hasBlePerms = remember(permissionRevision) {
        PermissionManager.hasPermissions(context, bleScanPerms)
    }

    val classicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionRevision++
        if (PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothClassicPermissions())) {
            viewModel.refreshPairedClassicDevices()
        }
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionRevision++
        if (PermissionManager.hasPermissions(context, PermissionManager.requiredBluetoothScanPermissions())) {
            viewModel.startBleScan()
        }
    }

    LaunchedEffect(state.selectedTab, hasClassicPerms) {
        if (state.selectedTab == AdapterType.BLUETOOTH_CLASSIC && hasClassicPerms) {
            viewModel.refreshPairedClassicDevices()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopBleScan()
        }
    }

    Scaffold(
        containerColor = ObdColors.Background,
        topBar = {
            TopAppBar(
                title = { Text("Adapter Connection", color = ObdColors.TextPrimary) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("connection_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = ObdColors.TextPrimary
                        )
                    }
                },
                actions = {
                    LinkPhasePill(
                        phase = state.linkPhase,
                        isDemoMode = false,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObdColors.Background)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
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
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                        border = BorderStroke(1.dp, ObdColors.Primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().testTag("auto_connect_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.autoConnectState.status.label,
                                        color = ObdColors.Primary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = state.autoConnectState.statusMessage,
                                        color = ObdColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                Button(
                                    onClick = { viewModel.runAutoConnect() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ObdColors.Primary,
                                        contentColor = ObdColors.Background
                                    ),
                                    modifier = Modifier.height(44.dp).testTag("connection_auto_connect_button")
                                ) {
                                    Icon(Icons.Default.BluetoothConnected, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.autoConnect, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            state.autoConnectState.trustedAdapter?.let { trusted ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Trusted: ${trusted.name} (${trusted.address})",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = ObdColors.Success,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TextButton(onClick = { viewModel.forgetTrustedAdapter() }) {
                                        Text("Forget", color = ObdColors.Warning, fontSize = 11.sp)
                                    }
                                }
                            }

                            if (state.autoConnectState.status == AutoConnectStatus.AWAITING_USER_CHOICE &&
                                state.autoConnectState.candidateDevices.isNotEmpty()
                            ) {
                                Text(
                                    text = "Multiple compatible OBD adapters found — pick once to remember:",
                                    color = ObdColors.Warning,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                state.autoConnectState.candidateDevices.forEach { candidate ->
                                    AdapterDeviceRow(
                                        device = candidate,
                                        onClick = { viewModel.selectTrustedAdapterCandidate(candidate) }
                                    )
                                }
                            }
                        }
                    }
                }

                state.adapterCapabilities?.let { caps ->
                    item {
                        AdapterCapabilityBanner(capabilities = caps)
                    }
                }

                item {
                    ConnectionStatusBanner(
                        state = state,
                        onDisconnect = { viewModel.disconnect() },
                        onRetry = { viewModel.retry() },
                        onToggleAutoReconnect = { viewModel.setAutoReconnect(it) }
                    )
                }

                item {
                    val tabs = AdapterType.entries
                    val selectedIndex = tabs.indexOf(state.selectedTab)
                    TabRow(
                        selectedTabIndex = selectedIndex,
                        containerColor = ObdColors.CardSurface,
                        contentColor = ObdColors.Primary,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedIndex]),
                                color = ObdColors.Primary
                            )
                        },
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    ) {
                        tabs.forEach { type ->
                            Tab(
                                selected = state.selectedTab == type,
                                onClick = { viewModel.selectTab(type) },
                                text = {
                                    Text(
                                        text = type.shortLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                icon = {
                                    Icon(
                                        imageVector = when (type) {
                                            AdapterType.BLUETOOTH_CLASSIC -> Icons.Default.Bluetooth
                                            AdapterType.BLUETOOTH_LE -> Icons.AutoMirrored.Filled.BluetoothSearching
                                            AdapterType.WIFI -> Icons.Default.Wifi
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("adapter_tab_${type.name.lowercase()}")
                            )
                        }
                    }
                }

                when (state.selectedTab) {
                    AdapterType.BLUETOOTH_CLASSIC -> {
                        if (!hasClassicPerms) {
                            item {
                                PermissionRequiredCard(
                                    message = PermissionManager.permissionExplanationText(),
                                    onGrantClick = {
                                        classicPermissionLauncher.launch(classicPerms.toTypedArray())
                                    }
                                )
                            }
                        } else {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Paired Bluetooth Classic OBD Adapters",
                                        color = ObdColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    OutlinedButton(
                                        onClick = { viewModel.refreshPairedClassicDevices() },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Refresh")
                                    }
                                }
                            }
                            state.scanError?.takeIf { it.isNotBlank() }?.let { err ->
                                item {
                                    ErrorNoticeCard(message = err)
                                }
                            }
                            if (state.pairedClassicDevices.isEmpty()) {
                                item {
                                    EmptyDeviceCard(
                                        title = "No paired Bluetooth Classic OBD adapters found",
                                        subtitle = "Pair your ELM327 / OBDLink / Veepeak / Vgate adapter in Android Bluetooth Settings first, then tap Refresh."
                                    )
                                }
                            } else {
                                items(state.pairedClassicDevices, key = { it.address }) { device ->
                                    AdapterDeviceRow(
                                        device = device,
                                        onClick = { viewModel.connectBluetoothDevice(device) }
                                    )
                                }
                            }
                        }
                    }

                    AdapterType.BLUETOOTH_LE -> {
                        if (!hasBlePerms) {
                            item {
                                PermissionRequiredCard(
                                    message = PermissionManager.permissionExplanationText(),
                                    onGrantClick = {
                                        blePermissionLauncher.launch(bleScanPerms.toTypedArray())
                                    }
                                )
                            }
                        } else {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Bluetooth Low Energy (BLE) Scan",
                                            color = ObdColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (state.isScanningBle) "Scanning nearby GATT adapters..." else "Tap Scan to discover BLE ELM327 adapters",
                                            color = ObdColors.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            if (state.isScanningBle) viewModel.stopBleScan()
                                            else viewModel.startBleScan()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (state.isScanningBle) ObdColors.Warning else ObdColors.Primary,
                                            contentColor = ObdColors.Background
                                        ),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("ble_scan_button")
                                    ) {
                                        if (state.isScanningBle) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = ObdColors.Background
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Stop")
                                        } else {
                                            Text("Scan BLE", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                            state.scanError?.takeIf { it.isNotBlank() }?.let { err ->
                                item {
                                    ErrorNoticeCard(message = err)
                                }
                            }
                            if (state.bleDevices.isEmpty() && !state.isScanningBle) {
                                item {
                                    EmptyDeviceCard(
                                        title = "No BLE adapters discovered yet",
                                        subtitle = "Ensure your BLE OBD-II dongle is plugged into the vehicle OBD-II port and tap Scan BLE."
                                    )
                                }
                            } else {
                                items(state.bleDevices, key = { it.address }) { device ->
                                    AdapterDeviceRow(
                                        device = device,
                                        onClick = { viewModel.connectBluetoothDevice(device) }
                                    )
                                }
                            }
                        }
                    }

                    AdapterType.WIFI -> {
                        item {
                            WifiConnectionCard(
                                host = state.wifiHost,
                                port = state.wifiPort,
                                onHostChange = { viewModel.updateWifiHost(it) },
                                onPortChange = { viewModel.updateWifiPort(it) },
                                onConnect = { viewModel.connectWifiAdapter() }
                            )
                        }
                    }
                }

                item {
                    ConnectionLogsCard(
                        logs = state.logs,
                        onClear = { viewModel.clearLogs() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusBanner(
    state: ConnectionUiState,
    onDisconnect: () -> Unit,
    onRetry: () -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit
) {
    val active = state.connectionState is ConnectionState.Connected || state.connectionState is ConnectionState.Connecting
    val errorMsg = (state.connectionState as? ConnectionState.Error)?.message
        ?: (state.ecuState as? EcuState.EcuError)?.message

    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (errorMsg != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObdColors.DangerContainer,
                    border = BorderStroke(1.dp, ObdColors.Danger.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg,
                        color = ObdColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Reconnect", color = ObdColors.TextPrimary, fontWeight = FontWeight.Medium)
                    Text(
                        text = "Automatically retry if adapter link drops unexpectedly",
                        color = ObdColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = state.autoReconnect,
                    onCheckedChange = onToggleAutoReconnect,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObdColors.Background,
                        checkedTrackColor = ObdColors.Primary
                    ),
                    modifier = Modifier.testTag("auto_reconnect_switch")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (active) {
                    Button(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Danger),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Disconnect")
                    }
                }
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, ObdColors.Primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("manual_retry_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Manual Retry", color = ObdColors.Primary)
                }
            }
        }
    }
}

@Composable
private fun PermissionRequiredCard(
    message: String,
    onGrantClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.WarningContainer),
        border = BorderStroke(1.dp, ObdColors.Warning.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, contentDescription = null, tint = ObdColors.Warning)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Permission Required", color = ObdColors.Warning, fontWeight = FontWeight.Bold)
            }
            Text(text = message, color = ObdColors.TextPrimary, fontSize = 13.sp)
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObdColors.Warning,
                    contentColor = ObdColors.Background
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("grant_bluetooth_permission_button")
            ) {
                Text("Grant Permission", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AdapterDeviceRow(
    device: AdapterDevice,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("adapter_device_${device.address}"),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (device.type == AdapterType.BLUETOOTH_LE) Icons.AutoMirrored.Filled.BluetoothSearching else Icons.Default.Bluetooth,
                contentDescription = null,
                tint = ObdColors.Primary
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    color = ObdColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = device.address,
                    fontFamily = JetBrainsMonoFamily,
                    color = ObdColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            device.rssi?.let { rssi ->
                Text(
                    text = "$rssi dBm",
                    fontFamily = JetBrainsMonoFamily,
                    color = ObdColors.Primary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun WifiConnectionCard(
    host: String,
    port: String,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onConnect: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Wi-Fi ELM327 TCP Endpoint",
                color = ObdColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Connect your phone to the adapter's Wi-Fi hotspot first. Common defaults are 192.168.0.10:35000 (editable).",
                color = ObdColors.TextSecondary,
                fontSize = 12.sp
            )
            OutlinedTextField(
                value = host,
                onValueChange = onHostChange,
                label = { Text("Adapter IP / Host") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_host_input")
            )
            OutlinedTextField(
                value = port,
                onValueChange = onPortChange,
                label = { Text("TCP Port") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_port_input")
            )
            Button(
                onClick = onConnect,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObdColors.Primary,
                    contentColor = ObdColors.Background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("wifi_connect_button")
            ) {
                Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Connect via Wi-Fi TCP", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EmptyDeviceCard(title: String, subtitle: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, color = ObdColors.TextPrimary, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = subtitle, color = ObdColors.TextSecondary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ErrorNoticeCard(message: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ObdColors.DangerContainer,
        border = BorderStroke(1.dp, ObdColors.Danger.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            color = ObdColors.TextPrimary,
            fontSize = 13.sp,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun ConnectionLogsCard(
    logs: List<ConnectionLogEntry>,
    onClear: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("connection_logs_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CONNECTION & ELM327 LOGS (${logs.size})",
                    color = ObdColors.TextSecondary,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp
                )
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.ClearAll, contentDescription = "Clear Logs", tint = ObdColors.TextSecondary)
                }
            }

            if (logs.isEmpty()) {
                Text(
                    text = "No connection events yet.",
                    color = ObdColors.TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    logs.takeLast(25).reversed().forEach { entry ->
                        val color = when (entry.severity) {
                            LogSeverity.ERROR -> ObdColors.Danger
                            LogSeverity.WARNING -> ObdColors.Warning
                            LogSeverity.SUCCESS -> ObdColors.Success
                            LogSeverity.TX -> ObdColors.Primary
                            LogSeverity.RX -> ObdColors.TextPrimary
                            LogSeverity.INFO -> ObdColors.TextSecondary
                        }
                        Text(
                            text = "[${formatter.format(Date(entry.timestampMs))}] ${entry.source}: ${entry.message}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = color
                        )
                    }
                }
            }
        }
    }
}
