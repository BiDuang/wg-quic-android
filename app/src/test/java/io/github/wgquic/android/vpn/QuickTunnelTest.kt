package io.github.wgquic.android.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickTunnelTest {
    @Test fun selectsLastRatherThanFirst() {
        assertEquals("home", selectQuickTunnel("home", listOf("a", "home")))
    }

    @Test fun handlesMissingOrDeletedProfiles() {
        assertNull(selectQuickTunnel(null, emptyList()))
        assertNull(selectQuickTunnel("gone", listOf("a", "b")))
        assertEquals("home", selectQuickTunnel(null, listOf("home")))
        assertEquals("home", selectQuickTunnel("gone", listOf("home")))
    }
}
