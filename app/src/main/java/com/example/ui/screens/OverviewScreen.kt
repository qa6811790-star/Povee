package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.PerformanceMode
import com.example.data.TelemetrySampleEntity
import com.example.ipc.PeerLinkStatus
import com.example.monitoring.DeviceTelemetrySnapshot
import com.example.ui.components.ConnectionStateBadge
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LiveLineChart
import com.example.ui.components.MetricGaugeArc
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.BluePurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NavyVoid
import com.example.ui.theme.NeonMint
import com.example.ui.theme.ThermalAmber

@Composable
fun OverviewScreen(
    telemetry: DeviceTelemetrySnapshot,
    linkStatus: PeerLinkStatus,
    activeMode: PerformanceMode,
    samples: List<TelemetrySampleEntity>,
    onSelectMode: (PerformanceMode) -> Unit,
    onRefreshProbe: () -> Unit,
    onOpenLinkTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ramUsedFraction = remember(telemetry.totalRamBytes, telemetry.availableRamBytes) {
        if (telemetry.totalRamBytes > 0L) {
            (telemetry.totalRamBytes - telemetry.availableRamBytes).toFloat() / telemetry.totalRamBytes.toFloat()
        } else null
    }
    val batteryFraction = if (telemetry.batteryPercent >= 0) telemetry.batteryPercent / 100f else null

    val ramSeries = remember(samples) {
        samples.asReversed().mapNotNull { s ->
            if (s.totalRamBytes > 0L) {
                ((s.totalRamBytes - s.availableRamBytes).toFloat() / s.totalRamBytes.toFloat()) * 100f
            } else null
        }
    }
    val tempSeries = remember(samples) {
        samples.asReversed().mapNotNull { s -> if (s.batteryTempC > 0f) s.batteryTempC else null }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("overview_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Header Card with generated wireframe artwork
        item {
            HeroBannerCard(
                linkStatus = linkStatus,
                activeMode = activeMode,
                onRefreshProbe = onRefreshProbe,
                onOpenLinkTab = onOpenLinkTab
            )
        }

        // Quick Performance Modes Row
        item {
            SectionHeader(title = stringResource(R.string.section_quick_modes))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PerformanceMode.entries.forEach { mode ->
                    val selected = mode == activeMode
                    val accent = when (mode) {
                        PerformanceMode.THERMAL_PROTECTION -> ThermalAmber
                        PerformanceMode.PERFORMANCE -> ElectricCyan
                        PerformanceMode.RENDERING_3D -> BluePurple
                        PerformanceMode.BALANCED -> NeonMint
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("quick_mode_${mode.id.lowercase()}")
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectMode(mode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.shortTitle,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Live Device Telemetry Header
        item {
            SectionHeader(title = stringResource(R.string.section_live_telemetry))
        }

        // RAM & Battery Gauges Side-by-Side
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val totalGb = telemetry.totalRamBytes / (1024f * 1024f * 1024f)
                val availGb = telemetry.availableRamBytes / (1024f * 1024f * 1024f)
                val pressureColor = when (telemetry.memoryPressureLabel) {
                    "CRITICAL" -> AlertCoral
                    "HIGH" -> ThermalAmber
                    "MODERATE" -> ElectricCyan
                    else -> NeonMint
                }
                TelemetryCard(modifier = Modifier.weight(1f), contentPadding = 14.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Memory,
                            contentDescription = stringResource(R.string.cd_ram_icon),
                            tint = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "RAM",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        MetricGaugeArc(
                            fraction = ramUsedFraction,
                            accent = pressureColor,
                            centerValue = ramUsedFraction?.let { "${(it * 100).toInt()}%" } ?: "N/A",
                            centerSubLabel = "USED"
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (totalGb > 0f) "${"%.1f".format(availGb)} / ${"%.1f".format(totalGb)} GB free" else "Unavailable",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Pressure: ${telemetry.memoryPressureLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = pressureColor,
                        maxLines = 1
                    )
                }

                TelemetryCard(modifier = Modifier.weight(1f), contentPadding = 14.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (telemetry.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = stringResource(R.string.cd_battery_icon),
                            tint = NeonMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "BATTERY",
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonMint
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        MetricGaugeArc(
                            fraction = batteryFraction,
                            accent = if ((telemetry.batteryPercent in 0..20) && !telemetry.isCharging) AlertCoral else NeonMint,
                            centerValue = if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "N/A",
                            centerSubLabel = if (telemetry.isCharging) "CHG" else "BAT"
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "${telemetry.batteryStatusLabel} (${telemetry.batteryPluggedLabel})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (telemetry.batteryTempC.isFinite()) {
                            "Temp: ${"%.1f".format(telemetry.batteryTempC)}°C • ${telemetry.batteryHealthLabel}"
                        } else {
                            "Temp: N/A • ${telemetry.batteryHealthLabel}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Thermal Status Card
        item {
            val thermalAccent = when (telemetry.thermalStatusCode ?: -1) {
                0 -> NeonMint
                1, 2 -> ThermalAmber
                in 3..6 -> AlertCoral
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            TelemetryCard(borderColor = thermalAccent.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Thermostat,
                            contentDescription = stringResource(R.string.cd_thermal_icon),
                            tint = thermalAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "ANDROID THERMAL STATUS",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = telemetry.thermalStatusLabel,
                                style = MaterialTheme.typography.titleMedium.copy(color = thermalAccent)
                            )
                        }
                    }
                    telemetry.thermalHeadroom?.let { hr ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = thermalAccent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "HDR ${"%.2f".format(hr)}",
                                style = MaterialTheme.typography.labelSmall.copy(color = thermalAccent),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = telemetry.thermalApiNote.ifBlank { "Checking PowerManager thermal support..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // CPU Info Card (honestly reporting OS restrictions)
        item {
            TelemetryCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.DeveloperBoard,
                        contentDescription = stringResource(R.string.cd_cpu_icon),
                        tint = BluePurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "CPU & PLATFORM",
                        style = MaterialTheme.typography.titleSmall,
                        color = BluePurple
                    )
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("SoC / Hardware", telemetry.socInfo)
                KeyValueRow("Cores / ABIs", "${telemetry.cpuCores} cores • ${telemetry.abis}")
                KeyValueRow(
                    "System CPU Usage",
                    telemetry.systemCpuPercent?.let { "${"%.1f".format(it)}%" } ?: telemetry.systemCpuStatus,
                    valueColor = if (telemetry.systemCpuPercent != null) ElectricCyan else ThermalAmber
                )
                KeyValueRow(
                    "Power Engine CPU",
                    telemetry.appCpuPercent?.let { "${"%.2f".format(it)}%" } ?: "Sampling...",
                    valueColor = ElectricCyan
                )
                KeyValueRow(
                    "Core Frequencies",
                    if (telemetry.currentCpuFreqMhz.isNotEmpty()) {
                        telemetry.currentCpuFreqMhz.take(4).joinToString(" / ") { "${it}MHz" }
                    } else {
                        telemetry.cpuFreqStatus
                    }
                )
                KeyValueRow(
                    "Power Engine Heap / PSS",
                    "${telemetry.appHeapUsedBytes / (1024 * 1024)} MB / ${telemetry.appPssKb / 1024} MB PSS"
                )
            }
        }

        // GPU Info Card (real EGL14 probe + honest utilization status)
        item {
            TelemetryCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.VideogameAsset,
                        contentDescription = stringResource(R.string.cd_gpu_icon),
                        tint = ElectricCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "GPU & GRAPHICS",
                        style = MaterialTheme.typography.titleSmall,
                        color = ElectricCyan
                    )
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Renderer", telemetry.gpuRenderer)
                KeyValueRow("Vendor", telemetry.gpuVendor)
                KeyValueRow("OpenGL ES", telemetry.glVersion)
                KeyValueRow(
                    "Live GPU Utilization",
                    telemetry.gpuUsageStatus,
                    valueColor = ThermalAmber
                )
            }
        }

        // Live Telemetry Stream Charts
        item {
            SectionHeader(title = stringResource(R.string.section_trend_chart))
            Spacer(Modifier.height(8.dp))
            TelemetryCard {
                Text(
                    text = "SYSTEM RAM UTILIZATION (%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
                Spacer(Modifier.height(8.dp))
                LiveLineChart(
                    values = ramSeries,
                    minBound = 0f,
                    maxBound = 100f,
                    lineColor = ElectricCyan,
                    unitSuffix = "%",
                    emptyLabel = "Collecting live RAM samples..."
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "BATTERY TEMPERATURE (°C)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ThermalAmber
                )
                Spacer(Modifier.height(8.dp))
                LiveLineChart(
                    values = tempSeries,
                    minBound = 15f,
                    maxBound = 55f,
                    lineColor = ThermalAmber,
                    unitSuffix = "°C",
                    emptyLabel = "Battery temperature sensor unavailable or collecting..."
                )
            }
        }
    }
}

@Composable
private fun HeroBannerCard(
    linkStatus: PeerLinkStatus,
    activeMode: PerformanceMode,
    onRefreshProbe: () -> Unit,
    onOpenLinkTab: () -> Unit
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_engine_hero_bg_1798539468284)
    } else null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable { onOpenLinkTab() },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(ElectricCyan.copy(alpha = 0.55f), BluePurple.copy(alpha = 0.55f)))
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_engine_hero_bg_1798539468284,
                contentDescription = stringResource(R.string.cd_hero_banner),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                NavyVoid.copy(alpha = 0.52f),
                                NavyVoid.copy(alpha = 0.88f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ConnectionStateBadge(state = linkStatus.state)
                    IconButton(
                        onClick = onRefreshProbe,
                        modifier = Modifier.testTag("refresh_probe_button")
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh_hardware),
                            tint = ElectricCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.app_full_title),
                    style = MaterialTheme.typography.titleLarge.copy(color = Color.White),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = linkStatus.peerIdentity?.let {
                        "Peer: ${it.appName} v${it.versionName} (${it.packageName})"
                    } ?: linkStatus.statusDetail,
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BluePurple.copy(alpha = 0.25f)
                    ) {
                        Text(
                            text = activeMode.title,
                            style = MaterialTheme.typography.labelSmall.copy(color = ElectricCyan),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${activeMode.pollingIntervalMs}ms poll",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
