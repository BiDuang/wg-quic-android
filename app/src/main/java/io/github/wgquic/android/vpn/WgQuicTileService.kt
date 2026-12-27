package io.github.wgquic.android.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.wgquic.android.R
import io.github.wgquic.android.model.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WgQuicTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var updates: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        updates?.cancel()
        updates = scope.launch {
            TunnelManager.runtime.map { it.state to it.activeTunnelName }
                .distinctUntilChanged().collect { refreshTile() }
        }
    }

    override fun onStopListening() {
        updates?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        when (TunnelManager.runtime.value.state) {
            ConnectionState.CONNECTED, ConnectionState.CONNECTING -> TunnelManager.disconnect(this)
            ConnectionState.DISCONNECTING -> return
            else -> {
                if (VpnService.prepare(this) != null) return openConsent()
                // Dispatch during the click; System UI can unbind this tile immediately.
                try {
                    TunnelManager.connectLast(this)
                } catch (_: IllegalStateException) {
                    openConsent()
                } catch (_: SecurityException) {
                    openConsent()
                }
            }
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

    private fun openConsent() {
        val intent = Intent(this, TileConsentActivity::class.java).apply {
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
