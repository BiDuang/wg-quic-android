package io.github.wgquic.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.wgquic.android.model.AppLanguage
import io.github.wgquic.android.model.AppSettings
import io.github.wgquic.android.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "wg_quic_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val LANGUAGE = stringPreferencesKey("language")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect_network_change")
        val RESTORE_ON_BOOT = booleanPreferencesKey("restore_on_boot")
        val DISABLE_TUN_OFFLOAD = booleanPreferencesKey("disable_tun_offload")
        val VERBOSE_LOGGING = booleanPreferencesKey("verbose_logging")
        val LAST_ACTIVE_TUNNEL_ID = stringPreferencesKey("last_active_tunnel_id")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM,
            autoReconnectOnNetworkChange = prefs[Keys.AUTO_RECONNECT] ?: true,
            restoreOnBoot = prefs[Keys.RESTORE_ON_BOOT] ?: false,
            disableTunOffload = prefs[Keys.DISABLE_TUN_OFFLOAD] ?: false,
            verboseLogging = prefs[Keys.VERBOSE_LOGGING] ?: false,
            lastActiveTunnelId = prefs[Keys.LAST_ACTIVE_TUNNEL_ID]?.takeIf { it.isNotBlank() },
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setRestoreOnBoot(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.RESTORE_ON_BOOT] = enabled }
    }

    suspend fun setDisableTunOffload(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DISABLE_TUN_OFFLOAD] = enabled }
    }

    suspend fun setVerboseLogging(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VERBOSE_LOGGING] = enabled }
    }

    suspend fun setLastActiveTunnelId(tunnelId: String?) {
        context.settingsDataStore.edit { prefs ->
            if (tunnelId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_ACTIVE_TUNNEL_ID)
            } else {
                prefs[Keys.LAST_ACTIVE_TUNNEL_ID] = tunnelId
            }
        }
    }
}
