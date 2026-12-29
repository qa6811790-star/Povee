package com.example.viewmodel

import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.PerformanceMode
import com.example.data.DiagnosticEventEntity
import com.example.data.EngineSettings
import com.example.data.OptimizationLogEntity
import com.example.data.TelemetrySampleEntity
import com.example.ipc.IpcSecurityManager
import com.example.ipc.PeerLinkStatus
import com.example.monitoring.DeviceTelemetryMonitor
import com.example.monitoring.DeviceTelemetrySnapshot
import com.example.optimization.OptimizationRuntimeState
import com.polyforge.ipc.PolyforgeTelemetry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class EngineTab(val label: String) {
    OVERVIEW("Overview"),
    WORKLOAD("Workload"),
    MODES("Modes"),
    DIAGNOSTICS("Diagnostics"),
    LINK("Link")
}

sealed interface DiagnosticFilter {
    data object All : DiagnosticFilter
    data class Category(val code: String) : DiagnosticFilter
}

class PowerEngineViewModel(
    private val container: AppContainer
) : ViewModel() {

    val telemetry: StateFlow<DeviceTelemetrySnapshot> = container.deviceMonitor.snapshot
    val linkStatus: StateFlow<PeerLinkStatus> = container.connectionManager.linkStatus
    val workload: StateFlow<PolyforgeTelemetry?> = container.connectionManager.latestWorkload
    val optimizerState: StateFlow<OptimizationRuntimeState> = container.optimizer.state

    val settings: StateFlow<EngineSettings> = container.preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EngineSettings())

    val recentSamples: StateFlow<List<TelemetrySampleEntity>> = container.telemetryRepository.recentSamples
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val diagnosticEvents: StateFlow<List<DiagnosticEventEntity>> = container.telemetryRepository.diagnosticEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val optimizationLogs: StateFlow<List<OptimizationLogEntity>> = container.telemetryRepository.optimizationLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedTab = MutableStateFlow(EngineTab.OVERVIEW)
    val selectedTab: StateFlow<EngineTab> = _selectedTab.asStateFlow()

    private val _selectedDiagnosticFilter = MutableStateFlow<DiagnosticFilter>(DiagnosticFilter.All)
    val selectedDiagnosticFilter: StateFlow<DiagnosticFilter> = _selectedDiagnosticFilter.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val localSha256: String by lazy { container.securityManager.getLocalSha256Formatted() }
    val localPackageName: String by lazy { container.securityManager.getLocalIdentity().packageName }

    private var samplingJob: Job? = null
    private var monitoringActive = true
    private var lastAppliedThermalStatus = PowerManager.THERMAL_STATUS_NONE

    init {
        viewModelScope.launch {
            settings.collect { current ->
                container.connectionManager.updateTrustPolicy(
                    peerPackage = current.trustedPeerPackage,
                    pinnedSha256 = current.pinnedPeerSha256
                )
                if (optimizerState.value.lastDirective == null) {
                    container.optimizer.applyMode(current.activeMode, "Restored saved mode")
                }
            }
        }

        container.deviceMonitor.startThermalListener { status ->
            onThermalStatusChanged(status)
        }

        container.connectionManager.discoverPeer()
        startSamplingLoop()
    }

    fun selectTab(tab: EngineTab) {
        _selectedTab.value = tab
    }

    fun selectDiagnosticFilter(filter: DiagnosticFilter) {
        _selectedDiagnosticFilter.value = filter
    }

    fun setMonitoringActive(active: Boolean) {
        monitoringActive = active
        if (active) {
            startSamplingLoop()
        } else {
            samplingJob?.cancel()
            samplingJob = null
        }
    }

    private fun startSamplingLoop() {
        if (samplingJob?.isActive == true) return
        samplingJob = viewModelScope.launch {
            while (isActive && monitoringActive) {
                val snap = container.deviceMonitor.sample(forceGpuProbe = false)
                val wl = workload.value
                container.telemetryRepository.recordSample(
                    TelemetrySampleEntity(
                        timestampMs = snap.timestampMs,
                        availableRamBytes = snap.availableRamBytes,
                        totalRamBytes = snap.totalRamBytes,
                        appHeapUsedBytes = snap.appHeapUsedBytes,
                        batteryPercent = snap.batteryPercent,
                        batteryTempC = if (snap.batteryTempC.isFinite()) snap.batteryTempC else -1f,
                        isCharging = snap.isCharging,
                        thermalStatus = snap.thermalStatusCode ?: -1,
                        appCpuPercent = snap.appCpuPercent,
                        systemCpuPercent = snap.systemCpuPercent,
                        polyforgeConnected = wl != null,
                        polyforgeFps = wl?.fps?.takeIf { it >= 0f },
                        polyforgeMemMb = wl?.appMemoryUsedMb?.takeIf { it >= 0f },
                        activeProfile = optimizerState.value.activeMode.id
                    )
                )
                val interval = optimizerState.value.activeMode.pollingIntervalMs.coerceAtLeast(1000L)
                delay(interval)
            }
        }
    }

    private fun onThermalStatusChanged(status: Int) {
        viewModelScope.launch {
            val label = DeviceTelemetryMonitor.formatThermalStatus(status)
            if (status >= PowerManager.THERMAL_STATUS_MODERATE && status != lastAppliedThermalStatus) {
                container.telemetryRepository.recordEvent(
                    DiagnosticEventEntity(
                        timestampMs = System.currentTimeMillis(),
                        severity = if (status >= PowerManager.THERMAL_STATUS_SEVERE) "ERROR" else "WARN",
                        category = "THERMAL",
                        source = "POWER_ENGINE",
                        title = "Thermal Status Changed: $label",
                        details = "Android PowerManager reported thermal status code $status.",
                        stackSummary = ""
                    )
                )
            }
            if (settings.value.autoThermalProtection &&
                status >= PowerManager.THERMAL_STATUS_SEVERE &&
                optimizerState.value.activeMode != PerformanceMode.THERMAL_PROTECTION
            ) {
                applyPerformanceMode(
                    mode = PerformanceMode.THERMAL_PROTECTION,
                    reason = "Auto-engaged due to Android thermal status: $label",
                    appliedBy = "THERMAL_GUARD"
                )
                _snackbarEvents.tryEmit("Thermal Protection engaged ($label)")
            }
            lastAppliedThermalStatus = status
        }
    }

    fun applyPerformanceMode(
        mode: PerformanceMode,
        reason: String = "Selected by user in Power Engine",
        appliedBy: String = "USER"
    ) {
        viewModelScope.launch {
            val directive = container.optimizer.applyMode(mode, reason)
            container.preferencesRepository.setActiveMode(mode)
            val sent = container.connectionManager.dispatchDirective(directive)
            val outcome = if (sent) {
                "Applied locally & dispatched to POLYFORGE 3D"
            } else {
                "Applied locally (queued for POLYFORGE 3D on connect)"
            }
            container.telemetryRepository.recordOptimizationLog(
                OptimizationLogEntity(
                    timestampMs = System.currentTimeMillis(),
                    profileName = mode.title,
                    action = "LOD=${mode.lodLabel}, TexCap=${mode.maxTextureDimension}px, Workers=${mode.maxConcurrentMeshWorkers}, Poll=${mode.pollingIntervalMs}ms",
                    outcome = outcome,
                    appliedBy = appliedBy
                )
            )
            _snackbarEvents.tryEmit("${mode.shortTitle} mode active")
        }
    }

    fun setAutoThermalProtection(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setAutoThermalProtection(enabled)
            _snackbarEvents.tryEmit(
                if (enabled) "Thermal auto-protection enabled" else "Thermal auto-protection paused"
            )
        }
    }

    fun trimAppCacheNow() {
        viewModelScope.launch {
            container.optimizer.trimAppMemory()
            container.telemetryRepository.recordOptimizationLog(
                OptimizationLogEntity(
                    timestampMs = System.currentTimeMillis(),
                    profileName = optimizerState.value.activeMode.title,
                    action = "Trim Power Engine memory & GC hint",
                    outcome = "Completed safely within app sandbox",
                    appliedBy = "USER"
                )
            )
            container.deviceMonitor.sample(forceGpuProbe = false)
            _snackbarEvents.tryEmit("Memory cache trimmed")
        }
    }

    fun refreshHardwareProbe() {
        viewModelScope.launch {
            container.deviceMonitor.sample(forceGpuProbe = true)
            _snackbarEvents.tryEmit("Hardware probe refreshed")
        }
    }

    fun discoverPeer() {
        val found = container.connectionManager.discoverPeer()
        _snackbarEvents.tryEmit(
            if (found) "POLYFORGE 3D service discovered" else "POLYFORGE 3D APK not found on device"
        )
    }

    fun connectPeer() = container.connectionManager.connect()

    fun disconnectPeer() = container.connectionManager.disconnect(userInitiated = true)

    fun reconnectPeer() = container.connectionManager.reconnect()

    fun saveTrustPolicy(peerPackage: String, pinnedSha256: String): String? {
        if (!IpcSecurityManager.isValidPackageName(peerPackage)) {
            return "Enter a valid Android package name (e.g. com.polyforge.studio3d)."
        }
        if (!IpcSecurityManager.isValidFingerprintOrEmpty(pinnedSha256)) {
            return "Enter a valid 64-character hex SHA-256 fingerprint or leave blank for same-key trust."
        }
        viewModelScope.launch {
            val cleanPkg = peerPackage.trim()
            val cleanSha = IpcSecurityManager.normalizeFingerprint(pinnedSha256)
            container.preferencesRepository.saveTrustPolicy(cleanPkg, cleanSha)
            container.connectionManager.updateTrustPolicy(cleanPkg, cleanSha)
            container.telemetryRepository.recordOptimizationLog(
                OptimizationLogEntity(
                    timestampMs = System.currentTimeMillis(),
                    profileName = "SECURITY",
                    action = "Updated peer trust policy for $cleanPkg",
                    outcome = if (cleanSha.isEmpty()) "Same-key signature enforcement" else "SHA-256 certificate pinned",
                    appliedBy = "USER"
                )
            )
            _snackbarEvents.tryEmit("Trust policy saved")
        }
        return null
    }

    fun clearDiagnostics() {
        viewModelScope.launch {
            container.telemetryRepository.clearDiagnostics()
            _snackbarEvents.tryEmit("Diagnostic events cleared")
        }
    }

    fun buildDiagnosticReportText(): String {
        val snap = telemetry.value
        val link = linkStatus.value
        val wl = workload.value
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("=== POLYFORGE POWER ENGINE DIAGNOSTIC REPORT ===")
        sb.appendLine("Generated: ${df.format(Date())}")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
        sb.appendLine("Power Engine Package: $localPackageName")
        sb.appendLine("Local SHA-256: $localSha256")
        sb.appendLine()
        sb.appendLine("[CONNECTION STATUS]")
        sb.appendLine("State: ${link.state.label}")
        sb.appendLine("Detail: ${link.statusDetail}")
        sb.appendLine("Trusted Peer: ${container.connectionManager.getTrustedPeerPackage()}")
        sb.appendLine("Verified Signature: ${link.verifiedSignature} (${link.verificationMessage})")
        link.peerIdentity?.let {
            sb.appendLine("Peer Identity: ${it.appName} (${it.packageName}) v${it.versionName}")
        }
        sb.appendLine()
        sb.appendLine("[DEVICE TELEMETRY]")
        sb.appendLine("Active Profile: ${optimizerState.value.activeMode.title}")
        sb.appendLine("CPU Cores / SoC: ${snap.cpuCores} cores | ${snap.socInfo}")
        sb.appendLine("Process CPU: ${snap.appCpuPercent?.let { "%.1f%%".format(it) } ?: "N/A"}")
        sb.appendLine("System CPU: ${snap.systemCpuPercent?.let { "%.1f%%".format(it) } ?: snap.systemCpuStatus}")
        sb.appendLine("GPU: ${snap.gpuRenderer} (${snap.gpuVendor}) | ${snap.glVersion}")
        sb.appendLine("GPU Utilization: ${snap.gpuUsageStatus}")
        val totalMb = snap.totalRamBytes / (1024 * 1024)
        val availMb = snap.availableRamBytes / (1024 * 1024)
        sb.appendLine("System RAM Available: $availMb MB / $totalMb MB (${snap.memoryPressureLabel})")
        sb.appendLine("Battery: ${if (snap.batteryPercent >= 0) "${snap.batteryPercent}%" else "Unavailable"} (${snap.batteryStatusLabel}, ${if (snap.batteryTempC.isFinite()) "%.1f°C".format(snap.batteryTempC) else "N/A"})")
        sb.appendLine("Thermal Status: ${snap.thermalStatusLabel}")
        sb.appendLine("ADPF PerformanceHint: ${optimizerState.value.hintSessionNote}")
        sb.appendLine()
        sb.appendLine("[POLYFORGE 3D WORKLOAD]")
        if (wl == null) {
            sb.appendLine("Disconnected — no live workload reported.")
        } else {
            sb.appendLine("Active Operation: ${wl.activeOperation}")
            sb.appendLine("Model: ${wl.modelName.ifBlank { "None" }}")
            sb.appendLine("Vertices / Triangles: ${wl.vertexCount} / ${wl.triangleCount}")
            sb.appendLine("FPS / Frame Time: ${wl.fps} FPS / ${wl.frameTimeMs} ms")
            sb.appendLine("Memory Used: ${wl.appMemoryUsedMb} MB")
            sb.appendLine("Errors Reported: ${wl.errorCount}")
        }
        sb.appendLine()
        sb.appendLine("[RECENT DIAGNOSTIC EVENTS (${diagnosticEvents.value.size})]")
        diagnosticEvents.value.take(25).forEach { ev ->
            sb.appendLine("- [${df.format(Date(ev.timestampMs))}] [${ev.severity}] [${ev.source}/${ev.category}] ${ev.title}: ${ev.details}")
        }
        sb.appendLine()
        sb.appendLine("Note: External companions can only report crashes and errors explicitly delivered via IPC by POLYFORGE 3D.")
        return sb.toString()
    }

    override fun onCleared() {
        samplingJob?.cancel()
        container.deviceMonitor.stopThermalListener()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PowerEngineViewModel(container) as T
        }
    }
}
