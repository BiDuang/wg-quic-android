package io.github.wgquic.android.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.wgquic.android.WgQuicApp
import io.github.wgquic.android.data.LogStore
import io.github.wgquic.android.model.AppLanguage
import io.github.wgquic.android.model.AppSettings
import io.github.wgquic.android.model.ConnectionState
import io.github.wgquic.android.model.LogEntry
import io.github.wgquic.android.model.SavedTunnel
import io.github.wgquic.android.model.SplitTunnelConfig
import io.github.wgquic.android.model.ThemeMode
import io.github.wgquic.android.model.TunnelRuntimeSnapshot
import io.github.wgquic.android.vpn.TunnelManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as WgQuicApp
    private val tunnelRepo = app.tunnelRepository
    private val settingsRepo = app.settingsRepository

    val tunnels: StateFlow<List<SavedTunnel>> = tunnelRepo.tunnels
    val runtime: StateFlow<TunnelRuntimeSnapshot> = TunnelManager.runtime
    val logs: StateFlow<List<LogEntry>> = LogStore.entries

    val settings: StateFlow<AppSettings> = settingsRepo.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings(),
    )

    private val _vpnConsentRequest = MutableSharedFlow<Pair<Intent, String>>(extraBufferCapacity = 1)
    val vpnConsentRequest = _vpnConsentRequest.asSharedFlow()

    fun getTunnel(id: String): SavedTunnel? = tunnelRepo.getById(id)

    fun requestConnect(tunnelId: String) {
        val context = getApplication<Application>()
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            _vpnConsentRequest.tryEmit(prepareIntent to tunnelId)
        } else {
            TunnelManager.connect(context, tunnelId)
        }
    }

    fun onVpnConsentGranted(tunnelId: String) {
        TunnelManager.connect(getApplication(), tunnelId)
    }

    fun disconnect() {
        TunnelManager.disconnect(getApplication())
    }

    fun toggleTunnel(tunnelId: String) {
        val current = runtime.value
        val isActive = current.activeTunnelId == tunnelId &&
            (current.state == ConnectionState.CONNECTED || current.state == ConnectionState.CONNECTING)
        if (isActive) {
            disconnect()
        } else {
            requestConnect(tunnelId)
        }
    }

    fun redialActive() {
        TunnelManager.triggerRedial(getApplication())
    }

    fun saveTunnel(tunnel: SavedTunnel, onDone: (SavedTunnel) -> Unit = {}) {
        viewModelScope.launch {
            val saved = tunnelRepo.upsert(tunnel)
            reapplyIfActive(saved.id)
            onDone(saved)
        }
    }

    fun importConf(
        suggestedName: String,
        confText: String,
        onSuccess: (SavedTunnel) -> Unit,
        onError: (String) -> Unit,
    ) {
        viewModelScope.launch {
            runCatching {
                tunnelRepo.importFromConf(suggestedName, confText)
            }.onSuccess(onSuccess)
                .onFailure { err -> onError(err.message ?: "Parse failed") }
        }
    }

    fun duplicateTunnel(tunnelId: String, onDone: (SavedTunnel?) -> Unit = {}) {
        viewModelScope.launch {
            onDone(tunnelRepo.duplicate(tunnelId))
        }
    }

    fun deleteTunnel(tunnelId: String) {
        viewModelScope.launch {
            if (runtime.value.activeTunnelId == tunnelId && runtime.value.state != ConnectionState.DISCONNECTED) {
                disconnect()
            }
            tunnelRepo.delete(tunnelId)
        }
    }

    fun updateSplitTunnel(tunnelId: String, config: SplitTunnelConfig, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            tunnelRepo.updateSplitTunnel(tunnelId, config)
            reapplyIfActive(tunnelId)
            onDone()
        }
    }

    private fun reapplyIfActive(tunnelId: String) {
        val current = runtime.value
        val isActive = current.activeTunnelId == tunnelId &&
            (current.state == ConnectionState.CONNECTED || current.state == ConnectionState.CONNECTING)
        if (isActive) {
            requestConnect(tunnelId)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setDynamicColor(enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            settingsRepo.setLanguage(language)
            val locales = if (language.localeTag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(language.localeTag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoReconnect(enabled) }
    }

    fun setRestoreOnBoot(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setRestoreOnBoot(enabled) }
    }

    fun setDisableTunOffload(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setDisableTunOffload(enabled) }
    }

    fun setVerboseLogging(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setVerboseLogging(enabled) }
    }

    fun clearLogs() {
        LogStore.clear()
    }
}
