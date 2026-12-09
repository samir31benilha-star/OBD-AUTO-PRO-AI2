package com.obdautopro.ai.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Upcoming
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.obdautopro.ai.R
import com.obdautopro.ai.data.obd.ManufacturerProfileDatabase
import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.AdapterTier
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.OemRegion
import com.obdautopro.ai.domain.models.ReportHealthStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SupportLevel
import com.obdautopro.ai.domain.models.VehicleLinkPhase
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.LocalAppStrings
import com.obdautopro.ai.ui.theme.ObdColors

@Composable
fun ObdBrandHeader(
    isDemoMode: Boolean,
    adapterType: AdapterType?,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_art),
                contentDescription = stringResource(id = R.string.cd_app_logo),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, ObdColors.Primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "OBD Auto Pro AI",
                    style = MaterialTheme.typography.titleMedium,
                    color = ObdColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.smartDiagnosticTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = ObdColors.Primary,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AdapterTypeBadge(
            adapterType = adapterType,
            isDemoMode = isDemoMode
        )
    }
}

@Composable
fun AdapterTypeBadge(
    adapterType: AdapterType?,
    isDemoMode: Boolean,
    modifier: Modifier = Modifier
) {
    val (label, icon, tint) = when {
        isDemoMode -> Triple("DEMO", Icons.Default.Science, ObdColors.Warning)
        adapterType == AdapterType.BLUETOOTH_CLASSIC -> Triple("BT CLASSIC", Icons.Default.Bluetooth, ObdColors.Primary)
        adapterType == AdapterType.BLUETOOTH_LE -> Triple("BLE GATT", Icons.AutoMirrored.Filled.BluetoothSearching, ObdColors.Primary)
        adapterType == AdapterType.WIFI -> Triple("WI-FI TCP", Icons.Default.Wifi, ObdColors.Primary)
        else -> Triple("NO ADAPTER", Icons.Default.Bluetooth, ObdColors.TextMuted)
    }

    Surface(
        modifier = modifier.testTag("adapter_type_badge"),
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun DemoModeBanner(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("demo_mode_banner"),
        shape = RoundedCornerShape(12.dp),
        color = ObdColors.WarningContainer,
        border = BorderStroke(1.dp, ObdColors.Warning.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Science,
                contentDescription = null,
                tint = ObdColors.Warning,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = stringResource(id = R.string.demo_mode_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = ObdColors.Warning,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(id = R.string.demo_mode_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.TextPrimary
                )
            }
        }
    }
}

@Composable
fun LinkPhasePill(
    phase: VehicleLinkPhase,
    isDemoMode: Boolean,
    modifier: Modifier = Modifier
) {
    val (text, color) = if (isDemoMode) {
        "DEMO MODE ACTIVE" to ObdColors.Warning
    } else {
        when (phase) {
            VehicleLinkPhase.DISCONNECTED -> phase.label to ObdColors.TextMuted
            VehicleLinkPhase.ADAPTER_CONNECTING -> phase.label to ObdColors.Primary
            VehicleLinkPhase.ADAPTER_CONNECTED -> phase.label to ObdColors.Primary
            VehicleLinkPhase.INITIALIZING_ADAPTER -> phase.label to ObdColors.Warning
            VehicleLinkPhase.DETECTING_ECU_PROTOCOL -> phase.label to ObdColors.Warning
            VehicleLinkPhase.ECU_CONNECTED -> phase.label to ObdColors.Success
            VehicleLinkPhase.ECU_COMMUNICATION_ERROR -> phase.label to ObdColors.Danger
        }
    }

    Surface(
        modifier = modifier.testTag("vehicle_link_phase_pill"),
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SensorAvailabilityBadge(
    availability: SensorAvailability,
    isSimulated: Boolean = false,
    modifier: Modifier = Modifier
) {
    val (label, color) = when (availability) {
        SensorAvailability.SUPPORTED -> if (isSimulated) "DEMO" to ObdColors.Warning else "SUPPORTED" to ObdColors.Success
        SensorAvailability.UNSUPPORTED_BY_ECU -> "NOT SUPPORTED BY ECU" to ObdColors.Warning
        SensorAvailability.NO_RESPONSE -> "NO RESPONSE" to ObdColors.Danger
        SensorAvailability.TIMEOUT -> "TIMEOUT" to ObdColors.Danger
        SensorAvailability.INVALID_RESPONSE -> "INVALID" to ObdColors.Warning
        SensorAvailability.NOT_YET_TESTED -> "NOT TESTED" to ObdColors.TextMuted
        SensorAvailability.OEM_DATA_REQUIRED -> "OEM REQUIRED" to ObdColors.Primary
        SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION -> "PENDING VERIFY" to ObdColors.Warning
        SensorAvailability.DEFINITION_REQUIRED -> "DEFINITION REQUIRED" to ObdColors.TextMuted
        SensorAvailability.ADAPTER_ERROR -> "ADAPTER ERR" to ObdColors.Danger
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun ConfidenceBadge(
    confidence: IdentificationConfidence,
    modifier: Modifier = Modifier
) {
    val color = when (confidence) {
        IdentificationConfidence.CONFIRMED -> ObdColors.Success
        IdentificationConfidence.PARTIALLY_IDENTIFIED -> ObdColors.Warning
        IdentificationConfidence.ESTIMATED -> ObdColors.Primary
        IdentificationConfidence.UNKNOWN -> ObdColors.TextMuted
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = confidence.label.uppercase(),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun SupportLevelChip(
    supportLevel: SupportLevel,
    modifier: Modifier = Modifier
) {
    val color = when (supportLevel) {
        SupportLevel.VERIFIED -> ObdColors.Success
        SupportLevel.PARTIALLY_SUPPORTED -> ObdColors.Warning
        SupportLevel.UNAVAILABLE -> ObdColors.TextMuted
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Text(
            text = supportLevel.label.uppercase(),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun AdapterCapabilityBanner(
    capabilities: AdapterCapabilities,
    modifier: Modifier = Modifier
) {
    val isLimited = capabilities.tier == AdapterTier.CLONE_ELM_LIMITED || !capabilities.canRunUniversalOemDiagnostics
    val accent = if (isLimited) ObdColors.Warning else ObdColors.Success
    val bg = if (isLimited) ObdColors.WarningContainer else ObdColors.SuccessContainer

    Surface(
        modifier = modifier.fillMaxWidth().testTag("adapter_capability_banner"),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isLimited) Icons.Default.Warning else Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${capabilities.tier.label} • ${capabilities.firmwareVersion}",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = if (capabilities.canRunUniversalOemDiagnostics) {
                    "Extended CAN / Multi-ECU addressing (${capabilities.supportsMultiEcuAddressing}) / ISO-TP (${capabilities.supportsIsoTp}) verified."
                } else {
                    "Limited clone adapter: ${capabilities.warnings.firstOrNull() ?: "Multi-ECU UDS addressing unsupported; standard Mode 01/03 active."}"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 12.sp,
                color = ObdColors.TextPrimary
            )
        }
    }
}

@Composable
fun HealthStatusBanner(
    status: ReportHealthStatus,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val (color, bg, icon) = when (status) {
        ReportHealthStatus.GREEN -> Triple(ObdColors.Success, ObdColors.SuccessContainer, Icons.Default.CheckCircle)
        ReportHealthStatus.ORANGE -> Triple(ObdColors.Warning, ObdColors.WarningContainer, Icons.Default.Warning)
        ReportHealthStatus.RED -> Triple(ObdColors.Danger, ObdColors.DangerContainer, Icons.Default.Error)
        ReportHealthStatus.NO_COMMUNICATION -> Triple(ObdColors.Danger, ObdColors.DangerContainer, Icons.Default.WifiOff)
        ReportHealthStatus.GRAY -> Triple(ObdColors.TextMuted, ObdColors.CardElevated, Icons.Default.HelpOutline)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, color.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = status.label,
                tint = color,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = status.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = color,
                    fontWeight = FontWeight.Bold
                )
                if (subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObdColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun Phase2ComingSoonCard(
    title: String,
    description: String,
    icon: ImageVector = Icons.Default.Upcoming,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ObdColors.CardSurface),
        border = BorderStroke(1.dp, ObdColors.CardBorder),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObdColors.Primary.copy(alpha = 0.12f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = ObdColors.Primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ObdColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ObdColors.TextSecondary
                )
            }
        }
    }
}

@Composable
fun OemProfilePickerDialog(
    selectedProfileId: String,
    onSelect: (OemManufacturerProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedRegion by remember { mutableStateOf<OemRegion?>(null) }

    val allProfiles = remember {
        listOf(ManufacturerProfileDatabase.GENERIC_OBD_PROFILE) +
            ManufacturerProfileDatabase.ALL_PROFILES
    }
    val filtered = allProfiles.filter { p ->
        val matchesRegion = selectedRegion == null || p.region == selectedRegion ||
            p.id == ManufacturerProfileDatabase.GENERIC_OBD_PROFILE.id
        val q = search.trim().lowercase()
        val matchesQuery = q.isEmpty() ||
            p.manufacturerName.lowercase().contains(q) ||
            p.vehicleCompatibility.lowercase().contains(q) ||
            p.region.displayName.lowercase().contains(q)
        matchesRegion && matchesQuery
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObdColors.CardSurface,
        title = {
            Text(
                text = "Select OEM Profile (${ManufacturerProfileDatabase.ALL_PROFILES.size} Brands)",
                color = ObdColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search brand or region") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedRegion == null,
                            onClick = { selectedRegion = null },
                            label = { Text("All", fontSize = 11.sp) }
                        )
                    }
                    items(OemRegion.entries.size) { idx ->
                        val reg = OemRegion.entries[idx]
                        FilterChip(
                            selected = selectedRegion == reg,
                            onClick = { selectedRegion = if (selectedRegion == reg) null else reg },
                            label = { Text(reg.displayName, fontSize = 11.sp) }
                        )
                    }
                }
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered.size, key = { filtered[it].id }) { idx ->
                        val profile = filtered[idx]
                        val isSelected = profile.id == selectedProfileId
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) ObdColors.PrimaryContainer else ObdColors.CardElevated,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) ObdColors.Primary else ObdColors.CardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelect(profile)
                                    onDismiss()
                                }
                                .testTag("oem_pick_${profile.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = profile.manufacturerName,
                                        color = if (isSelected) ObdColors.Primary else ObdColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    SupportLevelChip(supportLevel = profile.oemPidSupport)
                                }
                                Text(
                                    text = "${profile.region.displayName} • ${profile.vehicleCompatibility}",
                                    color = ObdColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ObdColors.TextSecondary)
            }
        }
    )
}

