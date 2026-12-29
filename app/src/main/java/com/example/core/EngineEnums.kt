package com.example.core

/**
 * Shared IPC connection state machine used independently by both Power Engine and POLYFORGE 3D.
 */
enum class ConnectionState(val label: String) {
    CONNECTED("CONNECTED"),
    CONNECTING("CONNECTING"),
    DISCONNECTED("DISCONNECTED"),
    RECONNECTING("RECONNECTING"),
    CONNECTION_ERROR("CONNECTION ERROR")
}

/**
 * Safe application-level performance profiles supported by POLYFORGE POWER ENGINE.
 */
enum class PerformanceMode(
    val id: String,
    val title: String,
    val shortTitle: String,
    val summary: String,
    val pollingIntervalMs: Long,
    val targetFrameTimeMs: Float,
    val lodBiasLevel: Int,
    val lodLabel: String,
    val maxTextureDimension: Int,
    val maxConcurrentMeshWorkers: Int,
    val throttleBackgroundTasks: Boolean,
    val trimCacheOnApply: Boolean,
    val thermalReductionActive: Boolean
) {
    BALANCED(
        id = "BALANCED",
        title = "BALANCED MODE",
        shortTitle = "Balanced",
        summary = "Balances steady 60 FPS target hints, moderate LOD bias, and battery-aware telemetry sampling.",
        pollingIntervalMs = 2500L,
        targetFrameTimeMs = 16.6f,
        lodBiasLevel = 1,
        lodLabel = "Adaptive (1)",
        maxTextureDimension = 2048,
        maxConcurrentMeshWorkers = 2,
        throttleBackgroundTasks = true,
        trimCacheOnApply = false,
        thermalReductionActive = false
    ),
    PERFORMANCE(
        id = "PERFORMANCE",
        title = "PERFORMANCE MODE",
        shortTitle = "Performance",
        summary = "Prioritizes responsive UI/processing hints, higher worker concurrency, and 1 Hz live monitoring.",
        pollingIntervalMs = 1000L,
        targetFrameTimeMs = 11.1f,
        lodBiasLevel = 0,
        lodLabel = "High Detail (0)",
        maxTextureDimension = 4096,
        maxConcurrentMeshWorkers = 4,
        throttleBackgroundTasks = false,
        trimCacheOnApply = false,
        thermalReductionActive = false
    ),
    RENDERING_3D(
        id = "RENDERING_3D",
        title = "3D RENDERING MODE",
        shortTitle = "3D Render",
        summary = "Allocates headroom for active viewport & export passes with 4K texture cap and controlled background tasks.",
        pollingIntervalMs = 1500L,
        targetFrameTimeMs = 16.6f,
        lodBiasLevel = 0,
        lodLabel = "Full Mesh (0)",
        maxTextureDimension = 4096,
        maxConcurrentMeshWorkers = 3,
        throttleBackgroundTasks = true,
        trimCacheOnApply = false,
        thermalReductionActive = false
    ),
    THERMAL_PROTECTION(
        id = "THERMAL_PROTECTION",
        title = "THERMAL PROTECTION MODE",
        shortTitle = "Thermal Safe",
        summary = "Reduces workload hints, caps texture resolution and workers, trims asset caches, and slows polling.",
        pollingIntervalMs = 4000L,
        targetFrameTimeMs = 33.3f,
        lodBiasLevel = 3,
        lodLabel = "Aggressive LOD (3)",
        maxTextureDimension = 1024,
        maxConcurrentMeshWorkers = 1,
        throttleBackgroundTasks = true,
        trimCacheOnApply = true,
        thermalReductionActive = true
    );

    companion object {
        fun fromId(id: String?): PerformanceMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BALANCED
    }
}

object IpcConstants {
    const val DEFAULT_PEER_PACKAGE = "com.polyforge.studio3d"
    const val ACTION_POWER_ENGINE_SERVICE = "com.polyforge.action.POWER_ENGINE_SERVICE"
    const val ACTION_TELEMETRY_SERVICE = "com.polyforge.action.TELEMETRY_SERVICE"
    const val PERMISSION_BIND_POWER_ENGINE = "com.polyforge.permission.BIND_POWER_ENGINE"
}
