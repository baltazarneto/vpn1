package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.vpn.SplitMode
import com.example.vpn.TransportMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mask53DataStore: DataStore<Preferences> by preferencesDataStore(name = "mask53_prefs")

data class UserSettings(
    val selectedProfileId: Long = 0L,
    val preferredTransport: TransportMode = TransportMode.UDP_53_RAW,
    val blockTrackers: Boolean = true,
    val splitMode: SplitMode = SplitMode.ALL_APPS,
    val splitPackages: Set<String> = emptySet(),
    val darkTheme: Boolean = true,
    val customPort: Int = 53,
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val SELECTED_PROFILE_ID = longPreferencesKey("selected_profile_id")
        val PREFERRED_TRANSPORT = stringPreferencesKey("preferred_transport")
        val BLOCK_TRACKERS = booleanPreferencesKey("block_trackers")
        val SPLIT_MODE = stringPreferencesKey("split_mode")
        val SPLIT_PACKAGES = stringSetPreferencesKey("split_packages")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val CUSTOM_PORT = longPreferencesKey("custom_port")
    }

    val settingsFlow: Flow<UserSettings> = context.mask53DataStore.data.map { prefs ->
        val transportName = prefs[Keys.PREFERRED_TRANSPORT] ?: TransportMode.UDP_53_RAW.name
        val splitName = prefs[Keys.SPLIT_MODE] ?: SplitMode.ALL_APPS.name
        UserSettings(
            selectedProfileId = prefs[Keys.SELECTED_PROFILE_ID] ?: 0L,
            preferredTransport = runCatching { TransportMode.valueOf(transportName) }
                .getOrDefault(TransportMode.UDP_53_RAW),
            blockTrackers = prefs[Keys.BLOCK_TRACKERS] ?: true,
            splitMode = runCatching { SplitMode.valueOf(splitName) }
                .getOrDefault(SplitMode.ALL_APPS),
            splitPackages = prefs[Keys.SPLIT_PACKAGES] ?: emptySet(),
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            customPort = (prefs[Keys.CUSTOM_PORT] ?: 53L).toInt().coerceIn(1, 65535),
        )
    }

    suspend fun selectProfile(profileId: Long) {
        context.mask53DataStore.edit { it[Keys.SELECTED_PROFILE_ID] = profileId }
    }

    suspend fun setPreferredTransport(transport: TransportMode) {
        context.mask53DataStore.edit { it[Keys.PREFERRED_TRANSPORT] = transport.name }
    }

    suspend fun setBlockTrackers(enabled: Boolean) {
        context.mask53DataStore.edit { it[Keys.BLOCK_TRACKERS] = enabled }
    }

    suspend fun setSplitMode(mode: SplitMode) {
        context.mask53DataStore.edit { it[Keys.SPLIT_MODE] = mode.name }
    }

    suspend fun toggleSplitPackage(pkg: String) {
        context.mask53DataStore.edit { prefs ->
            val current = prefs[Keys.SPLIT_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(pkg)) current.remove(pkg)
            prefs[Keys.SPLIT_PACKAGES] = current
        }
    }

    suspend fun clearSplitPackages() {
        context.mask53DataStore.edit { it[Keys.SPLIT_PACKAGES] = emptySet() }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.mask53DataStore.edit { it[Keys.DARK_THEME] = enabled }
    }
}
