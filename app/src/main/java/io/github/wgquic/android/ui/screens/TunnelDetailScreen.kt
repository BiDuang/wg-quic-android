package io.github.wgquic.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wgquic.android.R
import io.github.wgquic.android.model.ConnectionState
import io.github.wgquic.android.model.PeerConfig
import io.github.wgquic.android.model.PeerTelemetry
import io.github.wgquic.android.model.SavedTunnel
import io.github.wgquic.android.model.SplitTunnelMode
import io.github.wgquic.android.model.TunnelRuntimeSnapshot
import io.github.wgquic.android.nativebridge.WgQuicNative
import io.github.wgquic.android.ui.components.CollapsibleCard
import io.github.wgquic.android.ui.components.Formatters
import io.github.wgquic.android.ui.components.MetricCard
import io.github.wgquic.android.ui.components.StatusBadge
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunnelDetailScreen(
    tunnel: SavedTunnel?,
    runtime: TunnelRuntimeSnapshot,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onConfigureApps: (String) -> Unit,
    onToggleConnect: (String) -> Unit,
    onRedial: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    if (tunnel == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.detail_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.cd_back))
                        }
                    },
                )
            }
        ) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.tunnels_empty_title))
            }
        }
        return
    }

    val isThisTunnelActive = runtime.activeTunnelId == tunnel.id
    val effectiveState = if (isThisTunnelActive) runtime.state else ConnectionState.DISCONNECTED
    val liveStatus = if (isThisTunnelActive && runtime.state == ConnectionState.CONNECTED) runtime.status else null
    val derivedPubKey = remember(tunnel.config.iface.privateKey, liveStatus?.publicKey) {
        liveStatus?.publicKey?.takeIf { it.isNotBlank() }
            ?: WgQuicNative.derivePublicKey(tunnel.config.iface.privateKey)
    }

    fun copyToClipboard(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.msg_copied))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tunnel.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(onClick = { onEdit(tunnel.id) }) {
                        Icon(Icons.Outlined.Edit, stringResource(R.string.action_edit))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Tier 1: Connection control
            item(key = "control_header") {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.detail_section_status),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            StatusBadge(state = effectiveState)
                        }

                        if (isThisTunnelActive && runtime.state == ConnectionState.ERROR && !runtime.errorMessage.isNullOrBlank()) {
                            Text(
                                text = runtime.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val active = effectiveState == ConnectionState.CONNECTED || effectiveState == ConnectionState.CONNECTING
                            Button(
                                onClick = { onToggleConnect(tunnel.id) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (active) R.string.action_disconnect else R.string.action_connect
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            if (effectiveState == ConnectionState.CONNECTED) {
                                FilledTonalButton(
                                    onClick = {
                                        onRedial()
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.msg_redial_sent)
                                            )
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.action_redial),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tier 1: Primary live metrics (Down / Up / RTT / FEC fixed)
            if (liveStatus != null) {
                item(key = "primary_metrics") {
                    val stats = liveStatus.stats
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetricCard(
                                label = stringResource(R.string.metric_rx),
                                value = Formatters.formatBytes(stats.wgRxBytes),
                                subtitle = Formatters.formatRate(runtime.rxBytesPerSec),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                            MetricCard(
                                label = stringResource(R.string.metric_tx),
                                value = Formatters.formatBytes(stats.wgTxBytes),
                                subtitle = Formatters.formatRate(runtime.txBytesPerSec),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetricCard(
                                label = stringResource(R.string.metric_rtt),
                                value = Formatters.formatRttUs(stats.quicSmoothedRttUs),
                                subtitle = if (stats.quicMinRttUs > 0) "min ${Formatters.formatRttUs(stats.quicMinRttUs)}" else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                            MetricCard(
                                label = stringResource(R.string.metric_fec_recovered),
                                value = stats.fecRecovered.toString(),
                                subtitle = "${stringResource(R.string.metric_parity)} ${stats.fecCurrentParityShards}",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }

            // Tier 2: App Routing (full-row clickable, zero button overflow)
            item(key = "split_tunnel_card") {
                val splitDesc = when (tunnel.splitTunnel.mode) {
                    SplitTunnelMode.ALL -> stringResource(R.string.split_mode_all)
                    SplitTunnelMode.EXCLUDE -> stringResource(
                        R.string.split_mode_exclude,
                        tunnel.splitTunnel.packages.size,
                    )
                    SplitTunnelMode.INCLUDE -> stringResource(
                        R.string.split_mode_include,
                        tunnel.splitTunnel.packages.size,
                    )
                }
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onConfigureApps(tunnel.id) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_section_split_tunnel),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = splitDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.action_configure),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Tier 2: Peers
            itemsIndexed(tunnel.config.peers, key = { _, peer -> peer.id }) { idx, peer ->
                val telemetry = liveStatus?.peers?.firstOrNull { it.publicKey == peer.publicKey }
                PeerDetailCard(
                    index = idx + 1,
                    totalPeers = tunnel.config.peers.size,
                    peer = peer,
                    telemetry = telemetry,
                    onCopyKey = { copyToClipboard("PeerPublicKey", peer.publicKey) },
                )
            }

            // Tier 3 (Collapsible): Advanced live QUIC / FEC metrics
            if (liveStatus != null) {
                item(key = "advanced_telemetry") {
                    val stats = liveStatus.stats
                    CollapsibleCard(
                        title = stringResource(R.string.detail_advanced_telemetry),
                        subtitle = "${stringResource(R.string.metric_loss_est)} ${Formatters.formatLossPpm(stats.fecLossEstimatePpm)} · CWND ${Formatters.formatBytes(stats.quicCwndBytes)}",
                    ) {
                        DetailRow(
                            label = stringResource(R.string.metric_loss_est),
                            value = Formatters.formatLossPpm(stats.fecLossEstimatePpm),
                            monospace = true,
                        )
                        DetailRow(
                            label = stringResource(R.string.metric_parity),
                            value = stats.fecCurrentParityShards.toString(),
                            monospace = true,
                        )
                        DetailRow(
                            label = stringResource(R.string.metric_cwnd),
                            value = Formatters.formatBytes(stats.quicCwndBytes),
                            monospace = true,
                        )
                        DetailRow(
                            label = stringResource(R.string.metric_sessions),
                            value = stats.activeSessions.toString(),
                            monospace = true,
                        )
                    }
                }
            }

            // Tier 3 (Collapsible): Interface & Transport details
            item(key = "advanced_config") {
                val addrSummary = tunnel.config.iface.addresses.firstOrNull() ?: "—"
                val transportSummary = "${tunnel.config.transport.congestion} / FEC ${tunnel.config.transport.fec} / ${tunnel.config.transport.obfs}"
                CollapsibleCard(
                    title = stringResource(R.string.detail_advanced_config),
                    subtitle = "$addrSummary · $transportSummary",
                ) {
                    if (derivedPubKey.isNotBlank()) {
                        DetailRow(
                            label = stringResource(R.string.label_public_key),
                            value = Formatters.shortenKey(derivedPubKey),
                            monospace = true,
                            onCopy = { copyToClipboard("PublicKey", derivedPubKey) },
                        )
                    }
                    DetailRow(
                        label = stringResource(R.string.label_addresses),
                        value = tunnel.config.iface.addresses.joinToString(", ").ifBlank { "—" },
                        monospace = true,
                    )
                    if (tunnel.config.iface.dns.isNotEmpty()) {
                        DetailRow(
                            label = stringResource(R.string.label_dns),
                            value = tunnel.config.iface.dns.joinToString(", "),
                            monospace = true,
                        )
                    }
                    DetailRow(
                        label = stringResource(R.string.label_mtu),
                        value = tunnel.config.effectiveMtu().toString(),
                    )
                    HorizontalDivider()
                    DetailRow(stringResource(R.string.label_congestion), tunnel.config.transport.congestion)
                    DetailRow(stringResource(R.string.label_fec), tunnel.config.transport.fec)
                    DetailRow(stringResource(R.string.label_obfs), tunnel.config.transport.obfs)
                }
            }
        }
    }
}

@Composable
private fun PeerDetailCard(
    index: Int,
    totalPeers: Int,
    peer: PeerConfig,
    telemetry: PeerTelemetry?,
    onCopyKey: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (totalPeers > 1) {
                    stringResource(R.string.peer_header, index)
                } else {
                    stringResource(R.string.detail_section_peers)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            DetailRow(
                label = stringResource(R.string.label_endpoint),
                value = telemetry?.endpoint?.ifBlank { peer.endpoint } ?: peer.endpoint.ifBlank { "—" },
                monospace = true,
            )
            DetailRow(
                label = stringResource(R.string.label_allowed_ips),
                value = peer.allowedIps.joinToString(", ").ifBlank { "—" },
                monospace = true,
            )
            DetailRow(
                label = stringResource(R.string.label_public_key),
                value = Formatters.shortenKey(peer.publicKey),
                monospace = true,
                onCopy = onCopyKey,
            )
            if (telemetry != null) {
                HorizontalDivider()
                val handshakeText = Formatters.formatHandshakeAge(telemetry.latestHandshake)
                    .ifBlank { stringResource(R.string.label_never) }
                DetailRow(
                    label = stringResource(R.string.label_latest_handshake),
                    value = "$handshakeText · ${telemetry.session}",
                )
                DetailRow(
                    label = stringResource(R.string.label_transfer),
                    value = "↓ ${Formatters.formatBytes(telemetry.transferRx)}  ↑ ${Formatters.formatBytes(telemetry.transferTx)}",
                    monospace = true,
                )
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    onCopy: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = if (monospace) {
                    MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                } else {
                    MaterialTheme.typography.bodyMedium
                },
            )
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.cd_copy))
            }
        }
    }
}
