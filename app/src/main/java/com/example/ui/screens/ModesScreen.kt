package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.PerformanceMode
import com.example.data.OptimizationLogEntity
import com.example.optimization.OptimizationRuntimeState
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.BluePurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NeonMint
import com.example.ui.theme.ThermalAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ModesScreen(
    optimizerState: OptimizationRuntimeState,
    autoThermalProtection: Boolean,
    optimizationLogs: List<OptimizationLogEntity>,
    onApplyMode: (PerformanceMode) -> Unit,
    onToggleAutoThermal: (Boolean) -> Unit,
    onTrimCache: () -> Unit,
    onRefreshProbe: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("modes_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(title = stringResource(R.string.section_quick_modes))
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.msg_no_root_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(PerformanceMode.entries) { mode ->
            val selected = optimizerState.activeMode == mode
            val accent = modeAccentColor(mode)
            val icon = when (mode) {
                PerformanceMode.BALANCED -> Icons.Rounded.Balance
                PerformanceMode.PERFORMANCE -> Icons.Rounded.Speed
                PerformanceMode.RENDERING_3D -> Icons.Rounded.ViewInAr
                PerformanceMode.THERMAL_PROTECTION -> Icons.Rounded.Thermostat
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mode_card_${mode.id.lowercase()}")
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onApplyMode(mode) },
                shape = MaterialTheme.shapes.medium,
                color = if (selected) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(icon, contentDescription = mode.title, tint = accent, modifier = Modifier.size(22.dp))
                            Text(
                                text = mode.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        if (selected) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Active mode",
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = mode.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    KeyValueRow("LOD Bias Target", mode.lodLabel)
                    KeyValueRow("Max Texture Cap", "${mode.maxTextureDimension} px")
                    KeyValueRow("Mesh Workers Limit", "${mode.maxConcurrentMeshWorkers} concurrent")
                    KeyValueRow("Target Frame Time", "${"%.1f".format(mode.targetFrameTimeMs)} ms")
                    KeyValueRow("Telemetry Sampling", "${mode.pollingIntervalMs} ms")
                    KeyValueRow(
                        "Background Tasks",
                        if (mode.throttleBackgroundTasks) "Throttled / Scheduled" else "Standard Priority"
                    )
                }
            }
        }

        // Safe Controls & ADPF Status
        item {
            SectionHeader(title = stringResource(R.string.section_safe_controls))
            Spacer(Modifier.height(8.dp))
            TelemetryCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = ThermalAmber, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Thermal-Aware Auto Protection",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "Engages Thermal Protection automatically at Android SEVERE status or higher.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoThermalProtection,
                        onCheckedChange = onToggleAutoThermal,
                        modifier = Modifier.testTag("auto_thermal_switch"),
                        colors = SwitchDefaults.colors(checkedThumbColor = ThermalAmber, checkedTrackColor = ThermalAmber.copy(alpha = 0.35f))
                    )
                }
                Spacer(Modifier.height(12.dp))
                KeyValueRow(
                    "ADPF PerformanceHint",
                    optimizerState.hintSessionNote,
                    valueColor = if (optimizerState.hintSessionActive) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant
                )
                optimizerState.lastCacheTrimMs?.let { ts ->
                    KeyValueRow("Last Cache Trim", timeFmt.format(Date(ts)))
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onTrimCache,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("trim_cache_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.action_trim_cache), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onRefreshProbe,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("modes_refresh_probe_button"),
                        border = BorderStroke(1.dp, BluePurple)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = BluePurple, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Re-Probe", color = BluePurple, maxLines = 1)
                    }
                }
            }
        }

        // Optimization Audit History
        item {
            SectionHeader(title = stringResource(R.string.section_optimization_history))
        }

        if (optimizationLogs.isEmpty()) {
            item {
                TelemetryCard {
                    Text(
                        text = stringResource(R.string.msg_no_optimization_logs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(optimizationLogs.take(20), key = { it.id }) { log ->
                TelemetryCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = log.profileName,
                            style = MaterialTheme.typography.labelLarge.copy(color = ElectricCyan)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BluePurple.copy(alpha = 0.22f)
                        ) {
                            Text(
                                text = "${log.appliedBy} • ${timeFmt.format(Date(log.timestampMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = log.action,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = log.outcome,
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonMint
                    )
                }
            }
        }
    }
}

private fun modeAccentColor(mode: PerformanceMode): Color = when (mode) {
    PerformanceMode.BALANCED -> NeonMint
    PerformanceMode.PERFORMANCE -> ElectricCyan
    PerformanceMode.RENDERING_3D -> BluePurple
    PerformanceMode.THERMAL_PROTECTION -> ThermalAmber
}
