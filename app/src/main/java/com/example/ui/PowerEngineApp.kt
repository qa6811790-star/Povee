package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.LinkSecurityScreen
import com.example.ui.screens.ModesScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.WorkloadScreen
import com.example.ui.theme.BluePurple
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NavyVoid
import com.example.viewmodel.EngineTab
import com.example.viewmodel.PowerEngineViewModel
import kotlinx.coroutines.launch

private data class NavTabSpec(
    val tab: EngineTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_TABS = listOf(
    NavTabSpec(EngineTab.OVERVIEW, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    NavTabSpec(EngineTab.WORKLOAD, Icons.Rounded.ViewInAr, Icons.Outlined.ViewInAr),
    NavTabSpec(EngineTab.MODES, Icons.Rounded.Tune, Icons.Outlined.Tune),
    NavTabSpec(EngineTab.DIAGNOSTICS, Icons.Rounded.BugReport, Icons.Outlined.BugReport),
    NavTabSpec(EngineTab.LINK, Icons.Rounded.Link, Icons.Outlined.Link)
)

@Composable
fun PowerEngineApp(viewModel: PowerEngineViewModel) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val linkStatus by viewModel.linkStatus.collectAsStateWithLifecycle()
    val workload by viewModel.workload.collectAsStateWithLifecycle()
    val optimizerState by viewModel.optimizerState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val samples by viewModel.recentSamples.collectAsStateWithLifecycle()
    val diagnosticEvents by viewModel.diagnosticEvents.collectAsStateWithLifecycle()
    val optimizationLogs by viewModel.optimizationLogs.collectAsStateWithLifecycle()
    val diagnosticFilter by viewModel.selectedDiagnosticFilter.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Lifecycle-aware battery-efficient sampling
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setMonitoringActive(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setMonitoringActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (selectedTab != EngineTab.OVERVIEW) {
        BackHandler { viewModel.selectTab(EngineTab.OVERVIEW) }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NavyVoid, NavySurface.copy(alpha = 0.72f), NavyVoid)
                )
            )
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = NavySurface.copy(alpha = 0.96f),
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NAV_TABS.forEach { spec ->
                            val selected = selectedTab == spec.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(spec.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) spec.selectedIcon else spec.unselectedIcon,
                                        contentDescription = spec.tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = spec.tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("nav_${spec.tab.name.lowercase()}"),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = BluePurple.copy(alpha = 0.28f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = NavySurface.copy(alpha = 0.96f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NAV_TABS.forEach { spec ->
                            val selected = selectedTab == spec.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(spec.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) spec.selectedIcon else spec.unselectedIcon,
                                        contentDescription = spec.tab.label
                                    )
                                },
                                label = { Text(spec.tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${spec.tab.name.lowercase()}"),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = BluePurple.copy(alpha = 0.28f)
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentMod = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 840.dp)
                    when (selectedTab) {
                        EngineTab.OVERVIEW -> OverviewScreen(
                            telemetry = telemetry,
                            linkStatus = linkStatus,
                            activeMode = optimizerState.activeMode,
                            samples = samples,
                            onSelectMode = { viewModel.applyPerformanceMode(it) },
                            onRefreshProbe = { viewModel.refreshHardwareProbe() },
                            onOpenLinkTab = { viewModel.selectTab(EngineTab.LINK) },
                            modifier = contentMod
                        )

                        EngineTab.WORKLOAD -> WorkloadScreen(
                            linkStatus = linkStatus,
                            workload = workload,
                            samples = samples,
                            onGoToLink = { viewModel.selectTab(EngineTab.LINK) },
                            modifier = contentMod
                        )

                        EngineTab.MODES -> ModesScreen(
                            optimizerState = optimizerState,
                            autoThermalProtection = settings.autoThermalProtection,
                            optimizationLogs = optimizationLogs,
                            onApplyMode = { viewModel.applyPerformanceMode(it) },
                            onToggleAutoThermal = { viewModel.setAutoThermalProtection(it) },
                            onTrimCache = { viewModel.trimAppCacheNow() },
                            onRefreshProbe = { viewModel.refreshHardwareProbe() },
                            modifier = contentMod
                        )

                        EngineTab.DIAGNOSTICS -> DiagnosticsScreen(
                            events = diagnosticEvents,
                            selectedFilter = diagnosticFilter,
                            onSelectFilter = { viewModel.selectDiagnosticFilter(it) },
                            onClearLogs = { viewModel.clearDiagnostics() },
                            buildReportText = { viewModel.buildDiagnosticReportText() },
                            modifier = contentMod
                        )

                        EngineTab.LINK -> LinkSecurityScreen(
                            linkStatus = linkStatus,
                            settings = settings,
                            capabilities = telemetry.capabilities,
                            localPackageName = viewModel.localPackageName,
                            localSha256 = viewModel.localSha256,
                            onDiscover = { viewModel.discoverPeer() },
                            onConnect = { viewModel.connectPeer() },
                            onDisconnect = { viewModel.disconnectPeer() },
                            onReconnect = { viewModel.reconnectPeer() },
                            onSaveTrustPolicy = { pkg, sha -> viewModel.saveTrustPolicy(pkg, sha) },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            modifier = contentMod
                        )
                    }
                }
            }
        }
    }
}
