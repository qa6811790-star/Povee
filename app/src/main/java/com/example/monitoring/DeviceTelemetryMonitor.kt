package com.example.monitoring

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class ApiCapabilityStatus(
    val apiName: String,
    val available: Boolean,
    val detail: String
)

data class GpuStaticInfo(
    val vendor: String,
    val renderer: String,
    val glVersion: String,
    val probeSucceeded: Boolean,
    val probeNote: String
)

data class DeviceTelemetrySnapshot(
    val timestampMs: Long = 0L,
    // CPU
    val cpuCores: Int = Runtime.getRuntime().availableProcessors(),
    val socInfo: String = Build.HARDWARE,
    val abis: String = Build.SUPPORTED_ABIS.joinToString(", "),
    val appCpuPercent: Float? = null,
    val systemCpuPercent: Float? = null,
    val systemCpuStatus: String = "Probing...",
    val currentCpuFreqMhz: List<Int> = emptyList(),
    val cpuFreqStatus: String = "Probing...",
    // GPU
    val gpuVendor: String = "Probing...",
    val gpuRenderer: String = "Probing...",
    val glVersion: String = "Probing...",
    val gpuUsageStatus: String = "Not exposed by Android public APIs",
    // Memory
    val totalRamBytes: Long = 0L,
    val availableRamBytes: Long = 0L,
    val ramThresholdBytes: Long = 0L,
    val isLowMemory: Boolean = false,
    val trimMemoryLevel: Int = 0,
    val memoryPressureLabel: String = "NORMAL",
    val appHeapUsedBytes: Long = 0L,
    val appHeapMaxBytes: Long = 0L,
    val appPssKb: Int = 0,
    // Battery
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val batteryStatusLabel: String = "Unknown",
    val batteryPluggedLabel: String = "Unknown",
    val batteryTempC: Float = Float.NaN,
    val batteryVoltageMv: Int = -1,
    val batteryHealthLabel: String = "Unknown",
    // Thermal
    val thermalStatusCode: Int? = null,
    val thermalStatusLabel: String = "Unavailable",
    val thermalHeadroom: Float? = null,
    val thermalApiNote: String = "",
    // Capabilities
    val performanceHintAvailable: Boolean = false,
    val capabilities: List<ApiCapabilityStatus> = emptyList()
)

/**
 * Collects ONLY real, accessible Android hardware/OS metrics.
 * Never fabricates unavailable GPU%, system CPU%, or restricted sysfs values.
 */
class DeviceTelemetryMonitor(private val context: Context) {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private val _snapshot = MutableStateFlow(DeviceTelemetrySnapshot())
    val snapshot: StateFlow<DeviceTelemetrySnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var cachedGpuInfo: GpuStaticInfo? = null

    @Volatile
    private var lastTrimMemoryLevel: Int = 0

    // For real process CPU usage calculation
    private var lastElapsedCpuMs: Long = Process.getElapsedCpuTime()
    private var lastWallClockMs: Long = SystemClock.elapsedRealtime()

    // For /proc/stat delta (only if OS permits reading it)
    private var lastProcStatTotal: Long = 0L
    private var lastProcStatIdle: Long = 0L
    private var procStatBlocked: Boolean = false

    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null

    fun startThermalListener(onStatusChanged: (Int) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener == null) {
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                onStatusChanged(status)
            }
            thermalListener = listener
            try {
                powerManager.addThermalStatusListener(context.mainExecutor, listener)
            } catch (_: Exception) {
                thermalListener = null
            }
        }
    }

    fun stopThermalListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let {
                try {
                    powerManager.removeThermalStatusListener(it)
                } catch (_: Exception) {
                }
            }
            thermalListener = null
        }
    }

    fun updateTrimMemoryLevel(level: Int) {
        lastTrimMemoryLevel = level
    }

    suspend fun sample(forceGpuProbe: Boolean = false): DeviceTelemetrySnapshot = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val gpu = if (forceGpuProbe || cachedGpuInfo == null) {
            probeGpuViaEgl().also { cachedGpuInfo = it }
        } else {
            cachedGpuInfo!!
        }

        // Memory
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val runtime = Runtime.getRuntime()
        val heapUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val heapMax = runtime.maxMemory().coerceAtLeast(1L)
        val debugMem = Debug.MemoryInfo()
        Debug.getMemoryInfo(debugMem)
        val pssKb = debugMem.totalPss

        val ramUsedFraction = if (memInfo.totalMem > 0L) {
            (memInfo.totalMem - memInfo.availMem).toFloat() / memInfo.totalMem.toFloat()
        } else 0f
        val pressureLabel = resolveMemoryPressure(memInfo.lowMemory, ramUsedFraction, lastTrimMemoryLevel)

        // CPU info
        val socLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mfr = Build.SOC_MANUFACTURER.takeIf { it != Build.UNKNOWN }.orEmpty()
            val model = Build.SOC_MODEL.takeIf { it != Build.UNKNOWN }.orEmpty()
            listOf(mfr, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }

        val appCpuPct = sampleAppCpuPercent()
        val (sysCpuPct, sysCpuStatus) = sampleSystemCpuPercent()
        val (freqList, freqStatus) = sampleCpuFrequencies()

        // Battery
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) {
            (level * 100f / scale.toFloat()).toInt().coerceIn(0, 100)
        } else {
            val prop = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (prop in 0..100) prop else -1
        }
        val statusExtra = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = statusExtra == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusExtra == BatteryManager.BATTERY_STATUS_FULL
        val pluggedExtra = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (tempTenths != Int.MIN_VALUE && tempTenths > -500) tempTenths / 10f else Float.NaN
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val healthExtra = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1

        // Thermal
        var thermalCode: Int? = null
        var thermalLabel = "Unavailable (API < 29)"
        var thermalHeadroom: Float? = null
        var thermalNote = "Requires Android 10 (API 29) or newer"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                thermalCode = powerManager.currentThermalStatus
                thermalLabel = formatThermalStatus(thermalCode)
                thermalNote = "Active via PowerManager.getCurrentThermalStatus()"
            } catch (e: Exception) {
                thermalCode = null
                thermalLabel = "Unavailable"
                thermalNote = "Thermal service unavailable (${e.javaClass.simpleName})"
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val hr = try {
                powerManager.getThermalHeadroom(10)
            } catch (_: Exception) {
                Float.NaN
            }
            if (!hr.isNaN() && hr.isFinite() && hr >= 0f) {
                thermalHeadroom = hr
            }
        }

        // PerformanceHintManager
        val perfHintAvailable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                context.getSystemService(PerformanceHintManager::class.java) != null
            } catch (_: Exception) {
                false
            }
        } else false

        val capabilities = listOf(
            ApiCapabilityStatus(
                apiName = "ActivityManager.getMemoryInfo",
                available = true,
                detail = "Live system RAM & low-memory flag"
            ),
            ApiCapabilityStatus(
                apiName = "BatteryManager & Sticky Intent",
                available = batteryPct >= 0,
                detail = if (batteryPct >= 0) "Level, charging, voltage & temp exposed" else "Battery info unavailable on device"
            ),
            ApiCapabilityStatus(
                apiName = "PowerManager Thermal API",
                available = thermalCode != null,
                detail = if (thermalCode != null) thermalNote else "Requires Android 10+ (API 29)"
            ),
            ApiCapabilityStatus(
                apiName = "PowerManager.getThermalHeadroom",
                available = thermalHeadroom != null,
                detail = if (thermalHeadroom != null) "10s headroom forecast active" else "Not reported by device HAL"
            ),
            ApiCapabilityStatus(
                apiName = "System CPU Usage (/proc/stat)",
                available = sysCpuPct != null,
                detail = sysCpuStatus
            ),
            ApiCapabilityStatus(
                apiName = "CPU Core Frequencies (sysfs)",
                available = freqList.isNotEmpty(),
                detail = freqStatus
            ),
            ApiCapabilityStatus(
                apiName = "EGL14 OpenGL ES GPU Probe",
                available = gpu.probeSucceeded,
                detail = gpu.probeNote
            ),
            ApiCapabilityStatus(
                apiName = "Live GPU Utilization %",
                available = false,
                detail = "Not exposed by standard public Android APIs"
            ),
            ApiCapabilityStatus(
                apiName = "PerformanceHintManager",
                available = perfHintAvailable,
                detail = if (perfHintAvailable) "Supported (Android 12+ ADPF hints)" else "Requires Android 12+ (API 31) with HAL support"
            )
        )

        val result = DeviceTelemetrySnapshot(
            timestampMs = now,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            socInfo = socLabel,
            abis = Build.SUPPORTED_ABIS.joinToString(", "),
            appCpuPercent = appCpuPct,
            systemCpuPercent = sysCpuPct,
            systemCpuStatus = sysCpuStatus,
            currentCpuFreqMhz = freqList,
            cpuFreqStatus = freqStatus,
            gpuVendor = gpu.vendor,
            gpuRenderer = gpu.renderer,
            glVersion = gpu.glVersion,
            gpuUsageStatus = "Not exposed by public Android APIs",
            totalRamBytes = memInfo.totalMem,
            availableRamBytes = memInfo.availMem,
            ramThresholdBytes = memInfo.threshold,
            isLowMemory = memInfo.lowMemory,
            trimMemoryLevel = lastTrimMemoryLevel,
            memoryPressureLabel = pressureLabel,
            appHeapUsedBytes = heapUsed,
            appHeapMaxBytes = heapMax,
            appPssKb = pssKb,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryStatusLabel = formatBatteryStatus(statusExtra),
            batteryPluggedLabel = formatPlugged(pluggedExtra),
            batteryTempC = tempC,
            batteryVoltageMv = voltageMv,
            batteryHealthLabel = formatBatteryHealth(healthExtra),
            thermalStatusCode = thermalCode,
            thermalStatusLabel = thermalLabel,
            thermalHeadroom = thermalHeadroom,
            thermalApiNote = thermalNote,
            performanceHintAvailable = perfHintAvailable,
            capabilities = capabilities
        )
        _snapshot.value = result
        result
    }

    private fun sampleAppCpuPercent(): Float? {
        val nowWall = SystemClock.elapsedRealtime()
        val nowCpu = Process.getElapsedCpuTime()
        val dWall = nowWall - lastWallClockMs
        val dCpu = nowCpu - lastElapsedCpuMs
        lastWallClockMs = nowWall
        lastElapsedCpuMs = nowCpu
        if (dWall <= 100L || dCpu < 0L) return null
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return ((dCpu.toFloat() / (dWall.toFloat() * cores)) * 100f).coerceIn(0f, 100f)
    }

    private fun sampleSystemCpuPercent(): Pair<Float?, String> {
        if (procStatBlocked) {
            return null to "Restricted by Android SELinux"
        }
        return try {
            val file = File("/proc/stat")
            if (!file.exists() || !file.canRead()) {
                procStatBlocked = true
                return null to "Restricted by Android SELinux"
            }
            val firstLine = file.bufferedReader().use { it.readLine() } ?: run {
                procStatBlocked = true
                return null to "Unreadable on this OS build"
            }
            val parts = firstLine.trim().split(Regex("\\s+"))
            if (parts.size < 5 || parts[0] != "cpu") {
                return null to "Unexpected format"
            }
            val nums = parts.drop(1).mapNotNull { it.toLongOrNull() }
            if (nums.size < 4) return null to "Insufficient fields"
            val total = nums.sum()
            val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
            val prevTotal = lastProcStatTotal
            val prevIdle = lastProcStatIdle
            lastProcStatTotal = total
            lastProcStatIdle = idle
            if (prevTotal == 0L || total <= prevTotal) {
                null to "Warming up delta sample"
            } else {
                val pct = ((total - prevTotal - (idle - prevIdle)).toFloat() / (total - prevTotal).toFloat() * 100f)
                    .coerceIn(0f, 100f)
                pct to "Exposed via /proc/stat"
            }
        } catch (_: Exception) {
            procStatBlocked = true
            null to "Restricted by Android SELinux"
        }
    }

    private fun sampleCpuFrequencies(): Pair<List<Int>, String> {
        val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val freqs = mutableListOf<Int>()
        for (i in 0 until coreCount) {
            val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            try {
                if (f.exists() && f.canRead()) {
                    val khz = f.readText().trim().toLongOrNull()
                    if (khz != null && khz > 0L) {
                        freqs.add((khz / 1000L).toInt())
                    }
                }
            } catch (_: Exception) {
                // Expected on restricted devices
            }
        }
        return if (freqs.isNotEmpty()) {
            freqs to "Reading ${freqs.size}/$coreCount cores via sysfs"
        } else {
            emptyList<Int>() to "Restricted by OS policy"
        }
    }

    private fun probeGpuViaEgl(): GpuStaticInfo {
        var display: EGLDisplay? = null
        var contextEgl: EGLContext? = null
        var surface: EGLSurface? = null
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL14.EGL_NO_DISPLAY) {
                return GpuStaticInfo("Unavailable", "Unavailable", "Unavailable", false, "EGL display unavailable")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return GpuStaticInfo("Unavailable", "Unavailable", "Unavailable", false, "EGL init failed")
            }
            val attribList = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attribList, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                return GpuStaticInfo("Unavailable", "Unavailable", "Unavailable", false, "No EGL ES2 config")
            }
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            contextEgl = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfAttribs, 0)
            if (contextEgl == null || contextEgl == EGL14.EGL_NO_CONTEXT || surface == null || surface == EGL14.EGL_NO_SURFACE) {
                return GpuStaticInfo("Unavailable", "Unavailable", "Unavailable", false, "EGL pbuffer unavailable")
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, contextEgl)) {
                return GpuStaticInfo("Unavailable", "Unavailable", "Unavailable", false, "EGL makeCurrent failed")
            }
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty().ifBlank { "Unknown" }
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty().ifBlank { "Unknown" }
            val glVer = GLES20.glGetString(GLES20.GL_VERSION).orEmpty().ifBlank { "Unknown" }
            GpuStaticInfo(vendor, renderer, glVer, true, "Hardware info queried via EGL14")
        } catch (t: Throwable) {
            GpuStaticInfo(
                vendor = "Unavailable",
                renderer = "Unavailable",
                glVersion = "Unavailable",
                probeSucceeded = false,
                probeNote = "EGL probe unavailable in this runtime (${t.javaClass.simpleName})"
            )
        } finally {
            try {
                if (display != null && display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                    if (contextEgl != null && contextEgl != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, contextEgl)
                    EGL14.eglTerminate(display)
                }
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        fun formatThermalStatus(status: Int): String = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE (Nominal)"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
            PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
            else -> "UNKNOWN ($status)"
        }

        fun resolveMemoryPressure(isLowMemory: Boolean, usedFraction: Float, trimLevel: Int): String = when {
            isLowMemory || trimLevel >= 80 || usedFraction >= 0.90f -> "CRITICAL"
            trimLevel >= 60 || usedFraction >= 0.80f -> "HIGH"
            trimLevel >= 15 || usedFraction >= 0.68f -> "MODERATE"
            else -> "NORMAL"
        }

        private fun formatBatteryStatus(code: Int): String = when (code) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }

        private fun formatPlugged(code: Int): String = when (code) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            0 -> "Battery"
            else -> "Unknown"
        }

        private fun formatBatteryHealth(code: Int): String = when (code) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
    }
}
