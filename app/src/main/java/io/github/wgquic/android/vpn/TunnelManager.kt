package io.github.wgquic.android.vpn

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.wgquic.android.model.ConnectionState
import io.github.wgquic.android.model.TunnelRuntimeSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object TunnelManager {

    private val _runtime = MutableStateFlow(TunnelRuntimeSnapshot())
    val runtime: StateFlow<TunnelRuntimeSnapshot> = _runtime.asStateFlow()

    internal fun update(transform: (TunnelRuntimeSnapshot) -> TunnelRuntimeSnapshot) {
        _runtime.value = transform(_runtime.value)
    }

    fun connect(context: Context, tunnelId: String) {
        val intent = Intent(context, WgQuicVpnService::class.java).apply {
            action = WgQuicVpnService.ACTION_CONNECT
            putExtra(WgQuicVpnService.EXTRA_TUNNEL_ID, tunnelId)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun connectLast(context: Context) {
        ContextCompat.startForegroundService(context, Intent(context, WgQuicVpnService::class.java)
            .setAction(WgQuicVpnService.ACTION_CONNECT_LAST))
    }

    fun disconnect(context: Context) {
        val intent = Intent(context, WgQuicVpnService::class.java).apply {
            action = WgQuicVpnService.ACTION_DISCONNECT
        }
        context.startService(intent)
    }

    fun triggerRedial(context: Context) {
        if (_runtime.value.state != ConnectionState.CONNECTED) return
        val intent = Intent(context, WgQuicVpnService::class.java).apply {
            action = WgQuicVpnService.ACTION_REDIAL
        }
        context.startService(intent)
    }
}
