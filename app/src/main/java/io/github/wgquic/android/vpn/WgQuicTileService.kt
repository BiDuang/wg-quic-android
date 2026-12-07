package io.github.wgquic.android.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.wgquic.android.MainActivity
import io.github.wgquic.android.R
import io.github.wgquic.android.WgQuicApp
import io.github.wgquic.android.model.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WgQuicTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val snapshot = TunnelManager.runtime.value
        if (snapshot.state == ConnectionState.CONNECTED || snapshot.state == ConnectionState.CONNECTING) {
            TunnelManager.disconnect(this)
            refreshTile()
            return
        }

        // If Android VPN consent hasn't been granted yet, open MainActivity to prompt the user.
        if (VpnService.prepare(this) != null) {
            openApp()
            return
        }

        scope.launch {
            val app = application as WgQuicApp
            if (app.tunnelRepository.tunnels.value.isEmpty()) {
                app.tunnelRepository.load()
            }
            val targetId = app.settingsRepository.current().lastActiveTunnelId
                ?: app.tunnelRepository.tunnels.value.firstOrNull()?.id
            if (targetId != null) {
                TunnelManager.connect(this@WgQuicTileService, targetId)
            } else {
                openApp()
            }
            refreshTile()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val snapshot = TunnelManager.runtime.value
        tile.label = getString(R.string.app_name)
        when (snapshot.state) {
            ConnectionState.CONNECTED, ConnectionState.CONNECTING -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = snapshot.activeTunnelName
                        ?: getString(R.string.state_connected)
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tile_subtitle_disconnected)
                }
            }
        }
        tile.updateTile()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
