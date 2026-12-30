package com.example.data

import android.content.Context
import com.example.model.ChangelogRelease
import com.example.model.ChangelogSyncSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Loads the release changelog instantly from local cache or bundled `assets/release_notes.md`,
 * then syncs full Markdown notes + exact GitHub release dates via quota-free endpoints:
 * - `RELEASE_NOTES.md` via China mirror chain (`githubproxy.cc` -> `ghfast.top` -> `gh-proxy.com` -> raw)
 * - `releases.atom` directly from GitHub (zero REST API rate limit)
 */
class ChangelogRepository(
    private val context: Context
) {
    companion object {
        private const val BUNDLED_ASSET_NAME = "release_notes.md"
        private const val CACHE_FILE_NAME = "changelog_timeline_cache.json"
        private const val MAX_RELEASES_HTML_PAGES = 6
        private const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 30L * 60L * 1000L

        private val RAW_CHANGELOG_URL =
            "https://raw.githubusercontent.com/${AppUpdateManager.GITHUB_REPO_SLUG}/main/RELEASE_NOTES.md"
        private val RELEASES_LIST_API_URL =
            "https://api.github.com/repos/${AppUpdateManager.GITHUB_REPO_SLUG}/releases?per_page=100"
        private val RELEASES_ATOM_URL =
            "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/releases.atom"
        private val RELEASES_PAGE_BASE_URL =
            "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/releases"
        private val TAGS_PAGE_URL =
            "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/tags"

        private val RAW_MIRROR_CANDIDATES = listOf(
            "https://githubproxy.cc/$RAW_CHANGELOG_URL",
            "https://ghfast.top/$RAW_CHANGELOG_URL",
            "https://gh-proxy.com/$RAW_CHANGELOG_URL",
            RAW_CHANGELOG_URL
        )

        private val GITHUB_PROXY_PREFIXES = listOf(
            "https://githubproxy.cc/",
            "https://ghfast.top/",
            "https://gh-proxy.com/"
        )
    }

    @Volatile
    private var cachedApiEtag: String? = null

    @Volatile
    private var cachedApiEntries: List<ChangelogParser.AtomReleaseEntry> = emptyList()

    @Volatile
    private var apiRateLimitedUntilMs: Long = 0L

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    data class LoadedSnapshot(
        val releases: List<ChangelogRelease>,
        val source: ChangelogSyncSource,
        val syncedAtMs: Long?
    )

    suspend fun loadInitialSnapshot(): LoadedSnapshot = withContext(Dispatchers.IO) {
        val bundled = readBundledMarkdown()
        val cached = readCacheFile()
        when {
            cached != null && cached.releases.isNotEmpty() -> {
                val merged = ChangelogParser.mergeChangelogSources(
                    markdownReleases = cached.releases,
                    atomEntries = emptyList()
                )
                // Also ensure any newer version baked into the current APK binary is never hidden by an older cache
                val bundledEntries = ChangelogParser.parseReleaseNotesMarkdown(bundled, isFromRemote = false)
                val combined = if (bundledEntries.isNotEmpty()) {
                    mergeKeepingRicherDates(primary = bundledEntries, fallback = merged)
                } else {
                    merged
                }
                LoadedSnapshot(
                    releases = combined,
                    source = cached.source,
                    syncedAtMs = cached.syncedAtMs
                )
            }
            else -> {
                val parsed = ChangelogParser.parseReleaseNotesMarkdown(bundled, isFromRemote = false)
                LoadedSnapshot(
                    releases = parsed,
                    source = ChangelogSyncSource.BUNDLED,
                    syncedAtMs = null
                )
            }
        }
    }

    suspend fun syncFromGitHub(): Result<LoadedSnapshot> = withContext(Dispatchers.IO) {
        try {
            val previousCached = readCacheFile()?.releases.orEmpty()
            val bundledEntries = ChangelogParser.parseReleaseNotesMarkdown(readBundledMarkdown(), isFromRemote = false)

            val (remoteMarkdown, timelineEntries) = coroutineScope {
                val mdDeferred = async { fetchRemoteReleaseNotesMarkdown() }
                val timelineDeferred = async {
                    fetchAllReleaseTimelineEntries(
                        expectedVersions = bundledEntries.map { ChangelogParser.normalizeVersion(it.versionName) }.toSet()
                    )
                }
                mdDeferred.await() to timelineDeferred.await()
            }

            val remoteMdEntries = remoteMarkdown?.let {
                ChangelogParser.parseReleaseNotesMarkdown(it, isFromRemote = true)
            }.orEmpty()

            if (remoteMdEntries.isEmpty() && timelineEntries.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("暂时无法连接 GitHub 获取时间线，已展示本地版本记录"))
            }

            val baseMdEntries = if (remoteMdEntries.isNotEmpty()) {
                remoteMdEntries
            } else {
                bundledEntries
            }

            val mergedRemote = ChangelogParser.mergeChangelogSources(
                markdownReleases = baseMdEntries,
                atomEntries = timelineEntries
            )

            // Preserve any previously synced dates when a partial refresh misses an endpoint
            val merged = if (previousCached.isNotEmpty()) {
                mergeKeepingRicherDates(primary = mergedRemote, fallback = previousCached)
            } else {
                mergedRemote
            }

            val now = System.currentTimeMillis()
            saveCacheFile(merged, now)

            Result.success(
                LoadedSnapshot(
                    releases = merged,
                    source = ChangelogSyncSource.GITHUB,
                    syncedAtMs = now
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun mergeKeepingRicherDates(
        primary: List<ChangelogRelease>,
        fallback: List<ChangelogRelease>
    ): List<ChangelogRelease> {
        val fallbackMap = fallback.associateBy { ChangelogParser.normalizeVersion(it.versionName) }
        val map = LinkedHashMap<String, ChangelogRelease>()
        for (p in primary) {
            val key = ChangelogParser.normalizeVersion(p.versionName)
            val fb = fallbackMap[key]
            map[key] = if (fb != null) {
                p.copy(
                    dateLabel = p.dateLabel.ifBlank { fb.dateLabel },
                    publishedAtMs = if (p.publishedAtMs > 0L) p.publishedAtMs else fb.publishedAtMs,
                    isFromRemote = p.isFromRemote || fb.isFromRemote
                )
            } else {
                p
            }
        }
        for (fb in fallback) {
            val key = ChangelogParser.normalizeVersion(fb.versionName)
            if (key !in map) {
                map[key] = fb
            }
        }
        return map.values.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    private fun fetchRemoteReleaseNotesMarkdown(): String? {
        for (url in RAW_MIRROR_CANDIDATES) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "YouxinOrders-Android")
                .build()
            val text = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.contains("## v", ignoreCase = true) && !body.trimStart().startsWith("<!DOCTYPE", ignoreCase = true)) {
                        body
                    } else {
                        null
                    }
                }
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    /**
     * Collects publish dates for ALL GitHub releases (not limited to the 10-entry Atom feed):
     * 1. REST `releases?per_page=100` with ETag/304 zero-quota caching + rate-limit cooldown
     * 2. Fallback / supplement: `releases.atom` + paginated HTML `/releases?page=1..6` + `/tags`
     */
    private fun fetchAllReleaseTimelineEntries(
        expectedVersions: Set<String>
    ): List<ChangelogParser.AtomReleaseEntry> {
        val apiEntries = fetchReleasesApiTimeline()
        var combined = apiEntries

        val hasMissingDates = { entries: List<ChangelogParser.AtomReleaseEntry> ->
            val datedVersions = entries
                .filter { it.dateLabel.isNotBlank() }
                .map { ChangelogParser.normalizeVersion(it.versionName) }
                .toSet()
            expectedVersions.isNotEmpty() && expectedVersions.any { it !in datedVersions }
        }

        if (combined.isEmpty() || hasMissingDates(combined)) {
            val atomEntries = fetchReleasesAtomXml()
                ?.let(ChangelogParser::parseReleasesAtomTimeline)
                .orEmpty()
            combined = ChangelogParser.mergeTimelineEntries(combined, atomEntries)
        }

        if (combined.isEmpty() || hasMissingDates(combined)) {
            val htmlEntries = fetchPaginatedReleasesHtmlTimeline(expectedVersions)
            combined = ChangelogParser.mergeTimelineEntries(combined, htmlEntries)
        }

        if (combined.isEmpty() || hasMissingDates(combined)) {
            val tagEntries = fetchGithubPageWithFallback(TAGS_PAGE_URL)
                ?.let(ChangelogParser::parseReleasesHtmlTimeline)
                .orEmpty()
            combined = ChangelogParser.mergeTimelineEntries(combined, tagEntries)
        }

        return combined
    }

    private fun fetchReleasesApiTimeline(): List<ChangelogParser.AtomReleaseEntry> {
        val now = System.currentTimeMillis()
        if (now < apiRateLimitedUntilMs) {
            return cachedApiEntries
        }
        val reqBuilder = Request.Builder()
            .url(RELEASES_LIST_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "YouxinOrders-Android")
        cachedApiEtag?.takeIf { it.isNotBlank() }?.let { etag ->
            reqBuilder.header("If-None-Match", etag)
        }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    304 -> cachedApiEntries
                    403, 429 -> {
                        val remaining = resp.header("X-RateLimit-Remaining")?.toIntOrNull()
                        val resetSec = resp.header("X-RateLimit-Reset")?.toLongOrNull()
                        if (resp.code == 429 || remaining == 0) {
                            apiRateLimitedUntilMs = if (resetSec != null && resetSec > 0L) {
                                resetSec * 1000L + 5_000L
                            } else {
                                now + DEFAULT_RATE_LIMIT_COOLDOWN_MS
                            }
                        }
                        cachedApiEntries
                    }
                    in 200..299 -> {
                        val body = resp.body?.string().orEmpty()
                        val parsed = ChangelogParser.parseReleasesJsonTimeline(body)
                        if (parsed.isNotEmpty()) {
                            resp.header("ETag")?.takeIf { it.isNotBlank() }?.let {
                                cachedApiEtag = it
                            }
                            cachedApiEntries = parsed
                            apiRateLimitedUntilMs = 0L
                        }
                        parsed
                    }
                    else -> emptyList()
                }
            }
        }.getOrDefault(cachedApiEntries)
    }

    private fun fetchPaginatedReleasesHtmlTimeline(
        expectedVersions: Set<String>
    ): List<ChangelogParser.AtomReleaseEntry> {
        val collected = mutableListOf<ChangelogParser.AtomReleaseEntry>()
        val seenVersions = mutableSetOf<String>()
        for (page in 1..MAX_RELEASES_HTML_PAGES) {
            val pageUrl = if (page == 1) RELEASES_PAGE_BASE_URL else "$RELEASES_PAGE_BASE_URL?page=$page"
            val html = fetchGithubPageWithFallback(pageUrl) ?: break
            val parsed = ChangelogParser.parseReleasesHtmlTimeline(html)
            if (parsed.isEmpty()) break
            var addedNew = 0
            for (entry in parsed) {
                val key = ChangelogParser.normalizeVersion(entry.versionName)
                if (seenVersions.add(key)) {
                    collected += entry
                    addedNew++
                }
            }
            if (addedNew == 0) break
            if (expectedVersions.isNotEmpty() && expectedVersions.all { it in seenVersions }) break
            if (!ChangelogParser.hasNextReleasesPage(html, page)) break
        }
        return collected
    }

    private fun fetchReleasesAtomXml(): String? {
        val candidates = listOf(RELEASES_ATOM_URL) + GITHUB_PROXY_PREFIXES.map { "$it$RELEASES_ATOM_URL" }
        for (url in candidates) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/atom+xml, application/xml, text/xml")
                .header("User-Agent", "YouxinOrders-Android")
                .build()
            val xml = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.contains("<entry", ignoreCase = true)) body else null
                }
            }.getOrNull()
            if (!xml.isNullOrBlank()) return xml
        }
        return null
    }

    private fun fetchGithubPageWithFallback(targetUrl: String): String? {
        val candidates = listOf(targetUrl) + GITHUB_PROXY_PREFIXES.map { "$it$targetUrl" }
        for (url in candidates) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("User-Agent", "YouxinOrders-Android")
                .build()
            val html = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.contains("/releases/tag/", ignoreCase = true)) body else null
                }
            }.getOrNull()
            if (!html.isNullOrBlank()) return html
        }
        return null
    }

    private fun readBundledMarkdown(): String {
        return runCatching {
            context.assets.open(BUNDLED_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
    }

    private fun readCacheFile(): LoadedSnapshot? {
        val file = File(context.filesDir, CACHE_FILE_NAME)
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val syncedAtMs = root.optLong("syncedAtMs", 0L).takeIf { it > 0L }
            val arr = root.optJSONArray("releases") ?: return null
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val tag = obj.optString("tagName", "").trim()
                    val body = obj.optString("markdownBody", "")
                    if (tag.isBlank() || body.isBlank()) continue
                    add(
                        ChangelogRelease(
                            tagName = tag,
                            versionName = obj.optString("versionName", ChangelogParser.normalizeVersion(tag)),
                            dateLabel = obj.optString("dateLabel", ""),
                            publishedAtMs = obj.optLong("publishedAtMs", 0L),
                            markdownBody = body,
                            blocks = ChangelogParser.parseMarkdownBlocks(body),
                            htmlUrl = obj.optString("htmlUrl", ""),
                            isFromRemote = obj.optBoolean("isFromRemote", true)
                        )
                    )
                }
            }
            LoadedSnapshot(
                releases = list,
                source = ChangelogSyncSource.CACHE,
                syncedAtMs = syncedAtMs
            )
        }.getOrNull()
    }

    private fun saveCacheFile(releases: List<ChangelogRelease>, syncedAtMs: Long) {
        runCatching {
            val arr = JSONArray()
            for (r in releases) {
                arr.put(
                    JSONObject().apply {
                        put("tagName", r.tagName)
                        put("versionName", r.versionName)
                        put("dateLabel", r.dateLabel)
                        put("publishedAtMs", r.publishedAtMs)
                        put("markdownBody", r.markdownBody)
                        put("htmlUrl", r.htmlUrl)
                        put("isFromRemote", r.isFromRemote)
                    }
                )
            }
            val root = JSONObject().apply {
                put("syncedAtMs", syncedAtMs)
                put("releases", arr)
            }
            val target = File(context.filesDir, CACHE_FILE_NAME)
            val tmp = File(context.filesDir, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
