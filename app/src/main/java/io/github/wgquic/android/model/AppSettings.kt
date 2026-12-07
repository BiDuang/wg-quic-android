package io.github.wgquic.android.model

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class AppLanguage(val localeTag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    SIMPLIFIED_CHINESE("zh-CN"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val autoReconnectOnNetworkChange: Boolean = true,
    val restoreOnBoot: Boolean = false,
    val disableTunOffload: Boolean = false,
    val verboseLogging: Boolean = false,
    val lastActiveTunnelId: String? = null,
)
