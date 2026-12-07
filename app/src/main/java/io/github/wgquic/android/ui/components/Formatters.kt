package io.github.wgquic.android.ui.components

import java.util.Locale

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIdx = 0
        while (value >= 1024.0 && unitIdx < units.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        return if (unitIdx == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.2f %s", value, units[unitIdx])
        }
    }

    fun formatRate(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

    fun formatRttUs(rttUs: Long): String {
        if (rttUs <= 0L) return "—"
        val ms = rttUs / 1000.0
        return String.format(Locale.US, "%.1f ms", ms)
    }

    fun formatLossPpm(ppm: Long): String {
        if (ppm <= 0L) return "0.00%"
        val pct = ppm / 10_000.0
        return String.format(Locale.US, "%.2f%%", pct)
    }

    fun formatHandshakeAge(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return ""
        val nowSec = System.currentTimeMillis() / 1000L
        val delta = (nowSec - epochSeconds).coerceAtLeast(0L)
        return when {
            delta < 60L -> "${delta}s"
            delta < 3600L -> "${delta / 60}m ${delta % 60}s"
            else -> "${delta / 3600}h ${(delta % 3600) / 60}m"
        }
    }

    fun shortenKey(key: String): String {
        val trimmed = key.trim()
        if (trimmed.length <= 16) return trimmed
        return "${trimmed.take(8)}…${trimmed.takeLast(6)}"
    }
}
