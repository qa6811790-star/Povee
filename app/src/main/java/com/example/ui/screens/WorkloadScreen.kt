package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.TelemetrySampleEntity
import com.example.ipc.PeerLinkStatus
import com.example.ui.components.ConnectionStateBadge
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LiveLineChart
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.BluePurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NeonMint
import com.example.ui.theme.ThermalAmber
import com.polyforge.ipc.PolyforgeTelemetry

@Composable
fun WorkloadScreen(
    linkStatus: PeerLinkStatus,
    workload: PolyforgeTelemetry?,
    samples: List<TelemetrySampleEntity>,
    onGoToLink: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fpsSeries = remember(samples) {
        samples.asReversed().mapNotNull { it.polyforgeFps }
    }
    val memSeries = remember(samples) {
        samples.asReversed().mapNotNull { it.polyforgeMemMb }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("workload_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = stringResource(R.string.section_polyforge_workload),
                trailing = { ConnectionStateBadge(state = linkStatus.state) }
            )
        }

        if (workload == null) {
            item {
                TelemetryCard(borderColor = MaterialTheme.colorScheme.outline) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.LinkOff,
                            contentDescription = "Disconnected",
                            tint = ElectricCyan,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No Live POLYFORGE 3D Telemetry",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = stringResource(R.string.msg_awaiting_polyforge),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        KeyValueRow("Peer Package", linkStatus.peerIdentity?.packageName ?: "com.polyforge.studio3d")
                        KeyValueRow("IPC Status", linkStatus.statusDetail)
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onGoToLink,
                            modifier = Modifier.testTag("workload_open_link_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
                        ) {
                            Text("Open Link & Trust Console")
                        }
                    }
                }
            }
        } else {
            item {
                TelemetryCard(borderColor = ElectricCyan.copy(alpha = 0.55f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ViewInAr,
                            contentDescription = "3D operation",
                            tint = ElectricCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "ACTIVE OPERATION",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = workload.activeOperation,
                                style = MaterialTheme.typography.titleLarge.copy(color = ElectricCyan)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    KeyValueRow("Active Model", workload.modelName.ifBlank { "None loaded" })
                    KeyValueRow(
                        "Operation Duration",
                        if (workload.operationDurationMs >= 0L) formatDuration(workload.operationDurationMs) else "N/A"
                    )
                    KeyValueRow(
                        "Active LOD Level",
                        if (workload.activeLodLevel >= 0) "LOD ${workload.activeLodLevel}" else "N/A"
                    )
                    KeyValueRow(
                        "Errors Reported",
                        workload.errorCount.toString(),
                        valueColor = if (workload.errorCount > 0) AlertCoral else NeonMint
                    )
                }
            }

            item {
                TelemetryCard {
                    Text(
                        text = "IMPORT & EXPORT PIPELINES",
                        style = MaterialTheme.typography.labelMedium,
                        color = BluePurple
                    )
                    Spacer(Modifier.height(10.dp))
                    ProgressMetricRow("3D Model Import Progress", workload.importProgress, ElectricCyan)
                    Spacer(Modifier.height(10.dp))
                    ProgressMetricRow("Export Progress", workload.exportProgress, BluePurple)
                    Spacer(Modifier.height(10.dp))
                    ProgressMetricRow(
                        "Rendering Workload",
                        if (workload.renderingWorkloadPercent >= 0f) workload.renderingWorkloadPercent / 100f else -1f,
                        ThermalAmber
                    )
                }
            }

            item {
                TelemetryCard {
                    Text(
                        text = "GEOMETRY, MESH & TEXTURES",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Spacer(Modifier.height(8.dp))
                    KeyValueRow(
                        "Vertex Count",
                        if (workload.vertexCount >= 0L) "%,d".format(workload.vertexCount) else "Unavailable"
                    )
                    KeyValueRow(
                        "Triangle Count",
                        if (workload.triangleCount >= 0L) "%,d".format(workload.triangleCount) else "Unavailable"
                    )
                    KeyValueRow("Mesh Processing", workload.meshProcessingState)
                    KeyValueRow("Texture Loading", workload.textureLoadingState)
                    KeyValueRow(
                        "Active Textures",
                        if (workload.activeTextureCount >= 0) workload.activeTextureCount.toString() else "Unavailable"
                    )
                    KeyValueRow(
                        "POLYFORGE Memory",
                        if (workload.appMemoryUsedMb >= 0f) "${"%.1f".format(workload.appMemoryUsedMb)} MB" else "Unavailable"
                    )
                    KeyValueRow(
                        "Frame Rate / Time",
                        if (workload.fps >= 0f) {
                            val ft = if (workload.frameTimeMs >= 0f) " (${ "%.1f".format(workload.frameTimeMs) } ms)" else ""
                            "${"%.1f".format(workload.fps)} FPS$ft"
                        } else {
                            "Unavailable"
                        },
                        valueColor = NeonMint
                    )
                }
            }
        }

        // Historical graphs for any real reported POLYFORGE samples
        item {
            TelemetryCard {
                Text(
                    text = "POLYFORGE FRAME RATE HISTORY (FPS)",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonMint
                )
                Spacer(Modifier.height(8.dp))
                LiveLineChart(
                    values = fpsSeries,
                    minBound = 0f,
                    maxBound = 120f,
                    lineColor = NeonMint,
                    unitSuffix = " FPS",
                    emptyLabel = "Awaiting real frame performance reports from POLYFORGE 3D."
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "POLYFORGE MEMORY CONSUMPTION (MB)",
                    style = MaterialTheme.typography.labelSmall,
                    color = BluePurple
                )
                Spacer(Modifier.height(8.dp))
                LiveLineChart(
                    values = memSeries,
                    minBound = 0f,
                    maxBound = (memSeries.maxOrNull()?.times(1.25f) ?: 512f).coerceAtLeast(256f),
                    lineColor = BluePurple,
                    unitSuffix = " MB",
                    emptyLabel = "Awaiting real app memory telemetry from POLYFORGE 3D."
                )
            }
        }
    }
}

@Composable
private fun ProgressMetricRow(
    label: String,
    fraction: Float,
    color: androidx.compose.ui.graphics.Color
) {
    val active = fraction.isFinite() && fraction in 0f..1f
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = if (active) "${(fraction * 100f).toInt()}%" else "Inactive",
                style = MaterialTheme.typography.labelSmall,
                color = if (active) color else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(5.dp))
        LinearProgressIndicator(
            progress = { if (active) fraction else 0f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}.${(ms % 1000) / 100}s"
}
