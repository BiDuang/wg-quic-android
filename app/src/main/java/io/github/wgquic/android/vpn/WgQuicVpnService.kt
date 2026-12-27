package io.github.wgquic.android.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.TileService
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import io.github.wgquic.android.MainActivity
import io.github.wgquic.android.R
import io.github.wgquic.android.WgQuicApp
import io.github.wgquic.android.config.ConfigParser
import io.github.wgquic.android.config.ConfigValidator
import io.github.wgquic.android.data.LogStore
import io.github.wgquic.android.model.ConnectionState
import io.github.wgquic.android.model.SavedTunnel
import io.github.wgquic.android.model.SplitTunnelMode
import io.github.wgquic.android.model.TunnelRuntimeSnapshot
import io.github.wgquic.android.nativebridge.WgQuicNative
import io.github.wgquic.android.ui.components.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress

class WgQuicVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()

    @Volatile
    private var nativeHandle: Int = -1

    @Volatile
    private var currentTunnel: SavedTunnel? = null

    private var telemetryJob: Job? = null
    private var ddnsJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    // Tracks peer endpoint generations & last numeric endpoint for DDNS refresh.
    private val peerGenerations = mutableMapOf<String, Long>()
    private val peerResolvedEndpoints = mutableMapOf<String, String>()

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                serviceScope.launch { lifecycleMutex.withLock { stopActiveTunnel(userInitiated = true) } }
                return START_NOT_STICKY
            }
            ACTION_REDIAL -> {
                serviceScope.launch { refreshDdnsAndRedial(forceRedial = true) }
                return START_STICKY
            }
            ACTION_CONNECT_LAST -> {
                if (nativeHandle > 0) return START_STICKY
                startForeground(NOTIFICATION_ID, buildNotification(
                    getString(R.string.app_name), getString(R.string.state_connecting)))
                serviceScope.launch {
                    lifecycleMutex.withLock {
                        if (nativeHandle > 0) return@withLock
                        val app = application as WgQuicApp
                        val target = try {
                            if (app.tunnelRepository.tunnels.value.isEmpty()) app.tunnelRepository.load()
                            selectQuickTunnel(app.settingsRepository.current().lastActiveTunnelId,
                                app.tunnelRepository.tunnels.value.map { it.id })
                        } catch (e: java.io.IOException) {
                            LogStore.w(TAG, "Cannot read last tunnel")
                            null
                        }
                        if (target != null) {
                            startTunnelById(target)
                        } else {
                            withContext(Dispatchers.Main) {
                                android.widget.Toast.makeText(this@WgQuicVpnService,
                                    R.string.tile_select_tunnel, android.widget.Toast.LENGTH_LONG).show()
                                stopSelfResult(startId)
                            }
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_CONNECT -> {
                val tunnelId = intent.getStringExtra(EXTRA_TUNNEL_ID)
                if (!tunnelId.isNullOrBlank()) {
                    serviceScope.launch { lifecycleMutex.withLock { startTunnelById(tunnelId) } }
                }
                return START_STICKY
            }
            SERVICE_INTERFACE, null -> {
                // Triggered by Android Always-on VPN or system restart.
                serviceScope.launch {
                    lifecycleMutex.withLock {
                        val app = application as WgQuicApp
                        val settings = app.settingsRepository.current()
                        val lastId = settings.lastActiveTunnelId
                            ?: app.tunnelRepository.tunnels.value.firstOrNull()?.id
                        if (lastId != null) {
                            startTunnelById(lastId)
                        } else {
                            stopSelf()
                        }
                    }
                }
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun startTunnelById(tunnelId: String) {
        val app = application as WgQuicApp
        if (app.tunnelRepository.tunnels.value.isEmpty()) {
            app.tunnelRepository.load()
        }
        val tunnel = app.tunnelRepository.getById(tunnelId)
        if (tunnel == null) {
            LogStore.e(TAG, "Tunnel not found: $tunnelId")
            TunnelManager.update {
                TunnelRuntimeSnapshot(
                    state = ConnectionState.ERROR,
                    errorMessage = "Tunnel not found",
                )
            }
            stopSelf()
            return
        }

        if (nativeHandle > 0) {
            stopActiveTunnel(userInitiated = false)
        }

        val settings = app.settingsRepository.current()
        TunnelManager.update {
            TunnelRuntimeSnapshot(
                state = ConnectionState.CONNECTING,
                activeTunnelId = tunnel.id,
                activeTunnelName = tunnel.name,
            )
        }
        startForeground(
            NOTIFICATION_ID,
            buildNotification(
                title = getString(R.string.notif_title_connecting, tunnel.name),
                text = getString(R.string.state_connecting),
            )
        )
        requestTileUpdate()

        if (!WgQuicNative.isLoaded) {
            val msg = getString(R.string.native_lib_missing_title)
            LogStore.e(TAG, "$msg: ${WgQuicNative.loadError}")
            failAndStop(tunnel, msg)
            return
        }

        // Resolve any hostname endpoints over the underlying physical network before raising TUN.
        peerGenerations.clear()
        peerResolvedEndpoints.clear()
        val resolvedConfig = resolveEndpointsForTunnel(tunnel)
        val rawConf = ConfigParser.serialize(resolvedConfig)

        WgQuicNative.setDisableTunOffload(settings.disableTunOffload)

        val pfd = try {
            buildVpnInterface(tunnel)
        } catch (t: Throwable) {
            LogStore.e(TAG, "Failed to establish VpnService TUN: ${t.message}")
            failAndStop(tunnel, t.message ?: "Failed to create TUN interface")
            return
        }

        if (pfd == null) {
            failAndStop(tunnel, getString(R.string.msg_vpn_permission_denied))
            return
        }

        val tunFd = pfd.detachFd()
        val controlDir = File(cacheDir, "wgq").apply { mkdirs() }.absolutePath
        val ifaceName = sanitizeInterfaceName(tunnel.name)

        LogStore.i(TAG, "Starting wg-quic tunnel '${tunnel.name}' (iface=$ifaceName, mtu=${tunnel.config.effectiveMtu()})")
        val handle = WgQuicNative.turnOn(
            interfaceName = ifaceName,
            tunFd = tunFd,
            configText = rawConf,
            controlDir = controlDir,
            debug = settings.verboseLogging,
        )
        LogStore.appendNativeLines(WgQuicNative.drainLogs())

        if (handle <= 0) {
            val err = WgQuicNative.lastError().ifBlank { "nativeTurnOn failed (code=$handle)" }
            LogStore.e(TAG, "Failed to start wg-quic core: $err")
            failAndStop(tunnel, err)
            return
        }

        nativeHandle = handle
        currentTunnel = tunnel
        app.settingsRepository.setLastActiveTunnelId(tunnel.id)

        val connectedAt = System.currentTimeMillis()
        TunnelManager.update {
            TunnelRuntimeSnapshot(
                state = ConnectionState.CONNECTED,
                activeTunnelId = tunnel.id,
                activeTunnelName = tunnel.name,
                connectedSinceMillis = connectedAt,
            )
        }
        updateNotification(
            title = getString(R.string.notif_title_connected, tunnel.name),
            text = getString(R.string.notif_text_stats, "0 B", "0 B"),
        )
        requestTileUpdate()

        startTelemetryLoop(handle, tunnel)
        startDdnsLoop(tunnel)
        if (settings.autoReconnectOnNetworkChange) {
            registerNetworkCallback()
        }
    }

    private fun buildVpnInterface(tunnel: SavedTunnel) = Builder().apply {
        setSession(tunnel.name)
        setMtu(tunnel.config.effectiveMtu())
        setBlocking(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setMetered(false)
        }

        for (addrCidr in tunnel.config.iface.addresses) {
            val (addr, prefix) = ConfigValidator.parseCidr(addrCidr)
                ?: throw IllegalArgumentException("Invalid Address: $addrCidr")
            addAddress(addr, prefix)
        }

        for (dnsEntry in tunnel.config.iface.dns) {
            val numeric = ConfigValidator.parseNumericIp(dnsEntry)
            if (numeric != null) {
                addDnsServer(numeric)
            } else if (dnsEntry.isNotBlank()) {
                addSearchDomain(dnsEntry.trim())
            }
        }

        val addedRoutes = mutableSetOf<String>()
        var hasIpv4Route = false
        var hasIpv6Route = false
        for (peer in tunnel.config.peers) {
            for (cidr in peer.allowedIps) {
                val (addr, prefix) = ConfigValidator.parseCidr(cidr)
                    ?: throw IllegalArgumentException("Invalid AllowedIPs: $cidr")
                if (addr is Inet4Address) {
                    hasIpv4Route = true
                } else {
                    hasIpv6Route = true
                }
                val key = "${addr.hostAddress}/$prefix"
                if (addedRoutes.add(key)) {
                    addRoute(addr, prefix)
                }
            }
        }
        // When split-tunneling only one IP family, allow the other family to bypass the VPN
        // instead of letting Android install an unreachable default route for it.
        if (!hasIpv4Route) {
            allowFamily(OsConstants.AF_INET)
        }
        if (!hasIpv6Route) {
            allowFamily(OsConstants.AF_INET6)
        }

        // Prevent routing loops across all split-tunneling modes.
        when (tunnel.splitTunnel.mode) {
            SplitTunnelMode.ALL -> {
                runCatching { addDisallowedApplication(packageName) }
                LogStore.i(TAG, "Split tunnel: ALL apps (excluding self)")
            }
            SplitTunnelMode.EXCLUDE -> {
                runCatching { addDisallowedApplication(packageName) }
                val applied = mutableListOf<String>()
                for (pkg in tunnel.splitTunnel.packages) {
                    if (pkg != packageName) {
                        runCatching { addDisallowedApplication(pkg) }
                            .onSuccess { applied.add(pkg) }
                            .onFailure { err ->
                                LogStore.w(TAG, "Failed to exclude package $pkg: ${err.message}")
                            }
                    }
                }
                LogStore.i(TAG, "Split tunnel: EXCLUDE ${applied.size} app(s): ${applied.joinToString(", ")}")
            }
            SplitTunnelMode.INCLUDE -> {
                val applied = mutableListOf<String>()
                for (pkg in tunnel.splitTunnel.packages) {
                    if (pkg != packageName) {
                        runCatching { addAllowedApplication(pkg) }
                            .onSuccess { applied.add(pkg) }
                            .onFailure { err ->
                                LogStore.w(TAG, "Failed to include package $pkg: ${err.message}")
                            }
                    }
                }
                if (applied.isEmpty()) {
                    // Fallback to excluding self if selected packages were uninstalled.
                    runCatching { addDisallowedApplication(packageName) }
                    LogStore.w(TAG, "Split tunnel: INCLUDE list empty; falling back to ALL apps")
                } else {
                    LogStore.i(TAG, "Split tunnel: INCLUDE ${applied.size} app(s): ${applied.joinToString(", ")}")
                }
            }
        }
    }.establish()

    private fun resolveEndpointsForTunnel(tunnel: SavedTunnel) = tunnel.config.copy(
        peers = tunnel.config.peers.map { peer ->
            val ep = peer.endpoint.trim()
            if (ep.isEmpty()) return@map peer
            val (host, port) = ConfigValidator.parseHostPort(ep) ?: return@map peer
            if (ConfigValidator.isNumericIp(host)) {
                peerGenerations[peer.publicKey] = 1L
                peerResolvedEndpoints[peer.publicKey] = ep
                return@map peer
            }
            val resolvedIp = resolveHostOverPhysicalNetwork(host)
            if (resolvedIp != null) {
                val numeric = ConfigValidator.formatEndpoint(resolvedIp, port)
                peerGenerations[peer.publicKey] = 1L
                peerResolvedEndpoints[peer.publicKey] = numeric
                LogStore.i(TAG, "Resolved DDNS endpoint $ep -> $numeric")
                peer.copy(endpoint = numeric)
            } else {
                LogStore.w(TAG, "Could not pre-resolve $ep on physical network; deferring to Go resolver")
                peer
            }
        }
    )

    private fun resolveHostOverPhysicalNetwork(host: String): String? {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val physicalNetwork = cm?.allNetworks?.firstOrNull { net ->
            val caps = cm.getNetworkCapabilities(net)
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        val addresses: Array<InetAddress>? = runCatching {
            if (physicalNetwork != null) {
                physicalNetwork.getAllByName(host)
            } else {
                InetAddress.getAllByName(host)
            }
        }.getOrNull()
        if (addresses.isNullOrEmpty()) return null
        val preferred = addresses.firstOrNull { it is Inet4Address } ?: addresses.first()
        return preferred.hostAddress
    }

    private fun startTelemetryLoop(handle: Int, tunnel: SavedTunnel) {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            var lastRx = 0L
            var lastTx = 0L
            var lastSampleMs = System.currentTimeMillis()
            while (isActive && nativeHandle == handle) {
                val status = WgQuicNative.getStatus(handle)
                LogStore.appendNativeLines(WgQuicNative.drainLogs())
                if (status != null) {
                    val now = System.currentTimeMillis()
                    val elapsedMs = (now - lastSampleMs).coerceAtLeast(250L)
                    val totalRx = status.stats.wgRxBytes
                    val totalTx = status.stats.wgTxBytes
                    val rxRate = if (totalRx >= lastRx) ((totalRx - lastRx) * 1000L) / elapsedMs else 0L
                    val txRate = if (totalTx >= lastTx) ((totalTx - lastTx) * 1000L) / elapsedMs else 0L
                    lastRx = totalRx
                    lastTx = totalTx
                    lastSampleMs = now

                    TunnelManager.update { current ->
                        current.copy(
                            state = ConnectionState.CONNECTED,
                            status = status,
                            rxBytesPerSec = rxRate,
                            txBytesPerSec = txRate,
                        )
                    }
                    updateNotification(
                        title = getString(R.string.notif_title_connected, tunnel.name),
                        text = getString(
                            R.string.notif_text_stats,
                            Formatters.formatBytes(totalRx),
                            Formatters.formatBytes(totalTx),
                        ),
                    )
                }
                delay(1000L)
            }
        }
    }

    private fun startDdnsLoop(tunnel: SavedTunnel) {
        ddnsJob?.cancel()
        val hasDynamicPeers = tunnel.config.peers.any { peer ->
            val host = ConfigValidator.parseHostPort(peer.endpoint)?.first ?: return@any false
            !ConfigValidator.isNumericIp(host)
        }
        if (!hasDynamicPeers) return

        ddnsJob = serviceScope.launch {
            while (isActive && nativeHandle > 0) {
                delay(60_000L)
                refreshDdnsAndRedial(forceRedial = false)
            }
        }
    }

    private suspend fun refreshDdnsAndRedial(forceRedial: Boolean) = withContext(Dispatchers.IO) {
        val handle = nativeHandle
        val tunnel = currentTunnel
        if (handle <= 0 || tunnel == null) return@withContext

        for (peer in tunnel.config.peers) {
            val ep = peer.endpoint.trim()
            val (host, port) = ConfigValidator.parseHostPort(ep) ?: continue
            var updated = false
            if (!ConfigValidator.isNumericIp(host)) {
                val resolvedIp = resolveHostOverPhysicalNetwork(host)
                if (resolvedIp != null) {
                    val numeric = ConfigValidator.formatEndpoint(resolvedIp, port)
                    val prev = peerResolvedEndpoints[peer.publicKey]
                    if (numeric != prev) {
                        val nextGen = (peerGenerations[peer.publicKey] ?: 1L) + 1L
                        val err = WgQuicNative.updatePeerEndpoint(handle, peer.publicKey, numeric, nextGen)
                        if (err == null) {
                            peerGenerations[peer.publicKey] = nextGen
                            peerResolvedEndpoints[peer.publicKey] = numeric
                            updated = true
                            LogStore.i(TAG, "DDNS updated ${peer.publicKey.take(8)}… -> $numeric (gen=$nextGen)")
                        } else {
                            LogStore.w(TAG, "DDNS update failed: $err")
                        }
                    }
                }
            }
            if (forceRedial && !updated) {
                val err = WgQuicNative.redialPeer(handle, peer.publicKey)
                if (err != null) {
                    LogStore.w(TAG, "Redial peer failed: $err")
                } else {
                    LogStore.i(TAG, "Redialed peer ${peer.publicKey.take(8)}…")
                }
            }
        }
    }

    private fun registerNetworkCallback() {
        unregisterNetworkCallback()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        var firstCallback = true
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (firstCallback) {
                    firstCallback = false
                    return
                }
                LogStore.i(TAG, "Underlying network changed; refreshing DDNS and redialing QUIC")
                serviceScope.launch {
                    delay(500L)
                    refreshDdnsAndRedial(forceRedial = true)
                }
            }
        }
        networkCallback = cb
        runCatching { cm.registerNetworkCallback(request, cb) }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun stopActiveTunnel(userInitiated: Boolean) {
        telemetryJob?.cancel()
        telemetryJob = null
        ddnsJob?.cancel()
        ddnsJob = null
        unregisterNetworkCallback()

        val handle = nativeHandle
        nativeHandle = -1
        currentTunnel = null

        if (handle > 0) {
            TunnelManager.update { it.copy(state = ConnectionState.DISCONNECTING) }
            WgQuicNative.turnOff(handle)
            LogStore.appendNativeLines(WgQuicNative.drainLogs())
        }

        TunnelManager.update { TunnelRuntimeSnapshot(state = ConnectionState.DISCONNECTED) }
        requestTileUpdate()

        if (userInitiated) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun failAndStop(tunnel: SavedTunnel, message: String) {
        stopActiveTunnel(userInitiated = false)
        TunnelManager.update {
            TunnelRuntimeSnapshot(
                state = ConnectionState.ERROR,
                activeTunnelId = tunnel.id,
                activeTunnelName = tunnel.name,
                errorMessage = message,
            )
        }
        requestTileUpdate()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        LogStore.w(TAG, "VPN permission revoked by system")
        serviceScope.launch { lifecycleMutex.withLock { stopActiveTunnel(userInitiated = true) } }
        super.onRevoke()
    }

    override fun onDestroy() {
        stopActiveTunnel(userInitiated = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WgQuicVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_key)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.action_disconnect), disconnectIntent)
            .build()
    }

    private fun updateNotification(title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    private fun requestTileUpdate() {
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, WgQuicTileService::class.java),
            )
        }
    }

    private fun sanitizeInterfaceName(raw: String): String {
        val filtered = raw.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }
        return filtered.take(15).ifEmpty { "wg0" }
    }

    companion object {
        private const val TAG = "WgQuicVpnService"
        private const val NOTIFICATION_CHANNEL_ID = "wg_quic_vpn_status"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_CONNECT_LAST = "io.github.wgquic.android.action.CONNECT_LAST"
        const val ACTION_CONNECT = "io.github.wgquic.android.action.CONNECT"
        const val ACTION_DISCONNECT = "io.github.wgquic.android.action.DISCONNECT"
        const val ACTION_REDIAL = "io.github.wgquic.android.action.REDIAL"
        const val EXTRA_TUNNEL_ID = "extra_tunnel_id"
    }
}
