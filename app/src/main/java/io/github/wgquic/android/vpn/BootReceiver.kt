package io.github.wgquic.android.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import io.github.wgquic.android.WgQuicApp
import io.github.wgquic.android.data.LogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? WgQuicApp ?: return@launch
                val settings = app.settingsRepository.current()
                if (!settings.restoreOnBoot) return@launch
                val tunnelId = settings.lastActiveTunnelId ?: return@launch
                if (VpnService.prepare(context) != null) {
                    LogStore.w("BootReceiver", "Skipping boot auto-connect: VPN permission not granted")
                    return@launch
                }
                LogStore.i("BootReceiver", "Restoring tunnel after boot: $tunnelId")
                TunnelManager.connect(context, tunnelId)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
