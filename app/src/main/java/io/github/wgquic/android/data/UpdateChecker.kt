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
    private const val LATEST_RELEASE_WEB = "$REPO_URL/releases/latest"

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
        // 1. Try GitHub API first to get release notes and exact asset URL.
        val apiResult = fetchViaApi(currentVersion)
        if (apiResult !is ApiOutcome.Fallback) {
            return@withContext when (apiResult) {
                is ApiOutcome.Done -> apiResult.result
                is ApiOutcome.Fallback -> error("unreachable")
            }
        }

        // 2. Fallback to GitHub web redirect (/releases/latest -> /releases/tag/<tag>),
        // which is immune to unauthenticated GitHub API 403/429 rate limits on shared IPs.
        fetchViaWebRedirect(currentVersion, apiResult.reason)
    }

    private sealed interface ApiOutcome {
        data class Done(val result: UpdateCheckResult) : ApiOutcome
        data class Fallback(val reason: String) : ApiOutcome
    }

    private fun fetchViaApi(currentVersion: String): ApiOutcome {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "wg-quic-android/$currentVersion")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return ApiOutcome.Done(UpdateCheckResult.NoRelease)
            }
            if (code == HttpURLConnection.HTTP_FORBIDDEN || code == 429 || code !in 200..299) {
                return ApiOutcome.Fallback("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = json.decodeFromString<GitHubRelease>(body)
            val tag = release.tagName.trim()
            if (tag.isEmpty()) {
                return ApiOutcome.Done(UpdateCheckResult.NoRelease)
            }

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
            } ?: release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true)
            }

            if (isNewerVersion(currentVersion, tag)) {
                ApiOutcome.Done(
                    UpdateCheckResult.UpdateAvailable(
                        ReleaseInfo(
                            tagName = tag,
                            title = release.name.ifBlank { tag },
                            notes = release.body.trim(),
                            pageUrl = release.htmlUrl.ifBlank { "$REPO_URL/releases/tag/$tag" },
                            apkDownloadUrl = apkAsset?.downloadUrl?.takeIf { it.isNotBlank() },
                        )
                    )
                )
            } else {
                ApiOutcome.Done(UpdateCheckResult.UpToDate(tag))
            }
        } catch (t: Throwable) {
            ApiOutcome.Fallback(t.message ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchViaWebRedirect(currentVersion: String, apiReason: String): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LATEST_RELEASE_WEB).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "wg-quic-android/$currentVersion")
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location").orEmpty()
            val tag = extractTagFromRedirectLocation(location)
                ?: return if (code in 200..399 && location.endsWith("/releases")) {
                    UpdateCheckResult.NoRelease
                } else {
                    UpdateCheckResult.Error(apiReason)
                }

            if (isNewerVersion(currentVersion, tag)) {
                val pageUrl = "$REPO_URL/releases/tag/$tag"
                val candidateApk = "$REPO_URL/releases/download/$tag/wg-quic-android-$tag-universal.apk"
                val verifiedApk = if (isUrlReachable(candidateApk, currentVersion)) candidateApk else null
                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        tagName = tag,
                        title = tag,
                        notes = "",
                        pageUrl = pageUrl,
                        apkDownloadUrl = verifiedApk,
                    )
                )
            } else {
                UpdateCheckResult.UpToDate(tag)
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t.message ?: apiReason)
        } finally {
            conn?.disconnect()
        }
    }

    private fun isUrlReachable(url: String, currentVersion: String): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("User-Agent", "wg-quic-android/$currentVersion")
            }
            conn.responseCode in 200..399
        } catch (_: Throwable) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    internal fun extractTagFromRedirectLocation(location: String): String? {
        val marker = "/releases/tag/"
        val idx = location.indexOf(marker)
        if (idx < 0) return null
        val tail = location.substring(idx + marker.length)
            .substringBefore('?')
            .substringBefore('#')
            .trim('/')
        return tail.takeIf { it.isNotEmpty() }
    }

    /**
     * Compares version strings like "0.4.6-android.1" (or "0.4.6-android.1-debug") against "v0.4.7".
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
