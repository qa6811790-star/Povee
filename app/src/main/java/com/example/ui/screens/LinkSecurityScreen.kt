package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ConnectionState
import com.example.data.EngineSettings
import com.example.ipc.PeerLinkStatus
import com.example.monitoring.ApiCapabilityStatus
import com.example.ui.components.ConnectionStateBadge
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.BluePurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonMint
import com.example.ui.theme.ThermalAmber

@Composable
fun LinkSecurityScreen(
    linkStatus: PeerLinkStatus,
    settings: EngineSettings,
    capabilities: List<ApiCapabilityStatus>,
    localPackageName: String,
    localSha256: String,
    onDiscover: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onSaveTrustPolicy: (String, String) -> String?,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var peerPkgInput by rememberSaveable { mutableStateOf(settings.trustedPeerPackage) }
    var peerShaInput by rememberSaveable { mutableStateOf(settings.pinnedPeerSha256) }
    var policyError by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(settings.trustedPeerPackage, settings.pinnedPeerSha256) {
        if (peerPkgInput.isBlank()) peerPkgInput = settings.trustedPeerPackage
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("link_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Two-way Link Status Card
        item {
            SectionHeader(
                title = stringResource(R.string.section_peer_identity),
                trailing = { ConnectionStateBadge(state = linkStatus.state) }
            )
            Spacer(Modifier.height(8.dp))
            TelemetryCard(
                borderColor = when (linkStatus.state) {
                    ConnectionState.CONNECTED -> NeonMint.copy(alpha = 0.6f)
                    ConnectionState.CONNECTION_ERROR -> AlertCoral.copy(alpha = 0.6f)
                    else -> ElectricCyan.copy(alpha = 0.4f)
                }
            ) {
                Text(
                    text = linkStatus.statusDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Peer Installed", if (linkStatus.peerInstalled) "Yes" else "No", if (linkStatus.peerInstalled) NeonMint else ThermalAmber)
                KeyValueRow(
                    "Signature Verified",
                    if (linkStatus.verifiedSignature) "VERIFIED" else "UNVERIFIED",
                    if (linkStatus.verifiedSignature) NeonMint else AlertCoral
                )
                KeyValueRow("Verification Detail", linkStatus.verificationMessage)
                linkStatus.peerIdentity?.let { id ->
                    KeyValueRow("Connected App", id.appName, ElectricCyan)
                    KeyValueRow("Package", id.packageName)
                    KeyValueRow("Version", "${id.versionName} (${id.versionCode})")
                    KeyValueRow("Protocol Version", "v${id.protocolVersion}")
                }
                if (linkStatus.reconnectAttempts > 0) {
                    KeyValueRow("Reconnect Attempts", linkStatus.reconnectAttempts.toString(), ThermalAmber)
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onConnect,
                        enabled = linkStatus.state != ConnectionState.CONNECTED,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("connect_peer_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_connect), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onDisconnect,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("disconnect_peer_button"),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_disconnect), maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDiscover,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("discover_peer_button"),
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Discover", color = ElectricCyan, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onReconnect,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reconnect_peer_button"),
                        border = BorderStroke(1.dp, BluePurple.copy(alpha = 0.7f))
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, tint = BluePurple, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Reconnect", color = BluePurple, maxLines = 1)
                    }
                }
            }
        }

        // Local Signing Identity Card
        item {
            SectionHeader(title = stringResource(R.string.section_local_fingerprint))
            Spacer(Modifier.height(8.dp))
            TelemetryCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = BluePurple, modifier = Modifier.size(20.dp))
                        Text(
                            text = localPackageName,
                            style = MaterialTheme.typography.labelLarge.copy(color = ElectricCyan)
                        )
                    }
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Power Engine SHA-256", localSha256))
                            onShowMessage(context.getString(R.string.msg_fingerprint_copied))
                        },
                        modifier = Modifier.testTag("copy_sha256_button")
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_sha256),
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "SHA-256: $localSha256",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Trust Policy Pinning Form
        item {
            SectionHeader(title = stringResource(R.string.section_trust_policy))
            Spacer(Modifier.height(8.dp))
            TelemetryCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = stringResource(R.string.cd_security_icon), tint = ElectricCyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Fail-Closed AIDL Peer Allowlist",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Leave SHA-256 blank to enforce same-signing-key trust, or pin POLYFORGE 3D's exact 64-hex signing certificate digest.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = peerPkgInput,
                    onValueChange = {
                        peerPkgInput = it
                        policyError = null
                    },
                    label = { Text("Trusted Peer Package Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("peer_package_input")
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = peerShaInput,
                    onValueChange = {
                        peerShaInput = it
                        policyError = null
                    },
                    label = { Text("Pinned SHA-256 Digest (optional)") },
                    supportingText = { Text("64 hex chars (colons allowed)") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("peer_sha_input")
                )
                policyError?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCoral
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        policyError = onSaveTrustPolicy(peerPkgInput, peerShaInput)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_trust_policy_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = BluePurple)
                ) {
                    Text(stringResource(R.string.action_save_trust_policy), color = MaterialTheme.colorScheme.onSecondary)
                }
            }
        }

        // Device API Availability Matrix
        item {
            SectionHeader(title = stringResource(R.string.section_api_capabilities))
        }

        items(capabilities, key = { it.apiName }) { cap ->
            TelemetryCard(contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (cap.available) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = if (cap.available) "Available" else "Unavailable",
                        tint = if (cap.available) NeonMint else ThermalAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cap.apiName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = cap.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = if (cap.available) "OK" else "LIMITED",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (cap.available) NeonMint else ThermalAmber,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }

        // Separate APK Integration Reference Summary
        item {
            SectionHeader(title = stringResource(R.string.section_integration_guide))
            Spacer(Modifier.height(8.dp))
            TelemetryCard {
                KeyValueRow("Service Action", "com.polyforge.action.POWER_ENGINE_SERVICE")
                KeyValueRow("Permission", "com.polyforge.permission.BIND_POWER_ENGINE")
                KeyValueRow("AIDL Package", "com.polyforge.ipc")
                KeyValueRow("Companion Kit", "polyforge_client_kit/ (drop-in files)")
                KeyValueRow("Full Guide", "docs/POLYFORGE_INTEGRATION.md")
            }
        }
    }
}
