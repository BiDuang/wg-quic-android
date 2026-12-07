package io.github.wgquic.android

import android.app.Application
import io.github.wgquic.android.data.SettingsRepository
import io.github.wgquic.android.data.TunnelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WgQuicApp : Application() {

    lateinit var tunnelRepository: TunnelRepository
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        tunnelRepository = TunnelRepository(this)
        settingsRepository = SettingsRepository(this)
        appScope.launch {
            tunnelRepository.load()
        }
    }
}
