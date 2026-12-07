package io.github.wgquic.android.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Runtime status returned by wg-quic core control.Status JSON.
 * Field names match internal/control/control.go and internal/telemetry/stats.go.
 */
@Serializable
data class CoreStatus(
    @SerialName("public_key") val publicKey: String = "",
    @SerialName("observation_id") val observationId: String = "",
    @SerialName("interface") val interfaceName: String = "",
    @SerialName("state") val state: String = "down",
    @SerialName("listen_port") val listenPort: Int = 0,
    @SerialName("carrier") val carrier: String = "quic",
    @SerialName("fec_mode") val fecMode: String = "auto",
    @SerialName("obfs_mode") val obfsMode: String = "salamander",
    @SerialName("addresses") val addresses: List<String> = emptyList(),
    @SerialName("peers") val peers: List<PeerTelemetry> = emptyList(),
    @SerialName("stats") val stats: CoreStats = CoreStats(),
)

@Serializable
data class PeerTelemetry(
    @SerialName("public_key") val publicKey: String = "",
    @SerialName("endpoint") val endpoint: String = "",
    @SerialName("selected_endpoint") val selectedEndpoint: String = "",
    @SerialName("generation") val generation: Long = 0L,
    @SerialName("authenticated_endpoint_generation") val authenticatedGeneration: Long = 0L,
    @SerialName("authenticated_endpoint") val authenticatedEndpoint: String = "",
    @SerialName("session") val session: String = "idle",
    @SerialName("latest_handshake") val latestHandshake: Long = 0L,
    @SerialName("last_rx") val lastRx: Long = 0L,
    @SerialName("last_tx") val lastTx: Long = 0L,
    @SerialName("last_activity") val lastActivity: Long = 0L,
    @SerialName("last_activity_direction") val lastDirection: String = "",
    @SerialName("reconnect_attempts") val reconnectAttempts: Long = 0L,
    @SerialName("reconnect_failures") val reconnectFailures: Long = 0L,
    @SerialName("transfer_rx") val transferRx: Long = 0L,
    @SerialName("transfer_tx") val transferTx: Long = 0L,
    @SerialName("fec_policy") val fecPolicy: String = "balanced",
)

@Serializable
data class CoreStats(
    @SerialName("wg_tx_packets") val wgTxPackets: Long = 0L,
    @SerialName("wg_tx_bytes") val wgTxBytes: Long = 0L,
    @SerialName("wg_rx_packets") val wgRxPackets: Long = 0L,
    @SerialName("wg_rx_bytes") val wgRxBytes: Long = 0L,
    @SerialName("wire_tx_packets") val wireTxPackets: Long = 0L,
    @SerialName("wire_tx_bytes") val wireTxBytes: Long = 0L,
    @SerialName("wire_rx_packets") val wireRxPackets: Long = 0L,
    @SerialName("wire_rx_bytes") val wireRxBytes: Long = 0L,
    @SerialName("queue_drops") val queueDrops: Long = 0L,
    @SerialName("fec_data_tx") val fecDataTx: Long = 0L,
    @SerialName("fec_parity_tx") val fecParityTx: Long = 0L,
    @SerialName("fec_raw_lost") val fecRawLost: Long = 0L,
    @SerialName("fec_recovered") val fecRecovered: Long = 0L,
    @SerialName("fec_unrecovered") val fecUnrecovered: Long = 0L,
    @SerialName("fec_current_parity_shards") val fecCurrentParityShards: Long = 0L,
    @SerialName("fec_loss_estimate_ppm") val fecLossEstimatePpm: Long = 0L,
    @SerialName("active_sessions") val activeSessions: Long = 0L,
    @SerialName("quic_min_rtt_us") val quicMinRttUs: Long = 0L,
    @SerialName("quic_smoothed_rtt_us") val quicSmoothedRttUs: Long = 0L,
    @SerialName("quic_latest_rtt_us") val quicLatestRttUs: Long = 0L,
    @SerialName("quic_congestion_window_bytes") val quicCwndBytes: Long = 0L,
    @SerialName("quic_bandwidth_estimate_bps") val quicBandwidthBps: Long = 0L,
    @SerialName("quic_packets_acked") val quicPacketsAcked: Long = 0L,
    @SerialName("quic_packets_lost") val quicPacketsLost: Long = 0L,
    @SerialName("quic_datagram_rcv_queue_drops") val quicDatagramRcvQueueDrops: Long = 0L,
)

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR,
}

data class TunnelRuntimeSnapshot(
    val state: ConnectionState = ConnectionState.DISCONNECTED,
    val activeTunnelId: String? = null,
    val activeTunnelName: String? = null,
    val status: CoreStatus? = null,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val connectedSinceMillis: Long = 0L,
    val errorMessage: String? = null,
)
