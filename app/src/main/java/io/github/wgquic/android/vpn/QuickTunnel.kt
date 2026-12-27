package io.github.wgquic.android.vpn

// Never silently choose a different gateway from a list of profiles.
internal fun selectQuickTunnel(lastId: String?, ids: List<String>): String? =
    lastId?.takeIf { it in ids } ?: ids.singleOrNull()
