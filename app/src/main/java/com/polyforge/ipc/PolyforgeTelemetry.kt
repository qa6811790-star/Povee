package com.polyforge.ipc

import android.os.Parcel
import android.os.Parcelable

/**
 * Structured live 3D workload telemetry sent by the separate POLYFORGE 3D APK over AIDL.
 * Negative values denote metrics currently unavailable/not reported by POLYFORGE 3D.
 */
data class PolyforgeTelemetry(
    val timestampMs: Long,
    val activeOperation: String,
    val modelName: String,
    val importProgress: Float,          // 0f..1f or -1f if inactive/unavailable
    val vertexCount: Long,              // >=0 or -1 if unavailable
    val triangleCount: Long,            // >=0 or -1 if unavailable
    val meshProcessingState: String,
    val textureLoadingState: String,
    val activeTextureCount: Int,        // >=0 or -1 if unavailable
    val appMemoryUsedMb: Float,         // >=0f or -1f if unavailable
    val renderingWorkloadPercent: Float,// 0f..100f or -1f if unavailable
    val exportProgress: Float,          // 0f..1f or -1f if inactive/unavailable
    val fps: Float,                     // >=0f or -1f if unavailable
    val frameTimeMs: Float,             // >=0f or -1f if unavailable
    val operationDurationMs: Long,      // >=0 or -1 if unavailable
    val activeLodLevel: Int,            // >=0 or -1 if unavailable
    val errorCount: Int
) : Parcelable {

    constructor(parcel: Parcel) : this(
        timestampMs = parcel.readLong(),
        activeOperation = parcel.readString().orEmpty(),
        modelName = parcel.readString().orEmpty(),
        importProgress = parcel.readFloat(),
        vertexCount = parcel.readLong(),
        triangleCount = parcel.readLong(),
        meshProcessingState = parcel.readString().orEmpty(),
        textureLoadingState = parcel.readString().orEmpty(),
        activeTextureCount = parcel.readInt(),
        appMemoryUsedMb = parcel.readFloat(),
        renderingWorkloadPercent = parcel.readFloat(),
        exportProgress = parcel.readFloat(),
        fps = parcel.readFloat(),
        frameTimeMs = parcel.readFloat(),
        operationDurationMs = parcel.readLong(),
        activeLodLevel = parcel.readInt(),
        errorCount = parcel.readInt()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeLong(timestampMs)
        parcel.writeString(activeOperation)
        parcel.writeString(modelName)
        parcel.writeFloat(importProgress)
        parcel.writeLong(vertexCount)
        parcel.writeLong(triangleCount)
        parcel.writeString(meshProcessingState)
        parcel.writeString(textureLoadingState)
        parcel.writeInt(activeTextureCount)
        parcel.writeFloat(appMemoryUsedMb)
        parcel.writeFloat(renderingWorkloadPercent)
        parcel.writeFloat(exportProgress)
        parcel.writeFloat(fps)
        parcel.writeFloat(frameTimeMs)
        parcel.writeLong(operationDurationMs)
        parcel.writeInt(activeLodLevel)
        parcel.writeInt(errorCount)
    }

    override fun describeContents(): Int = 0

    /** Sanitizes untrusted cross-process bounds and caps string sizes defensively. */
    fun sanitized(nowMs: Long = System.currentTimeMillis()): PolyforgeTelemetry = copy(
        timestampMs = if (timestampMs > 0L) timestampMs else nowMs,
        activeOperation = activeOperation.trim().take(120).ifBlank { "Idle" },
        modelName = modelName.trim().take(120),
        importProgress = if (importProgress.isFinite() && importProgress in 0f..1f) importProgress else -1f,
        vertexCount = if (vertexCount >= 0L) vertexCount else -1L,
        triangleCount = if (triangleCount >= 0L) triangleCount else -1L,
        meshProcessingState = meshProcessingState.trim().take(80).ifBlank { "Idle" },
        textureLoadingState = textureLoadingState.trim().take(80).ifBlank { "Idle" },
        activeTextureCount = if (activeTextureCount >= 0) activeTextureCount else -1,
        appMemoryUsedMb = if (appMemoryUsedMb.isFinite() && appMemoryUsedMb >= 0f) appMemoryUsedMb else -1f,
        renderingWorkloadPercent = if (renderingWorkloadPercent.isFinite() && renderingWorkloadPercent in 0f..100f) {
            renderingWorkloadPercent
        } else {
            -1f
        },
        exportProgress = if (exportProgress.isFinite() && exportProgress in 0f..1f) exportProgress else -1f,
        fps = if (fps.isFinite() && fps in 0f..1000f) fps else -1f,
        frameTimeMs = if (frameTimeMs.isFinite() && frameTimeMs >= 0f) frameTimeMs else -1f,
        operationDurationMs = if (operationDurationMs >= 0L) operationDurationMs else -1L,
        activeLodLevel = if (activeLodLevel >= 0) activeLodLevel else -1,
        errorCount = errorCount.coerceAtLeast(0)
    )

    companion object CREATOR : Parcelable.Creator<PolyforgeTelemetry> {
        override fun createFromParcel(parcel: Parcel): PolyforgeTelemetry = PolyforgeTelemetry(parcel)
        override fun newArray(size: Int): Array<PolyforgeTelemetry?> = arrayOfNulls(size)
    }
}
