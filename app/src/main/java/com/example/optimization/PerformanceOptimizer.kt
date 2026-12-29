package com.example.optimization

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import com.example.core.PerformanceMode
import com.polyforge.ipc.OptimizationDirective
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OptimizationRuntimeState(
    val activeMode: PerformanceMode = PerformanceMode.BALANCED,
    val lastDirective: OptimizationDirective? = null,
    val hintSessionActive: Boolean = false,
    val hintSessionNote: String = "Checking ADPF support...",
    val lastCacheTrimMs: Long? = null
)

/**
 * Applies safe, public, app-level optimizations inside Power Engine and produces
 * OptimizationDirective payloads to send to POLYFORGE 3D over authenticated AIDL.
 * Never attempts root operations, hidden APIs, or forced CPU/GPU overclocking.
 */
class PerformanceOptimizer(private val context: Context) {

    private var hintSession: PerformanceHintManager.Session? = null

    private val _state = MutableStateFlow(OptimizationRuntimeState())
    val state: StateFlow<OptimizationRuntimeState> = _state.asStateFlow()

    fun applyMode(mode: PerformanceMode, reason: String): OptimizationDirective {
        val directive = buildDirective(mode, reason)
        val (sessionActive, note) = updatePerformanceHintSession(mode.targetFrameTimeMs)
        if (mode.trimCacheOnApply) {
            trimAppMemory()
        }
        _state.value = _state.value.copy(
            activeMode = mode,
            lastDirective = directive,
            hintSessionActive = sessionActive,
            hintSessionNote = note
        )
        return directive
    }

    fun buildDirective(mode: PerformanceMode, reason: String): OptimizationDirective {
        return OptimizationDirective(
            profileId = mode.id,
            displayName = mode.title,
            targetFrameTimeMs = mode.targetFrameTimeMs,
            lodBiasLevel = mode.lodBiasLevel,
            maxTextureDimension = mode.maxTextureDimension,
            maxConcurrentMeshWorkers = mode.maxConcurrentMeshWorkers,
            trimAssetCacheRequested = mode.trimCacheOnApply,
            throttleBackgroundTasks = mode.throttleBackgroundTasks,
            thermalReductionActive = mode.thermalReductionActive,
            telemetryIntervalMs = mode.pollingIntervalMs,
            issuedAtMs = System.currentTimeMillis(),
            reason = reason.take(180)
        )
    }

    fun trimAppMemory(): Long {
        val now = System.currentTimeMillis()
        Runtime.getRuntime().gc()
        _state.value = _state.value.copy(lastCacheTrimMs = now)
        return now
    }

    private fun updatePerformanceHintSession(targetFrameTimeMs: Float): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false to "ADPF PerformanceHintManager requires Android 12+ (API 31)"
        }
        val manager = try {
            context.getSystemService(PerformanceHintManager::class.java)
        } catch (_: Exception) {
            null
        } ?: return false to "PerformanceHintManager service unavailable on this device"

        val targetNs = (targetFrameTimeMs * 1_000_000L).toLong().coerceAtLeast(1_000_000L)
        return try {
            val existing = hintSession
            if (existing != null) {
                existing.updateTargetWorkDuration(targetNs)
                true to "Active ADPF session target: ${"%.1f".format(targetFrameTimeMs)} ms"
            } else {
                val created = manager.createHintSession(intArrayOf(Process.myTid()), targetNs)
                if (created != null) {
                    hintSession = created
                    true to "Created ADPF session target: ${"%.1f".format(targetFrameTimeMs)} ms"
                } else {
                    false to "Device HAL declined PerformanceHintSession creation"
                }
            }
        } catch (e: Exception) {
            false to "ADPF hint unavailable (${e.javaClass.simpleName})"
        }
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                hintSession?.close()
            } catch (_: Exception) {
            }
            hintSession = null
        }
    }
}
