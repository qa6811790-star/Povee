package com.polyforge.ipc

import android.os.Parcel
import android.os.Parcelable

/**
 * Safe, app-level optimization directive sent from Power Engine to POLYFORGE 3D.
 * Contains zero root/hardware-overclock commands — only application-level tuning hints.
 */
data class OptimizationDirective(
    val profileId: String,
    val displayName: String,
    val targetFrameTimeMs: Float,
    val lodBiasLevel: Int,                  // 0=Full detail, 1=Balanced, 2=Reduced, 3=Aggressive
    val maxTextureDimension: Int,           // e.g. 4096, 2048, 1024
    val maxConcurrentMeshWorkers: Int,      // 1..N
    val trimAssetCacheRequested: Boolean,
    val throttleBackgroundTasks: Boolean,
    val thermalReductionActive: Boolean,
    val telemetryIntervalMs: Long,
    val issuedAtMs: Long,
    val reason: String
) : Parcelable {

    constructor(parcel: Parcel) : this(
        profileId = parcel.readString().orEmpty(),
        displayName = parcel.readString().orEmpty(),
        targetFrameTimeMs = parcel.readFloat(),
        lodBiasLevel = parcel.readInt(),
        maxTextureDimension = parcel.readInt(),
        maxConcurrentMeshWorkers = parcel.readInt(),
        trimAssetCacheRequested = parcel.readInt() != 0,
        throttleBackgroundTasks = parcel.readInt() != 0,
        thermalReductionActive = parcel.readInt() != 0,
        telemetryIntervalMs = parcel.readLong(),
        issuedAtMs = parcel.readLong(),
        reason = parcel.readString().orEmpty()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(profileId)
        parcel.writeString(displayName)
        parcel.writeFloat(targetFrameTimeMs)
        parcel.writeInt(lodBiasLevel)
        parcel.writeInt(maxTextureDimension)
        parcel.writeInt(maxConcurrentMeshWorkers)
        parcel.writeInt(if (trimAssetCacheRequested) 1 else 0)
        parcel.writeInt(if (throttleBackgroundTasks) 1 else 0)
        parcel.writeInt(if (thermalReductionActive) 1 else 0)
        parcel.writeLong(telemetryIntervalMs)
        parcel.writeLong(issuedAtMs)
        parcel.writeString(reason)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<OptimizationDirective> {
        override fun createFromParcel(parcel: Parcel): OptimizationDirective = OptimizationDirective(parcel)
        override fun newArray(size: Int): Array<OptimizationDirective?> = arrayOfNulls(size)
    }
}
