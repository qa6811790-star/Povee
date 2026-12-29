package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.IpcConstants
import com.example.core.PerformanceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.powerEngineDataStore: DataStore<Preferences> by preferencesDataStore(name = "power_engine_prefs")

data class EngineSettings(
    val activeMode: PerformanceMode = PerformanceMode.BALANCED,
    val autoThermalProtection: Boolean = true,
    val trustedPeerPackage: String = IpcConstants.DEFAULT_PEER_PACKAGE,
    val pinnedPeerSha256: String = ""
)

class EnginePreferencesRepository(private val context: Context) {

    private object Keys {
        val ACTIVE_MODE = stringPreferencesKey("active_mode")
        val AUTO_THERMAL = booleanPreferencesKey("auto_thermal_protection")
        val PEER_PACKAGE = stringPreferencesKey("trusted_peer_package")
        val PEER_SHA256 = stringPreferencesKey("pinned_peer_sha256")
    }

    val settingsFlow: Flow<EngineSettings> = context.powerEngineDataStore.data.map { prefs ->
        EngineSettings(
            activeMode = PerformanceMode.fromId(prefs[Keys.ACTIVE_MODE]),
            autoThermalProtection = prefs[Keys.AUTO_THERMAL] ?: true,
            trustedPeerPackage = prefs[Keys.PEER_PACKAGE]?.takeIf { it.isNotBlank() }
                ?: IpcConstants.DEFAULT_PEER_PACKAGE,
            pinnedPeerSha256 = prefs[Keys.PEER_SHA256].orEmpty()
        )
    }

    suspend fun setActiveMode(mode: PerformanceMode) {
        context.powerEngineDataStore.edit { it[Keys.ACTIVE_MODE] = mode.id }
    }

    suspend fun setAutoThermalProtection(enabled: Boolean) {
        context.powerEngineDataStore.edit { it[Keys.AUTO_THERMAL] = enabled }
    }

    suspend fun saveTrustPolicy(peerPackage: String, pinnedSha256: String) {
        context.powerEngineDataStore.edit { prefs ->
            prefs[Keys.PEER_PACKAGE] = peerPackage.trim()
            prefs[Keys.PEER_SHA256] = pinnedSha256.trim()
        }
    }
}
