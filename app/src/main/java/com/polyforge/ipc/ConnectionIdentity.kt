package com.polyforge.ipc

import android.os.Parcel
import android.os.Parcelable

/**
 * Mutual identity descriptor exchanged during the authenticated Binder handshake.
 */
data class ConnectionIdentity(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val protocolVersion: Int,
    val signatureSha256: String,
    val timestampMs: Long
) : Parcelable {

    constructor(parcel: Parcel) : this(
        packageName = parcel.readString().orEmpty(),
        appName = parcel.readString().orEmpty(),
        versionName = parcel.readString().orEmpty(),
        versionCode = parcel.readLong(),
        protocolVersion = parcel.readInt(),
        signatureSha256 = parcel.readString().orEmpty(),
        timestampMs = parcel.readLong()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(packageName)
        parcel.writeString(appName)
        parcel.writeString(versionName)
        parcel.writeLong(versionCode)
        parcel.writeInt(protocolVersion)
        parcel.writeString(signatureSha256)
        parcel.writeLong(timestampMs)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<ConnectionIdentity> {
        const val CURRENT_PROTOCOL_VERSION = 1

        override fun createFromParcel(parcel: Parcel): ConnectionIdentity = ConnectionIdentity(parcel)
        override fun newArray(size: Int): Array<ConnectionIdentity?> = arrayOfNulls(size)
    }
}
