package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DiagnosticEventEntity
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.BluePurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NeonMint
import com.example.ui.theme.ThermalAmber
import com.example.viewmodel.DiagnosticFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DIAGNOSTIC_CATEGORIES = listOf("OOM", "MESH", "IMPORT", "RENDERER", "TEXTURE", "IPC", "SERVICE", "THERMAL")

@Composable
fun DiagnosticsScreen(
    events: List<DiagnosticEventEntity>,
    selectedFilter: DiagnosticFilter,
    onSelectFilter: (DiagnosticFilter) -> Unit,
    onClearLogs: () -> Unit,
    buildReportText: () -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("MMM dd HH:mm:ss", Locale.US) }

    val filtered = remember(events, selectedFilter) {
        when (selectedFilter) {
            DiagnosticFilter.All -> events
            is DiagnosticFilter.Category -> events.filter { it.category.equals(selectedFilter.code, ignoreCase = true) }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("diagnostics_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(title = stringResource(R.string.section_diagnostic_events))
            Spacer(Modifier.height(6.dp))
            TelemetryCard(borderColor = ThermalAmber.copy(alpha = 0.4f), contentPadding = 12.dp) {
                Text(
                    text = stringResource(R.string.msg_crash_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Export & Clear Action Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val report = buildReportText()
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "PolyForge Power Engine Diagnostic Report")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Export Diagnostic Report"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_report_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.action_export_report), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onClearLogs,
                    enabled = events.isNotEmpty(),
                    modifier = Modifier.testTag("clear_logs_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Clear")
                }
            }
        }

        // Category Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFilter is DiagnosticFilter.All,
                    onClick = { onSelectFilter(DiagnosticFilter.All) },
                    label = { Text("ALL (${events.size})") },
                    modifier = Modifier.testTag("filter_all"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                        selectedLabelColor = ElectricCyan
                    )
                )
                DIAGNOSTIC_CATEGORIES.forEach { cat ->
                    val count = events.count { it.category.equals(cat, ignoreCase = true) }
                    val isSel = selectedFilter is DiagnosticFilter.Category && selectedFilter.code == cat
                    FilterChip(
                        selected = isSel,
                        onClick = { onSelectFilter(DiagnosticFilter.Category(cat)) },
                        label = { Text(if (count > 0) "$cat ($count)" else cat) },
                        modifier = Modifier.testTag("filter_${cat.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BluePurple.copy(alpha = 0.25f),
                            selectedLabelColor = ElectricCyan
                        )
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                TelemetryCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.BugReport,
                            contentDescription = "No diagnostic events",
                            tint = ElectricCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (events.isEmpty()) "No Events Recorded" else "No Matching Events",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.msg_no_diagnostics),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { ev ->
                val sevColor = severityColor(ev.severity)
                TelemetryCard(borderColor = sevColor.copy(alpha = 0.45f), contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = sevColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = ev.severity,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = sevColor,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BluePurple.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "${ev.source}/${ev.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = timeFmt.format(Date(ev.timestampMs)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ev.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (ev.details.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = ev.details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (ev.stackSummary.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Text(
                                text = ev.stackSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = AlertCoral,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun severityColor(severity: String): Color = when (severity.uppercase()) {
    "CRITICAL", "ERROR" -> AlertCoral
    "WARN" -> ThermalAmber
    else -> NeonMint
}
