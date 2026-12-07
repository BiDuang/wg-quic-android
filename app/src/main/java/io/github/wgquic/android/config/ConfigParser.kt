package io.github.wgquic.android.config

import io.github.wgquic.android.model.InterfaceConfig
import io.github.wgquic.android.model.PeerConfig
import io.github.wgquic.android.model.TransportConfig
import io.github.wgquic.android.model.TunnelConfig

class ConfigParseException(message: String) : IllegalArgumentException(message)

object ConfigParser {

    fun parse(rawText: String): TunnelConfig {
        var iface = InterfaceConfig()
        var transport = TransportConfig()
        val peers = mutableListOf<PeerConfig>()
        var section: String? = null
        var currentPeerIndex = -1

        val lines = rawText.lines()
        lines.forEachIndexed { index, rawLine ->
            val lineNo = index + 1
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachIndexed

            if (line.startsWith("# wg-quic:")) {
                val directive = line.removePrefix("# wg-quic:").trim()
                val eq = directive.indexOf('=')
                if (eq <= 0) {
                    throw ConfigParseException("Line $lineNo: invalid wg-quic directive")
                }
                val key = directive.substring(0, eq).trim()
                val value = directive.substring(eq + 1).trim()
                if (value.isEmpty()) {
                    throw ConfigParseException("Line $lineNo: empty wg-quic directive '$key'")
                }
                when (key) {
                    "carrier" -> {
                        if (value != "quic") throw ConfigParseException("Line $lineNo: unsupported carrier '$value'")
                        transport = transport.copy(carrier = value)
                    }
                    "congestion" -> {
                        if (value !in setOf("auto", "model", "reno", "cubic")) {
                            throw ConfigParseException("Line $lineNo: unsupported congestion '$value'")
                        }
                        transport = transport.copy(congestion = value)
                    }
                    "fec" -> {
                        if (value !in setOf("auto", "off")) {
                            throw ConfigParseException("Line $lineNo: unsupported fec '$value'")
                        }
                        transport = transport.copy(fec = value)
                    }
                    "fec-data-shards" -> {
                        val n = value.toIntOrNull()
                        if (n == null || n !in 1..32) {
                            throw ConfigParseException("Line $lineNo: fec-data-shards must be 1..32")
                        }
                        transport = transport.copy(fecDataShards = n)
                    }
                    "fec-interleave" -> {
                        val n = value.toIntOrNull()
                        if (n == null || n !in 1..4) {
                            throw ConfigParseException("Line $lineNo: fec-interleave must be 1..4")
                        }
                        transport = transport.copy(fecInterleave = n)
                    }
                    "obfs" -> {
                        if (value !in setOf("salamander", "none")) {
                            throw ConfigParseException("Line $lineNo: unsupported obfs '$value'")
                        }
                        transport = transport.copy(obfs = value)
                    }
                    "peer.fec-latency" -> {
                        if (currentPeerIndex < 0) {
                            throw ConfigParseException("Line $lineNo: peer.fec-latency must be inside [Peer]")
                        }
                        if (value !in setOf("latency", "balanced", "throughput")) {
                            throw ConfigParseException("Line $lineNo: unsupported peer.fec-latency '$value'")
                        }
                        peers[currentPeerIndex] = peers[currentPeerIndex].copy(fecPolicy = value)
                    }
                    else -> throw ConfigParseException("Line $lineNo: unknown wg-quic directive '$key'")
                }
                return@forEachIndexed
            }

            if (line.startsWith("#") || line.startsWith(";")) {
                return@forEachIndexed
            }

            if (line.startsWith("[") && line.endsWith("]")) {
                when (line.substring(1, line.length - 1).trim().lowercase()) {
                    "interface" -> {
                        section = "interface"
                        currentPeerIndex = -1
                    }
                    "peer" -> {
                        section = "peer"
                        peers.add(PeerConfig(allowedIps = emptyList(), persistentKeepalive = null))
                        currentPeerIndex = peers.lastIndex
                    }
                    else -> throw ConfigParseException("Line $lineNo: unknown section '$line'")
                }
                return@forEachIndexed
            }

            val eq = line.indexOf('=')
            if (eq <= 0) {
                throw ConfigParseException("Line $lineNo: expected key = value")
            }
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim()

            when (section) {
                "interface" -> {
                    when (key.lowercase()) {
                        "privatekey" -> iface = iface.copy(privateKey = value)
                        "address" -> iface = iface.copy(addresses = iface.addresses + splitCsv(value))
                        "listenport" -> {
                            val port = value.toIntOrNull()
                            if (port == null || port !in 0..65535) {
                                throw ConfigParseException("Line $lineNo: invalid ListenPort")
                            }
                            iface = iface.copy(listenPort = port)
                        }
                        "dns" -> iface = iface.copy(dns = iface.dns + splitCsv(value))
                        "mtu" -> {
                            val mtu = value.toIntOrNull()
                            if (mtu == null || mtu !in 576..65535) {
                                throw ConfigParseException("Line $lineNo: MTU must be 576..65535")
                            }
                            iface = iface.copy(mtu = mtu)
                        }
                        "fwmark" -> {
                            val mark = parseUnsignedMark(value)
                                ?: throw ConfigParseException("Line $lineNo: invalid FwMark")
                            iface = iface.copy(fwMark = mark)
                        }
                        "table", "preup", "postup", "predown", "postdown", "saveconfig" -> {
                            // Accepted for desktop/router .conf portability; Android VpnService manages routing.
                        }
                        else -> throw ConfigParseException("Line $lineNo: unknown Interface key '$key'")
                    }
                }
                "peer" -> {
                    if (currentPeerIndex < 0) {
                        throw ConfigParseException("Line $lineNo: peer setting outside [Peer]")
                    }
                    val peer = peers[currentPeerIndex]
                    peers[currentPeerIndex] = when (key.lowercase()) {
                        "publickey" -> peer.copy(publicKey = value)
                        "presharedkey" -> peer.copy(presharedKey = value)
                        "allowedips" -> peer.copy(allowedIps = peer.allowedIps + splitCsv(value))
                        "endpoint" -> peer.copy(endpoint = value)
                        "persistentkeepalive" -> {
                            if (value.equals("off", ignoreCase = true)) {
                                peer.copy(persistentKeepalive = 0)
                            } else {
                                val ka = value.toIntOrNull()
                                if (ka == null || ka !in 0..65535) {
                                    throw ConfigParseException("Line $lineNo: invalid PersistentKeepalive")
                                }
                                peer.copy(persistentKeepalive = ka)
                            }
                        }
                        else -> throw ConfigParseException("Line $lineNo: unknown Peer key '$key'")
                    }
                }
                else -> throw ConfigParseException("Line $lineNo: setting appears before a section")
            }
        }

        val config = TunnelConfig(iface = iface, peers = peers, transport = transport)
        ConfigValidator.validate(config)?.let { throw ConfigParseException(it) }
        return config
    }

    fun serialize(config: TunnelConfig): String {
        val sb = StringBuilder()

        // Emit wg-quic transport directives when non-default or explicitly configured.
        val t = config.transport
        if (t.carrier.isNotBlank() && t.carrier != "quic") {
            sb.appendLine("# wg-quic: carrier = ${t.carrier}")
        }
        if (t.congestion.isNotBlank() && t.congestion != "auto") {
            sb.appendLine("# wg-quic: congestion = ${t.congestion}")
        }
        if (t.fec.isNotBlank() && t.fec != "auto") {
            sb.appendLine("# wg-quic: fec = ${t.fec}")
        }
        if (t.fecDataShards != null) {
            sb.appendLine("# wg-quic: fec-data-shards = ${t.fecDataShards}")
        }
        if (t.fecInterleave != null) {
            sb.appendLine("# wg-quic: fec-interleave = ${t.fecInterleave}")
        }
        if (t.obfs.isNotBlank() && t.obfs != "salamander") {
            sb.appendLine("# wg-quic: obfs = ${t.obfs}")
        }

        sb.appendLine("[Interface]")
        if (config.iface.privateKey.isNotBlank()) {
            sb.appendLine("PrivateKey = ${config.iface.privateKey.trim()}")
        }
        if (config.iface.addresses.isNotEmpty()) {
            sb.appendLine("Address = ${config.iface.addresses.joinToString(", ")}")
        }
        config.iface.listenPort?.takeIf { it > 0 }?.let {
            sb.appendLine("ListenPort = $it")
        }
        if (config.iface.dns.isNotEmpty()) {
            sb.appendLine("DNS = ${config.iface.dns.joinToString(", ")}")
        }
        config.iface.mtu?.takeIf { it in 576..65535 }?.let {
            sb.appendLine("MTU = $it")
        }
        config.iface.fwMark?.takeIf { it > 0 }?.let {
            sb.appendLine("FwMark = $it")
        }

        for (peer in config.peers) {
            sb.appendLine()
            sb.appendLine("[Peer]")
            if (peer.fecPolicy.isNotBlank() && peer.fecPolicy != "balanced") {
                sb.appendLine("# wg-quic: peer.fec-latency = ${peer.fecPolicy}")
            }
            if (peer.publicKey.isNotBlank()) {
                sb.appendLine("PublicKey = ${peer.publicKey.trim()}")
            }
            if (peer.presharedKey.isNotBlank()) {
                sb.appendLine("PresharedKey = ${peer.presharedKey.trim()}")
            }
            if (peer.allowedIps.isNotEmpty()) {
                sb.appendLine("AllowedIPs = ${peer.allowedIps.joinToString(", ")}")
            }
            if (peer.endpoint.isNotBlank()) {
                sb.appendLine("Endpoint = ${peer.endpoint.trim()}")
            }
            peer.persistentKeepalive?.takeIf { it > 0 }?.let {
                sb.appendLine("PersistentKeepalive = $it")
            }
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun splitCsv(value: String): List<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun parseUnsignedMark(value: String): Long? {
        return try {
            if (value.startsWith("0x", ignoreCase = true)) {
                value.substring(2).toLong(16)
            } else {
                value.toLong(10)
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
