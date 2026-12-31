package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.model.GitHubReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AppUpdateManager(
    private val context: Context,
    baseClient: OkHttpClient? = null
) {
    companion object {
        const val GITHUB_OWNER = "pdcHelloWorld"
        const val GITHUB_REPO = "jixin"
        const val GITHUB_REPO_SLUG = "$GITHUB_OWNER/$GITHUB_REPO"
        const val GITHUB_RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private const val RELEASES_LIST_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=15"
        private const val RELEASES_ATOM_URL =
            "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases.atom"
        private const val LATEST_RELEASE_WEB_URL =
            "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

        private const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 30L * 60L * 1000L

        private val SAFE_FILE_NAME_REGEX = Regex("""[^A-Za-z0-9._-]""")
        private val TAG_IN_URL_REGEX = Regex("""/releases/tag/([^"'<>\s?#]+)""")
        private val BETA_KEYWORD_REGEX = Regex("""(?i)(^|[^a-z])beta([^a-z]|$)""")
        private val PRERELEASE_TOKEN_REGEX = Regex("""[A-Za-z]+|\d+""")
        private val ENTRY_REGEX = Regex(
            """<entry\b[^>]*>(.*?)</entry>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val TITLE_TAG_REGEX = Regex(
            """<title\b[^>]*>(.*?)</title>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val UPDATED_TAG_REGEX = Regex(
            """<updated\b[^>]*>(.*?)</updated>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val CONTENT_TAG_REGEX = Regex(
            """<content\b[^>]*>(.*?)</content>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val HTML_ENTITY_REGEX = Regex("""&(amp|lt|gt|quot|nbsp|#39);""")
        private val HTML_BLOCK_BREAK_REGEX = Regex("""(?i)<\s*(br\s*/?|/p|/div|/li|/h[1-6])\s*>""")
        private val HTML_LIST_ITEM_REGEX = Regex("""(?i)<\s*li\b[^>]*>""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")

        private val CHINA_MIRROR_PREFIXES = listOf(
            "https://githubproxy.cc/",
            "https://ghfast.top/",
            "https://gh-proxy.com/"
        )

        /**
         * Returns true if a release is marked as a beta/prerelease via GitHub's prerelease flag
         * or mentions "beta" in its tag/title (case-insensitive).
         */
        fun isBetaRelease(
            tagName: String,
            releaseName: String = "",
            prereleaseFlag: Boolean = false
        ): Boolean {
            if (prereleaseFlag) return true
            return BETA_KEYWORD_REGEX.containsMatchIn(tagName) ||
                BETA_KEYWORD_REGEX.containsMatchIn(releaseName)
        }

        /**
         * Compares two semantic-like version strings including prerelease beta suffixes
         * (e.g. "1.4.3-beta.1" > "1.4.2", "1.4.2" > "1.4.2-beta.1", "1.4.2-beta.10" > "1.4.2-beta.2").
         * Returns > 0 if [remoteVersion] is newer than [localVersion].
         */
        fun compareVersions(remoteVersion: String, localVersion: String): Int {
            val remoteParts = parseVersionParts(remoteVersion)
            val localParts = parseVersionParts(localVersion)
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }
            val remotePre = extractPrerelease(remoteVersion)
            val localPre = extractPrerelease(localVersion)
            if (remotePre.isEmpty() && localPre.isEmpty()) return 0
            if (remotePre.isEmpty()) return 1 // Stable > prerelease of same base version
            if (localPre.isEmpty()) return -1 // Prerelease < stable of same base version
            return comparePrereleaseIdentifiers(remotePre, localPre)
        }

        private fun parseVersionParts(raw: String): List<Int> {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            return cleaned.split('.')
                .map { segment ->
                    segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                }
                .ifEmpty { listOf(0) }
        }

        private fun extractPrerelease(raw: String): String {
            val withoutMeta = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('+')
            val dashIdx = withoutMeta.indexOf('-')
            if (dashIdx >= 0) {
                return withoutMeta.substring(dashIdx + 1).lowercase(Locale.US)
            }
            // Also support tags like "1.4.3beta1" without a hyphen
            val match = BETA_KEYWORD_REGEX.find(withoutMeta) ?: return ""
            val betaIdx = withoutMeta.indexOf("beta", startIndex = match.range.first, ignoreCase = true)
            if (betaIdx < 0) return ""
            return withoutMeta.substring(betaIdx).lowercase(Locale.US)
        }

        private fun comparePrereleaseIdentifiers(remote: String, local: String): Int {
            val rTokens = PRERELEASE_TOKEN_REGEX.findAll(remote).map { it.value }.toList()
            val lTokens = PRERELEASE_TOKEN_REGEX.findAll(local).map { it.value }.toList()
            val maxLen = maxOf(rTokens.size, lTokens.size)
            for (i in 0 until maxLen) {
                val r = rTokens.getOrNull(i) ?: return -1
                val l = lTokens.getOrNull(i) ?: return 1
                val rNum = r.toIntOrNull()
                val lNum = l.toIntOrNull()
                val cmp = when {
                    rNum != null && lNum != null -> rNum.compareTo(lNum)
                    rNum != null -> -1
                    lNum != null -> 1
                    else -> r.compareTo(l)
                }
                if (cmp != 0) return cmp
            }
            return 0
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.CHINA, "%.0f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.CHINA, "%.2f MB", mb)
        }

        /**
         * Detects mirror error/rate-limit pages that return HTTP 200 with HTML/text/JSON instead of an APK.
         */
        internal fun isSuspiciousNonApkContentType(contentType: String?): Boolean {
            val mime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
            if (mime.isBlank()) return false
            return mime.startsWith("text/html") ||
                mime.startsWith("text/plain") ||
                mime.startsWith("application/json") ||
                mime.startsWith("application/xml") ||
                mime.startsWith("text/xml")
        }

        /**
         * Verifies ZIP/APK local file header magic bytes (`PK\x03\x04`).
         */
        internal fun isValidApkHeader(bytes: ByteArray, length: Int): Boolean {
            return length >= 4 &&
                bytes[0] == 0x50.toByte() &&
                bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() &&
                bytes[3] == 0x04.toByte()
        }

        /**
         * Extracts the release tag (e.g. `v1.3.1`) from a GitHub `/releases/latest` redirect URL.
         */
        internal fun extractReleaseTagFromLocation(locationOrUrl: String?): String? {
            if (locationOrUrl.isNullOrBlank()) return null
            val raw = TAG_IN_URL_REGEX.find(locationOrUrl)?.groupValues?.getOrNull(1)?.trim()
                ?: return null
            val decoded = runCatching {
                java.net.URLDecoder.decode(raw, "UTF-8")
            }.getOrDefault(raw).trim()
            return decoded.takeIf { it.isNotBlank() }
        }

        /**
         * Builds release metadata matching the deterministic CI asset name `youxin-orders-<tag>.apk`
         * used when checking updates via quota-free web/Atom endpoints.
         */
        internal fun buildReleaseInfoFromTag(
            tagName: String,
            releaseName: String = tagName,
            body: String = "",
            publishedAt: String = "",
            prereleaseFlag: Boolean = false
        ): GitHubReleaseInfo {
            val cleanTag = tagName.trim()
            val cleanName = releaseName.trim().ifBlank { cleanTag }
            val versionName = cleanTag.removePrefix("v").removePrefix("V").ifBlank { "0.0.0" }
            val apkName = "youxin-orders-$cleanTag.apk"
            val htmlUrl = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/tag/$cleanTag"
            val downloadUrl =
                "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$cleanTag/$apkName"
            return GitHubReleaseInfo(
                tagName = cleanTag.ifBlank { "v$versionName" },
                versionName = versionName,
                releaseName = cleanName,
                body = body.trim(),
                htmlUrl = htmlUrl,
                publishedAt = publishedAt.trim(),
                apkName = apkName,
                apkDownloadUrl = downloadUrl,
                apkSizeBytes = 0L,
                isBeta = isBetaRelease(cleanTag, cleanName, prereleaseFlag)
            )
        }

        private fun unescapeHtmlEntities(input: String): String {
            return HTML_ENTITY_REGEX.replace(input) { match ->
                when (match.groupValues[1]) {
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "nbsp" -> " "
                    "#39" -> "'"
                    "amp" -> "&"
                    else -> match.value
                }
            }
        }

        private fun htmlContentToPlainText(rawHtml: String): String {
            if (rawHtml.isBlank()) return ""
            val decoded = unescapeHtmlEntities(rawHtml)
            val structured = decoded
                .replace(HTML_LIST_ITEM_REGEX, "• ")
                .replace(HTML_BLOCK_BREAK_REGEX, "\n")
                .replace(HTML_TAG_REGEX, "")
            return unescapeHtmlEntities(structured)
                .lines()
                .map { it.trimEnd() }
                .joinToString("\n")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()
        }

        /**
         * Parses all release entries from GitHub's public `releases.atom` feed (zero REST API quota).
         */
        internal fun parseReleasesAtomEntries(xml: String): List<GitHubReleaseInfo> {
            if (xml.isBlank()) return emptyList()
            val results = ArrayList<GitHubReleaseInfo>()
            ENTRY_REGEX.findAll(xml).forEach { match ->
                val entry = match.groupValues.getOrNull(1) ?: return@forEach
                val tagName = extractReleaseTagFromLocation(entry) ?: return@forEach
                val rawTitle = TITLE_TAG_REGEX.find(entry)?.groupValues?.getOrNull(1).orEmpty()
                val title = unescapeHtmlEntities(rawTitle).trim().ifBlank { tagName }
                val updatedAt = UPDATED_TAG_REGEX.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val rawContent = CONTENT_TAG_REGEX.find(entry)?.groupValues?.getOrNull(1).orEmpty()
                val body = htmlContentToPlainText(rawContent)
                results.add(
                    buildReleaseInfoFromTag(
                        tagName = tagName,
                        releaseName = title,
                        body = body,
                        publishedAt = updatedAt
                    )
                )
            }
            return results
        }

        /**
         * Parses the newest release entry from GitHub's public `releases.atom` feed (zero REST API quota).
         */
        internal fun parseReleasesAtomXml(xml: String): GitHubReleaseInfo? =
            parseReleasesAtomEntries(xml).firstOrNull()

        internal fun selectBestCandidate(
            releases: List<GitHubReleaseInfo>,
            includeBeta: Boolean
        ): GitHubReleaseInfo? {
            val filtered = if (includeBeta) releases else releases.filterNot { it.isBeta }
            return filtered.maxWithOrNull { a, b -> compareVersions(a.versionName, b.versionName) }
        }
    }

    // Keep GitHub HTTPS TLS sockets in a dedicated lightweight pool so OrderApiClient evictions
    // never close or contend with update-check/APK download connections (while sharing Dispatcher).
    private val updateConnectionPool = ConnectionPool(2, 30, TimeUnit.SECONDS)

    @Volatile
    private var cachedLatestEtag: String? = null

    @Volatile
    private var cachedLatestReleaseInfo: GitHubReleaseInfo? = null

    @Volatile
    private var apiRateLimitedUntilMs: Long = 0L

    private val apiClient: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectionPool(updateConnectionPool)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val noRedirectApiClient: OkHttpClient = apiClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val downloadClient: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectionPool(updateConnectionPool)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        // Clear any inherited overall callTimeout so large APK downloads never time out mid-stream
        .callTimeout(0, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    sealed interface CheckOutcome {
        data class UpdateAvailable(val release: GitHubReleaseInfo) : CheckOutcome
        data class AlreadyLatest(val latestTag: String) : CheckOutcome
        data class NoReleasesYet(val message: String) : CheckOutcome
    }

    enum class InstallLaunchStatus {
        LAUNCHED,
        NEEDS_UNKNOWN_SOURCES_PERMISSION,
        FILE_MISSING,
        FAILED
    }

    private suspend fun <T> executeCancellableApiCall(
        request: Request,
        client: OkHttpClient = apiClient,
        parser: (response: Response, body: String) -> T
    ): T = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val parsed = response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        parser(resp, body)
                    }
                    if (cont.isActive) cont.resume(parsed)
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resumeWithException(t)
                }
            }
        })
    }

    suspend fun checkLatestRelease(
        currentVersionName: String,
        includeBeta: Boolean = false
    ): Result<CheckOutcome> =
        withContext(Dispatchers.IO) {
            try {
                val release = fetchLatestReleaseInfo(includeBeta = includeBeta)
                    ?: return@withContext Result.success(
                        CheckOutcome.NoReleasesYet(
                            if (includeBeta) {
                                "GitHub 仓库尚未发布可安装的 APK 版本包"
                            } else {
                                "GitHub 仓库尚未发布正式版 APK（可在上方开启「检查 Beta 版更新」）"
                            }
                        )
                    )

                val outcome = if (compareVersions(release.versionName, currentVersionName) > 0) {
                    CheckOutcome.UpdateAvailable(release)
                } else {
                    CheckOutcome.AlreadyLatest(release.tagName.ifBlank { "v${release.versionName}" })
                }
                Result.success(outcome)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    private sealed interface ApiFetchResult {
        data class Found(val release: GitHubReleaseInfo) : ApiFetchResult
        data object NoReleases : ApiFetchResult
        data object RateLimited : ApiFetchResult
        data class Failed(val error: Throwable) : ApiFetchResult
    }

    private suspend fun fetchLatestReleaseInfo(includeBeta: Boolean): GitHubReleaseInfo? {
        var sawRateLimit = false
        var lastError: Throwable? = null

        // Tier 1: GitHub REST API with ETag (304 Not Modified costs 0 quota) when not cooling down
        if (System.currentTimeMillis() >= apiRateLimitedUntilMs) {
            when (val apiResult = fetchLatestReleaseViaApi(includeBeta = includeBeta)) {
                is ApiFetchResult.Found -> return apiResult.release
                ApiFetchResult.NoReleases -> return null
                ApiFetchResult.RateLimited -> sawRateLimit = true
                is ApiFetchResult.Failed -> lastError = apiResult.error
            }
        } else {
            sawRateLimit = true
        }

        // Tier 2: GitHub public releases.atom feed (zero REST API quota, includes release notes)
        when (val atomResult = fetchLatestReleaseViaAtom(includeBeta = includeBeta)) {
            is ApiFetchResult.Found -> return atomResult.release
            ApiFetchResult.NoReleases -> return null
            ApiFetchResult.RateLimited -> sawRateLimit = true
            is ApiFetchResult.Failed -> lastError = atomResult.error
        }

        // Tier 3: GitHub web /releases/latest 302 redirect (zero REST API quota, stable-only)
        when (val redirectResult = fetchLatestReleaseViaRedirect(includeBeta = includeBeta)) {
            is ApiFetchResult.Found -> return redirectResult.release
            ApiFetchResult.NoReleases -> return null
            ApiFetchResult.RateLimited -> sawRateLimit = true
            is ApiFetchResult.Failed -> lastError = redirectResult.error
        }

        if (sawRateLimit) {
            throw IOException("GitHub 接口访问频次受限，且备用线路暂不可用，请稍后再试")
        }
        throw lastError ?: IOException("检查更新失败，请检查网络连接后重试")
    }

    private fun recordRateLimitCooldown(response: Response) {
        val resetEpochSeconds = response.header("X-RateLimit-Reset")?.trim()?.toLongOrNull()
        val now = System.currentTimeMillis()
        apiRateLimitedUntilMs = if (resetEpochSeconds != null && resetEpochSeconds * 1000L > now) {
            // Cap wait at 60 minutes to prevent bogus clock headers disabling REST API indefinitely
            minOf(resetEpochSeconds * 1000L + 5_000L, now + 60L * 60L * 1000L)
        } else {
            now + DEFAULT_RATE_LIMIT_COOLDOWN_MS
        }
    }

    private suspend fun fetchLatestReleaseViaApi(includeBeta: Boolean): ApiFetchResult {
        return try {
            // When checking stable-only, try /releases/latest first (ETag 304 saves quota)
            if (!includeBeta) {
                val reqBuilder = Request.Builder()
                    .url(LATEST_RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "YouxinOrders-Android")
                val etag = cachedLatestEtag
                val cachedRelease = cachedLatestReleaseInfo
                if (!etag.isNullOrBlank() && cachedRelease != null) {
                    reqBuilder.header("If-None-Match", etag)
                }

                val latestOutcome = executeCancellableApiCall(reqBuilder.build()) { resp, text ->
                    when {
                        resp.code == 304 && cachedRelease != null -> {
                            if (!cachedRelease.isBeta) ApiFetchResult.Found(cachedRelease) else ApiFetchResult.NoReleases
                        }
                        resp.isSuccessful -> {
                            val parsed = if (text.isNotBlank()) parseReleaseJson(JSONObject(text)) else null
                            if (parsed != null) {
                                cachedLatestEtag = resp.header("ETag")?.trim()?.takeIf { it.isNotBlank() }
                                cachedLatestReleaseInfo = parsed
                                if (!parsed.isBeta) ApiFetchResult.Found(parsed) else ApiFetchResult.NoReleases
                            } else {
                                ApiFetchResult.NoReleases
                            }
                        }
                        resp.code == 403 || resp.code == 429 -> {
                            recordRateLimitCooldown(resp)
                            ApiFetchResult.RateLimited
                        }
                        resp.code == 404 -> ApiFetchResult.NoReleases
                        else -> ApiFetchResult.Failed(IOException("检查更新失败 (HTTP ${resp.code})"))
                    }
                }

                if (latestOutcome !is ApiFetchResult.NoReleases) {
                    return latestOutcome
                }
            }

            // Query releases list: covers beta prereleases when includeBeta=true,
            // and skips any release labeled beta when includeBeta=false.
            val listReq = Request.Builder()
                .url(RELEASES_LIST_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "YouxinOrders-Android")
                .build()

            executeCancellableApiCall(listReq) { resp, text ->
                when {
                    resp.code == 403 || resp.code == 429 -> {
                        recordRateLimitCooldown(resp)
                        ApiFetchResult.RateLimited
                    }
                    resp.code == 404 -> ApiFetchResult.NoReleases
                    !resp.isSuccessful -> ApiFetchResult.Failed(IOException("读取 GitHub 发布列表失败 (HTTP ${resp.code})"))
                    text.isBlank() -> ApiFetchResult.NoReleases
                    else -> {
                        val array = JSONArray(text)
                        val candidates = ArrayList<GitHubReleaseInfo>()
                        for (i in 0 until array.length()) {
                            val obj = array.optJSONObject(i) ?: continue
                            if (obj.optBoolean("draft", false)) continue
                            val parsed = parseReleaseJson(obj) ?: continue
                            candidates.add(parsed)
                        }
                        val best = selectBestCandidate(candidates, includeBeta = includeBeta)
                        if (best != null) ApiFetchResult.Found(best) else ApiFetchResult.NoReleases
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ApiFetchResult.Failed(t)
        }
    }

    private suspend fun fetchLatestReleaseViaAtom(includeBeta: Boolean): ApiFetchResult {
        return try {
            val req = Request.Builder()
                .url(RELEASES_ATOM_URL)
                .header("Accept", "application/atom+xml, application/xml, text/xml")
                .header("User-Agent", "YouxinOrders-Android")
                .build()

            executeCancellableApiCall(req) { resp, text ->
                when {
                    resp.code == 403 || resp.code == 429 -> ApiFetchResult.RateLimited
                    resp.code == 404 -> ApiFetchResult.NoReleases
                    !resp.isSuccessful -> ApiFetchResult.Failed(IOException("读取发布订阅失败 (HTTP ${resp.code})"))
                    else -> {
                        val entries = parseReleasesAtomEntries(text)
                        val best = selectBestCandidate(entries, includeBeta = includeBeta)
                        if (best != null) ApiFetchResult.Found(best) else ApiFetchResult.NoReleases
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ApiFetchResult.Failed(t)
        }
    }

    private suspend fun fetchLatestReleaseViaRedirect(includeBeta: Boolean): ApiFetchResult {
        return try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_WEB_URL)
                .header("User-Agent", "YouxinOrders-Android")
                .build()

            executeCancellableApiCall(req, client = noRedirectApiClient) { resp, _ ->
                when {
                    resp.code in listOf(301, 302, 303, 307, 308) -> {
                        val location = resp.header("Location")
                        val tag = extractReleaseTagFromLocation(location)
                        if (tag != null) {
                            val info = buildReleaseInfoFromTag(tagName = tag)
                            if (!includeBeta && info.isBeta) {
                                ApiFetchResult.NoReleases
                            } else {
                                ApiFetchResult.Found(info)
                            }
                        } else {
                            ApiFetchResult.NoReleases
                        }
                    }
                    resp.code == 403 || resp.code == 429 -> ApiFetchResult.RateLimited
                    resp.code == 404 -> ApiFetchResult.NoReleases
                    else -> ApiFetchResult.Failed(IOException("跳转检测更新失败 (HTTP ${resp.code})"))
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ApiFetchResult.Failed(t)
        }
    }

    private fun parseReleaseJson(obj: JSONObject): GitHubReleaseInfo? {
        val tagName = obj.optString("tag_name", "").trim()
        val versionName = tagName.removePrefix("v").removePrefix("V").ifBlank { "0.0.0" }
        val releaseName = obj.optString("name", "").trim().ifBlank { tagName }
        val body = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", "").trim().ifBlank { GITHUB_RELEASES_PAGE_URL }
        val publishedAt = obj.optString("published_at", "").trim()
        val prereleaseFlag = obj.optBoolean("prerelease", false)

        val assets = obj.optJSONArray("assets") ?: JSONArray()
        var bestApk: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (bestApk == null) {
                bestApk = asset
            } else if (name.contains("release", ignoreCase = true) &&
                !bestApk.optString("name", "").contains("release", ignoreCase = true)
            ) {
                bestApk = asset
            }
        }
        val apkObj = bestApk ?: return null
        val downloadUrl = apkObj.optString("browser_download_url", "").trim()
        if (downloadUrl.isBlank()) return null

        return GitHubReleaseInfo(
            tagName = tagName.ifBlank { "v$versionName" },
            versionName = versionName,
            releaseName = releaseName,
            body = body,
            htmlUrl = htmlUrl,
            publishedAt = publishedAt,
            apkName = apkObj.optString("name", "update.apk").trim(),
            apkDownloadUrl = downloadUrl,
            apkSizeBytes = apkObj.optLong("size", 0L).coerceAtLeast(0L),
            isBeta = isBetaRelease(tagName, releaseName, prereleaseFlag)
        )
    }

    /**
     * Streams the APK into cache/updates/ with real-time progress callbacks.
     * Supports automatic mirror acceleration or direct GitHub fallback.
     */
    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        preferMirror: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float, viaMirror: Boolean) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up old APK files before downloading a fresh package
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name.endsWith(".apk", ignoreCase = true)) {
                runCatching { existing.delete() }
            }
        }

        val safeName = release.apkName
            .replace(SAFE_FILE_NAME_REGEX, "_")
            .ifBlank { "youxin_${release.versionName}.apk" }
        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.part")

        val candidates: List<Pair<String, Boolean>> = if (preferMirror) {
            CHINA_MIRROR_PREFIXES.map { "${it}${release.apkDownloadUrl}" to true } +
                (release.apkDownloadUrl to false)
        } else {
            listOf(release.apkDownloadUrl to false) +
                CHINA_MIRROR_PREFIXES.map { "${it}${release.apkDownloadUrl}" to true }
        }

        var lastError: Throwable? = null
        for ((url, viaMirror) in candidates) {
            coroutineContext.ensureActive()
            if (tempFile.exists()) runCatching { tempFile.delete() }
            try {
                streamDownloadSingle(
                    url = url,
                    expectedTotalBytes = release.apkSizeBytes,
                    tempFile = tempFile,
                    viaMirror = viaMirror,
                    onProgress = onProgress
                )
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                return@withContext Result.success(targetFile)
            } catch (ce: CancellationException) {
                runCatching { tempFile.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                lastError = t
            }
        }

        Result.failure(
            lastError ?: IOException("下载安装包失败，请检查网络连接后重试")
        )
    }

    private suspend fun streamDownloadSingle(
        url: String,
        expectedTotalBytes: Long,
        tempFile: File,
        viaMirror: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float, viaMirror: Boolean) -> Unit
    ) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "YouxinOrders-Android")
            .build()

        val call = downloadClient.newCall(req)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }

        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("下载失败 (HTTP ${resp.code})")
                }
                if (isSuspiciousNonApkContentType(resp.header("Content-Type"))) {
                    throw IOException("镜像返回非有效安装包内容，正在切换线路…")
                }
                val body = resp.body ?: throw IOException("下载响应体为空")
                val contentLength = body.contentLength()
                val totalBytes = when {
                    contentLength > 0L -> contentLength
                    expectedTotalBytes > 0L -> expectedTotalBytes
                    else -> -1L
                }

                onProgress(0L, totalBytes.coerceAtLeast(0L), 0f, viaMirror)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        val headerBuf = ByteArray(4)
                        var headerCollected = 0
                        var headerValidated = false
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (headerCollected < 4) {
                                val need = minOf(4 - headerCollected, read)
                                System.arraycopy(buffer, 0, headerBuf, headerCollected, need)
                                headerCollected += need
                                if (headerCollected == 4) {
                                    if (!isValidApkHeader(headerBuf, headerCollected)) {
                                        throw IOException("下载内容不是有效 APK 安装包，正在切换线路…")
                                    }
                                    headerValidated = true
                                }
                            }
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 100L) {
                                lastEmitMs = now
                                val frac = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                onProgress(downloaded, totalBytes.coerceAtLeast(0L), frac, viaMirror)
                            }
                        }
                        output.flush()
                        if (!headerValidated || downloaded <= 1024L) {
                            throw IOException("下载的安装包数据异常，请重试")
                        }
                        if (contentLength > 0L && downloaded != contentLength) {
                            throw IOException("安装包下载不完整，正在重试…")
                        }
                        val finalTotal = if (totalBytes > 0L) totalBytes else downloaded
                        onProgress(downloaded, finalTotal, 1f, viaMirror)
                    }
                }
            }
        } catch (e: IOException) {
            // If OkHttp aborted because the coroutine was cancelled, propagate CancellationException cleanly
            coroutineContext.ensureActive()
            throw e
        } finally {
            cancelHandle?.dispose()
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchApkInstaller(apkPath: String): InstallLaunchStatus {
        val file = File(apkPath)
        if (!file.exists() || file.length() <= 1024L) {
            return InstallLaunchStatus.FILE_MISSING
        }
        if (!canRequestPackageInstalls()) {
            return InstallLaunchStatus.NEEDS_UNKNOWN_SOURCES_PERMISSION
        }
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchStatus.LAUNCHED
        }.getOrElse {
            InstallLaunchStatus.FAILED
        }
    }
}
