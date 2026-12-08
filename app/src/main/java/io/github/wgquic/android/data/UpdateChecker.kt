package io.github.wgquic.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkDownloadUrl: String?,
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val latestTag: String) : UpdateCheckResult
    data object NoRelease : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object UpdateChecker {

    const val REPO_URL = "https://github.com/BiDuang/wg-quic-android"
    const val UPSTREAM_URL = "https://github.com/RC-CHN/wg-quic"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/BiDuang/wg-quic-android/releases/latest"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class GitHubAsset(
        val name: String = "",
        @SerialName("browser_download_url") val downloadUrl: String = "",
    )

    @Serializable
    private data class GitHubRelease(
        @SerialName("tag_name") val tagName: String = "",
        val name: String = "",
        val body: String = "",
        @SerialName("html_url") val htmlUrl: String = "",
        val assets: List<GitHubAsset> = emptyList(),
    )

    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "wg-quic-android/$currentVersion")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult.NoRelease
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = json.decodeFromString<GitHubRelease>(body)
            val tag = release.tagName.trim()
            if (tag.isEmpty()) {
                return@withContext UpdateCheckResult.NoRelease
            }

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
            } ?: release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true)
            }

            if (isNewerVersion(currentVersion, tag)) {
                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        tagName = tag,
                        title = release.name.ifBlank { tag },
                        notes = release.body.trim(),
                        pageUrl = release.htmlUrl.ifBlank { "$REPO_URL/releases/tag/$tag" },
                        apkDownloadUrl = apkAsset?.downloadUrl?.takeIf { it.isNotBlank() },
                    )
                )
            } else {
                UpdateCheckResult.UpToDate(tag)
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t.message ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Compares version strings like "0.4.6-android.1" (or "0.4.6-android.1-debug") against "v0.4.7-android.1".
     */
    internal fun isNewerVersion(current: String, candidate: String): Boolean {
        val cur = parseVersionTuple(current)
        val cand = parseVersionTuple(candidate)
        for (i in 0 until maxOf(cur.size, cand.size)) {
            val a = cur.getOrElse(i) { 0 }
            val b = cand.getOrElse(i) { 0 }
            if (b != a) return b > a
        }
        return false
    }

    private fun parseVersionTuple(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removeSuffix("-debug")
        val match = Regex("""^(\d+)\.(\d+)\.(\d+)(?:[^\d]+(\d+))?""").find(cleaned)
        if (match != null) {
            return listOf(
                match.groupValues[1].toIntOrNull() ?: 0,
                match.groupValues[2].toIntOrNull() ?: 0,
                match.groupValues[3].toIntOrNull() ?: 0,
                match.groupValues[4].toIntOrNull() ?: 0,
            )
        }
        return Regex("""\d+""").findAll(cleaned).mapNotNull { it.value.toIntOrNull() }.toList()
    }
}
