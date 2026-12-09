package com.obdautopro.ai.ui.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.ui.components.OemProfilePickerDialog
import com.obdautopro.ai.ui.components.SupportLevelChip
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.ObdColors
import com.obdautopro.ai.utils.UnitSystem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    var showOemPicker by remember { mutableStateOf(false) }

    var vehicleName by remember { mutableStateOf(state.settings.vehicleProfile.name) }
    var vehicleModel by remember { mutableStateOf(state.settings.vehicleProfile.makeModelYear) }
    var vehicleFuel by remember { mutableStateOf(state.settings.vehicleProfile.fuelType) }
    var vehicleVin by remember { mutableStateOf(state.settings.vehicleProfile.vin) }

    var wifiHost by remember { mutableStateOf(state.settings.wifiConfig.host) }
    var wifiPort by remember { mutableStateOf(state.settings.wifiConfig.port.toString()) }

    var bleServiceUuid by remember { mutableStateOf(state.settings.bleConfig.serviceUuid) }
    var bleWriteUuid by remember { mutableStateOf(state.settings.bleConfig.writeCharacteristicUuid) }
    var bleNotifyUuid by remember { mutableStateOf(state.settings.bleConfig.notifyCharacteristicUuid) }
    var bleAutoDiscover by remember { mutableStateOf(state.settings.bleConfig.autoDiscoverCharacteristics) }

    LaunchedEffect(state.settings) {
        vehicleName = state.settings.vehicleProfile.name
        vehicleModel = state.settings.vehicleProfile.makeModelYear
        vehicleFuel = state.settings.vehicleProfile.fuelType
        vehicleVin = state.settings.vehicleProfile.vin
        wifiHost = state.settings.wifiConfig.host
        wifiPort = state.settings.wifiConfig.port.toString()
        bleServiceUuid = state.settings.bleConfig.serviceUuid
        bleWriteUuid = state.settings.bleConfig.writeCharacteristicUuid
        bleNotifyUuid = state.settings.bleConfig.notifyCharacteristicUuid
        bleAutoDiscover = state.settings.bleConfig.autoDiscoverCharacteristics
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(strings.settingsLabel, style = MaterialTheme.typography.headlineSmall, color = ObdColors.TextPrimary)
                Text("Adapters, ${ManufacturerProfileDatabase.ALL_PROFILES.size}-Profile OEM Database v${ManufacturerProfileDatabase.DATABASE_VERSION}, Language & Profiles", style = MaterialTheme.typography.bodyMedium, color = ObdColors.TextSecondary)
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(strings.appLanguage, color = ObdColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = state.settings.aiLanguage == lang,
                                    onClick = { viewModel.setAiLanguage(lang) },
                                    label = { Text(lang.displayName, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ObdColors.PrimaryContainer,
                                        selectedLabelColor = ObdColors.Primary
                                    ),
                                    modifier = Modifier.testTag("settings_lang_${lang.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, if (state.isDemoMode) ObdColors.Warning else ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Demo Mode (Simulated Telemetry)",
                                color = if (state.isDemoMode) ObdColors.Warning else ObdColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Completely isolated from real ELM327 connections. Generates simulated sensors, ECUs, DTCs, and reports for offline evaluation.",
                                color = ObdColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = state.isDemoMode,
                            onCheckedChange = { viewModel.setDemoMode(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = ObdColors.Background, checkedTrackColor = ObdColors.Warning),
                            modifier = Modifier.testTag("settings_demo_switch")
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
                    border = BorderStroke(1.dp, ObdColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Universal OEM Diagnostic Profile", color = ObdColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(state.matchedOemProfile.manufacturerName, color = ObdColors.Primary, fontWeight = FontWeight.Bold)
                                    SupportLevelChip(supportLevel = state.matchedOemProfile.oemPidSupport)
                                }
                                Text(
                                    text = "${state.matchedOemProfile.region.displayName} • ${state.matchedOemProfile.vehicleCompatibility}",
                                    color = ObdColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            OutlinedButton(
                                onClick = { showOemPicker = true },
                                modifier = Modifier.testTag("settings_pick_oem_button")
                            ) {
                                Text("Change (${ManufacturerProfileDatabase.ALL_PROFILES.size})")
                            }
                        }

                        Text("ECU Response Timeout", color = ObdColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1500L, 2500L, 4000L, 6000L).forEach { ms ->
                                FilterChip(
                                    selected = state.settings.ecuTimeoutMs == ms,
                                    onClick = { viewModel.setEcuTimeout(ms) },
                                    label = { Text("${ms}ms", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp) }
                                )
                            }
                        }

                        Text("Measurement Units", color = ObdColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            UnitSystem.entries.forEach { system ->
                                FilterChip(
                                    selected = state.settings.unitSystem == system,
                                    onClick = { viewModel.setUnitSystem(system) },
                                    label = { Text(system.displayName, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ObdColors.PrimaryContainer,
                                        selectedLabelColor = ObdColors.Primary
                                    )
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
                                Text("Watchdog automatically retries trusted OBD adapter on link loss", color = ObdColors.TextSecondary, fontSize = 12.sp)
                            }
                            Switch(
                                checked = state.settings.autoReconnect,
                                onCheckedChange = { viewModel.setAutoReconnect(it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = ObdColors.Background, checkedTrackColor = ObdColors.Primary)
                            )
                        }

                        state.settings.trustedAdapter?.let { trusted ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObdColors.CardElevated,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Trusted Adapter", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextMuted)
                                        Text("${trusted.name} (${trusted.address})", color = ObdColors.TextPrimary, fontSize = 13.sp)
                                    }
                                    TextButton(onClick = { viewModel.forgetTrustedAdapter() }) {
                                        Text("Forget", color = ObdColors.Warning)
                                    }
                                }
                            }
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Vehicle Profile & Saved VINs", color = ObdColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(value = vehicleName, onValueChange = { vehicleName = it }, label = { Text("Profile Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = vehicleModel, onValueChange = { vehicleModel = it }, label = { Text("Make / Model / Year") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = vehicleFuel, onValueChange = { vehicleFuel = it }, label = { Text("Fuel / Powertrain") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = vehicleVin, onValueChange = { vehicleVin = it.uppercase() }, label = { Text("VIN (17 characters)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = { viewModel.saveVehicleProfile(vehicleName, vehicleModel, vehicleFuel, vehicleVin) },
                            colors = ButtonDefaults.buttonColors(containerColor = ObdColors.Primary, contentColor = ObdColors.Background),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save Vehicle Profile", fontWeight = FontWeight.Bold)
                        }

                        if (state.savedProfiles.isNotEmpty()) {
                            Text("Locally Identified / Saved Profiles", style = MaterialTheme.typography.labelSmall, color = ObdColors.TextSecondary)
                            state.savedProfiles.take(5).forEach { p ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ObdColors.CardElevated,
                                    modifier = Modifier.fillMaxWidth().clickable { viewModel.selectSavedProfile(p) }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("${p.name} • ${p.makeModelYear}", color = ObdColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text("VIN: ${p.vin.ifBlank { "Manual" }} • ${p.fuelType}", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = ObdColors.TextSecondary)
                                    }
                                }
                            }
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Wi-Fi & BLE Adapter Defaults", color = ObdColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(value = wifiHost, onValueChange = { wifiHost = it }, label = { Text("Default Wi-Fi IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            value = wifiPort,
                            onValueChange = { wifiPort = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Default Wi-Fi Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val parsedPort = wifiPort.toIntOrNull()?.coerceIn(1, 65535) ?: WifiConfig.DEFAULT_PORT
                                viewModel.saveWifiDefaults(wifiHost.ifBlank { WifiConfig.DEFAULT_HOST }, parsedPort)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ObdColors.CardElevated, contentColor = ObdColors.Primary),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save Wi-Fi Defaults")
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("BLE Auto-Discover Characteristics", color = ObdColors.TextPrimary, fontSize = 14.sp)
                                Text("Fallback to FFF0/FFE0/Nordic UART if custom UUIDs absent", color = ObdColors.TextSecondary, fontSize = 12.sp)
                            }
                            Switch(checked = bleAutoDiscover, onCheckedChange = { bleAutoDiscover = it })
                        }
                        OutlinedTextField(value = bleServiceUuid, onValueChange = { bleServiceUuid = it }, label = { Text("BLE Service UUID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = bleWriteUuid, onValueChange = { bleWriteUuid = it }, label = { Text("BLE Write Characteristic UUID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = bleNotifyUuid, onValueChange = { bleNotifyUuid = it }, label = { Text("BLE Notify Characteristic UUID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                viewModel.saveBleConfig(
                                    BleAdapterConfig(
                                        serviceUuid = bleServiceUuid,
                                        writeCharacteristicUuid = bleWriteUuid,
                                        notifyCharacteristicUuid = bleNotifyUuid,
                                        autoDiscoverCharacteristics = bleAutoDiscover
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ObdColors.CardElevated, contentColor = ObdColors.Primary),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save BLE GATT Configuration")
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
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Session Logs", color = ObdColors.TextPrimary, fontWeight = FontWeight.Medium)
                            Text("${state.logs.size} buffered adapter & ELM327 events", fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = ObdColors.TextSecondary)
                        }
                        IconButton(onClick = { viewModel.clearLogs() }) {
                            Icon(Icons.Default.ClearAll, contentDescription = "Clear Logs", tint = ObdColors.TextSecondary)
                        }
                    }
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
