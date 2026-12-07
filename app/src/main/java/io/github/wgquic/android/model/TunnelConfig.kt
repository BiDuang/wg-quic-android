package io.github.wgquic.android.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class InterfaceConfig(
    val privateKey: String = "",
    val addresses: List<String> = emptyList(),
    val listenPort: Int? = null,
    val dns: List<String> = emptyList(),
    val mtu: Int? = null,
    val fwMark: Long? = null,
)

@Serializable
data class PeerConfig(
    val id: String = UUID.randomUUID().toString(),
    val publicKey: String = "",
    val presharedKey: String = "",
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val endpoint: String = "",
    val persistentKeepalive: Int? = 25,
    val fecPolicy: String = "balanced", // latency | balanced | throughput
)

@Serializable
data class TransportConfig(
    val carrier: String = "quic",
    val congestion: String = "auto", // auto | model | reno | cubic
    val fec: String = "auto",        // auto | off
    val obfs: String = "salamander", // salamander | none
    val fecDataShards: Int? = null,  // 1..32
    val fecInterleave: Int? = null,  // 1..4
)

@Serializable
data class TunnelConfig(
    val iface: InterfaceConfig = InterfaceConfig(),
    val peers: List<PeerConfig> = listOf(PeerConfig()),
    val transport: TransportConfig = TransportConfig(),
) {
    fun effectiveMtu(): Int = iface.mtu?.takeIf { it in 576..65535 } ?: DEFAULT_MTU

    companion object {
        const val DEFAULT_MTU = 1280
    }
}

@Serializable
enum class SplitTunnelMode {
    ALL,
    EXCLUDE,
    INCLUDE,
}

@Serializable
data class SplitTunnelConfig(
    val mode: SplitTunnelMode = SplitTunnelMode.ALL,
    val packages: Set<String> = emptySet(),
)

@Serializable
data class SavedTunnel(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val config: TunnelConfig,
    val splitTunnel: SplitTunnelConfig = SplitTunnelConfig(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)
