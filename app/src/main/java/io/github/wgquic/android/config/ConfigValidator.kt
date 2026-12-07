package io.github.wgquic.android.config

import io.github.wgquic.android.model.TunnelConfig
import java.net.InetAddress
import java.util.Base64

object ConfigValidator {

    fun validate(config: TunnelConfig): String? {
        if (!isValidKey(config.iface.privateKey)) {
            return "Interface PrivateKey must be a valid 32-byte base64 WireGuard key"
        }
        if (config.iface.addresses.isEmpty()) {
            return "Interface Address is required (e.g. 10.203.0.2/32)"
        }
        for (addr in config.iface.addresses) {
            if (!isValidCidr(addr)) {
                return "Invalid Interface Address CIDR: $addr"
            }
        }
        config.iface.mtu?.let { mtu ->
            if (mtu !in 576..65535) return "MTU must be between 576 and 65535"
        }
        if (config.peers.isEmpty()) {
            return "At least one [Peer] is required"
        }
        val seenKeys = mutableSetOf<String>()
        config.peers.forEachIndexed { idx, peer ->
            val label = "Peer #${idx + 1}"
            if (!isValidKey(peer.publicKey)) {
                return "$label PublicKey must be a valid 32-byte base64 key"
            }
            if (!seenKeys.add(peer.publicKey.trim())) {
                return "$label PublicKey is duplicated"
            }
            if (peer.presharedKey.isNotBlank() && !isValidKey(peer.presharedKey)) {
                return "$label PresharedKey must be a valid 32-byte base64 key"
            }
            for (cidr in peer.allowedIps) {
                if (!isValidCidr(cidr)) {
                    return "$label invalid AllowedIPs CIDR: $cidr"
                }
            }
            if (peer.endpoint.isNotBlank() && parseHostPort(peer.endpoint) == null) {
                return "$label invalid Endpoint (expected host:port): ${peer.endpoint}"
            }
        }
        return null
    }

    fun isValidKey(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val decoded = Base64.getDecoder().decode(trimmed)
            decoded.size == 32
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun isValidCidr(value: String): Boolean {
        val parts = value.trim().split('/')
        if (parts.size != 2) return false
        val ipPart = parts[0]
        val prefix = parts[1].toIntOrNull() ?: return false
        return try {
            val addr = parseNumericIp(ipPart) ?: return false
            val maxPrefix = if (addr.address.size == 16) 128 else 32
            prefix in 0..maxPrefix
        } catch (_: Exception) {
            false
        }
    }

    fun parseCidr(value: String): Pair<InetAddress, Int>? {
        val parts = value.trim().split('/')
        if (parts.size != 2) return null
        val prefix = parts[1].toIntOrNull() ?: return null
        val addr = parseNumericIp(parts[0]) ?: return null
        val maxPrefix = if (addr.address.size == 16) 128 else 32
        if (prefix !in 0..maxPrefix) return null
        return addr to prefix
    }

    fun parseHostPort(endpoint: String): Pair<String, Int>? {
        val trimmed = endpoint.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val host: String
        val portStr: String
        if (trimmed.startsWith("[")) {
            val closeBracket = trimmed.indexOf(']')
            if (closeBracket <= 1 || closeBracket + 1 >= trimmed.length || trimmed[closeBracket + 1] != ':') {
                return null
            }
            host = trimmed.substring(1, closeBracket)
            portStr = trimmed.substring(closeBracket + 2)
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon <= 0 || colon >= trimmed.length - 1) return null
            host = trimmed.substring(0, colon)
            if (host.contains(':')) return null // Unbracketed IPv6
            portStr = trimmed.substring(colon + 1)
        }
        val port = portStr.toIntOrNull() ?: return null
        if (port !in 1..65535 || host.isEmpty()) return null
        return host to port
    }

    fun isNumericIp(host: String): Boolean = parseNumericIp(host) != null

    fun parseNumericIp(ip: String): InetAddress? {
        val s = ip.trim()
        if (s.isEmpty()) return null
        // Guard against DNS lookup by verifying numeric IPv4 or IPv6 syntax before InetAddress.getByName.
        val isIpv4 = IPV4_REGEX.matches(s)
        val isIpv6 = s.contains(':') && s.all { it in "0123456789abcdefABCDEF:." }
        if (!isIpv4 && !isIpv6) return null
        return try {
            InetAddress.getByName(s)
        } catch (_: Exception) {
            null
        }
    }

    fun formatEndpoint(host: String, port: Int): String =
        if (host.contains(':') && !host.startsWith("[")) "[$host]:$port" else "$host:$port"

    private val IPV4_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")
}
