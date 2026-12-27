package io.github.wgquic.android.vpn

import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import io.github.wgquic.android.R

// Non-exported: only the tile can request this foreground consent flow.
class TileConsentActivity : ComponentActivity() {
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) connect() else {
            Toast.makeText(this, R.string.msg_vpn_permission_denied, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val request = VpnService.prepare(this)
        if (request == null) connect() else consent.launch(request)
    }

    private fun connect() {
        try {
            TunnelManager.connectLast(this)
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.tile_start_failed, Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
