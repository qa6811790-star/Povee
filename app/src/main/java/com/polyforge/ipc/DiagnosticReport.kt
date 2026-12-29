package com.polyforge.ipc

import android.os.Parcel
import android.os.Parcelable

/**
 * Structured crash/diagnostic event reported by POLYFORGE 3D over IPC.
 */
data class DiagnosticReport(
    val timestampMs: Long,
    val severity: String,      // INFO, WARN, ERROR, CRITICAL
    val category: String,      // OOM, MESH, IMPORT, RENDERER, TEXTURE, SERVICE, IPC, THERMAL
    val title: String,
    val details: String,
    val stackSummary: String
) : Parcelable {

    constructor(parcel: Parcel) : this(
        timestampMs = parcel.readLong(),
        severity = parcel.readString().orEmpty(),
        category = parcel.readString().orEmpty(),
        title = parcel.readString().orEmpty(),
        details = parcel.readString().orEmpty(),
        stackSummary = parcel.readString().orEmpty()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeLong(timestampMs)
        parcel.writeString(severity)
        parcel.writeString(category)
        parcel.writeString(title)
        parcel.writeString(details)
        parcel.writeString(stackSummary)
    }

    override fun describeContents(): Int = 0

    fun sanitized(nowMs: Long = System.currentTimeMillis()): DiagnosticReport {
        val allowedSeverities = setOf("INFO", "WARN", "ERROR", "CRITICAL")
        val allowedCategories = setOf("OOM", "MESH", "IMPORT", "RENDERER", "TEXTURE", "SERVICE", "IPC", "THERMAL")
        val normSeverity = severity.trim().uppercase()
        val normCategory = category.trim().uppercase()
        return copy(
            timestampMs = if (timestampMs > 0L) timestampMs else nowMs,
            severity = if (normSeverity in allowedSeverities) normSeverity else "INFO",
            category = if (normCategory in allowedCategories) normCategory else "SERVICE",
            title = title.trim().take(120).ifBlank { "Unnamed Event" },
            details = details.trim().take(800),
            stackSummary = stackSummary.trim().take(1200)
        )
    }

    companion object CREATOR : Parcelable.Creator<DiagnosticReport> {
        override fun createFromParcel(parcel: Parcel): DiagnosticReport = DiagnosticReport(parcel)
        override fun newArray(size: Int): Array<DiagnosticReport?> = arrayOfNulls(size)
    }
}
