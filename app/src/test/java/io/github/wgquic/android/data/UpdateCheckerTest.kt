package io.github.wgquic.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun comparesUpstreamAndAndroidRevisions() {
        assertTrue(UpdateChecker.isNewerVersion("0.4.6-android.1", "v0.4.7"))
        assertTrue(UpdateChecker.isNewerVersion("0.4.6-android.1", "v0.4.7-android.1"))
        assertTrue(UpdateChecker.isNewerVersion("0.4.6-android.1-debug", "v0.4.6-android.2"))
        assertTrue(UpdateChecker.isNewerVersion("0.4.7", "v0.4.7-android.1"))
        assertTrue(UpdateChecker.isNewerVersion("0.4.6-android.2", "v1.0.0-android.1"))
        assertFalse(UpdateChecker.isNewerVersion("0.4.6-android.1", "v0.4.6-android.1"))
        assertFalse(UpdateChecker.isNewerVersion("0.4.6-android.1-debug", "v0.4.6-android.1"))
        assertFalse(UpdateChecker.isNewerVersion("0.4.7-android.1", "v0.4.6-android.9"))
    }

    @Test
    fun extractsTagFromLatestRedirect() {
        assertEquals(
            "v0.4.7",
            UpdateChecker.extractTagFromRedirectLocation("https://github.com/BiDuang/wg-quic-android/releases/tag/v0.4.7"),
        )
        assertNull(
            UpdateChecker.extractTagFromRedirectLocation("https://github.com/BiDuang/wg-quic-android/releases"),
        )
    }
}
