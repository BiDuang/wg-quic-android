package io.github.wgquic.android.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigParserTest {

    @Test
    fun roundTripWithWgQuicDirectives() {
        val sample = """
            # wg-quic: congestion = cubic
            # wg-quic: fec = auto
            # wg-quic: fec-data-shards = 16
            # wg-quic: fec-interleave = 2
            # wg-quic: obfs = salamander
            [Interface]
            PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
            Address = 10.203.0.2/32
            DNS = 1.1.1.1, 223.5.5.5
            MTU = 1280

            [Peer]
            # wg-quic: peer.fec-latency = latency
            PublicKey = BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=
            AllowedIPs = 192.168.1.0/24, 10.203.0.1/32
            Endpoint = home.example.com:51820
            PersistentKeepalive = 25
        """.trimIndent()

        val parsed = ConfigParser.parse(sample)
        assertEquals("cubic", parsed.transport.congestion)
        assertEquals("auto", parsed.transport.fec)
        assertEquals(16, parsed.transport.fecDataShards)
        assertEquals(2, parsed.transport.fecInterleave)
        assertEquals("salamander", parsed.transport.obfs)
        assertEquals(1, parsed.peers.size)
        assertEquals("latency", parsed.peers[0].fecPolicy)
        assertEquals("home.example.com:51820", parsed.peers[0].endpoint)
        assertEquals(25, parsed.peers[0].persistentKeepalive)

        val serialized = ConfigParser.serialize(parsed)
        assertTrue(serialized.contains("# wg-quic: congestion = cubic"))
        assertTrue(serialized.contains("# wg-quic: peer.fec-latency = latency"))
        val reparsed = ConfigParser.parse(serialized)
        assertEquals(parsed.transport, reparsed.transport)
        assertEquals(parsed.iface, reparsed.iface)
    }
}
