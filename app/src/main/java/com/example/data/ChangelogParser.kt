package com.example.data

import com.example.model.ChangelogRelease
import com.example.model.MarkdownBlock
import org.json.JSONArray
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-JVM parser for:
 * 1. `RELEASE_NOTES.md` version sections (`## v1.3.2`)
 * 2. GitHub public `releases.atom` feed (all published releases + timestamps, zero REST API quota)
 * 3. Merging both sources cleanly into a sorted timeline
 * 4. Converting a release's Markdown body into lightweight [MarkdownBlock] items
 */
object ChangelogParser {

    private val VERSION_HEADER_REGEX = Regex("""^##\s+(v?\d+(?:\.\d+)*(?:[-+][A-Za-z0-9._-]+)?)(?:\s*[-·—]\s*(\d{4}[-/.]\d{1,2}[-/.]\d{1,2}))?.*$""", RegexOption.IGNORE_CASE)
    private val SUB_HEADING_REGEX = Regex("""^(#{3,6})\s+(.+)$""")
    private val BULLET_REGEX = Regex("""^(\s*)[-*+]\s+(.+)$""")
    private val ORDERED_REGEX = Regex("""^(\s*)\d+\.\s+(.+)$""")
    private val QUOTE_REGEX = Regex("""^>\s?(.*)$""")
    private val ENTRY_REGEX = Regex("""<entry\b[^>]*>(.*?)</entry>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val HTML_SECTION_REGEX = Regex("""<section\b[^>]*>(.*?)</section>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val TAG_IN_ENTRY_REGEX = Regex("""/releases/tag/([^"'<>\s?#]+)""")
    private val ISO_DATETIME_ATTR_REGEX = Regex("""datetime\s*=\s*["'](\d{4}-\d{2}-\d{2}(?:T[^"']+)?)["']""", RegexOption.IGNORE_CASE)
    private val UPDATED_REGEX = Regex("""<updated\b[^>]*>(.*?)</updated>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val TITLE_REGEX = Regex("""<title\b[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val CONTENT_REGEX = Regex("""<content\b[^>]*>(.*?)</content>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val HTML_ENTITY_REGEX = Regex("""&(amp|lt|gt|quot|nbsp|#39);""")
    private val HTML_BLOCK_BREAK_REGEX = Regex("""(?i)<\s*(br\s*/?|/p|/div|/li|/h[1-6])\s*>""")
    private val HTML_LIST_ITEM_REGEX = Regex("""(?i)<\s*li\b[^>]*>""")
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")

    data class AtomReleaseEntry(
        val tagName: String,
        val versionName: String,
        val title: String,
        val dateLabel: String,
        val publishedAtMs: Long,
        val markdownBody: String,
        val htmlUrl: String
    )

    fun normalizeTag(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("v", ignoreCase = true)) {
            "v" + trimmed.substring(1)
        } else {
            "v$trimmed"
        }
    }

    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").ifBlank { "0.0.0" }
    }

    /**
     * Parses a GitHub ISO-8601 timestamp (`2026-12-30T09:15:20Z` or with offset) into epoch ms
     * and formats the calendar date in Beijing Time (`Asia/Shanghai`).
     */
    fun parseIsoToBeijingDate(iso: String): Pair<Long, String> {
        val trimmed = iso.trim()
        if (trimmed.isBlank()) return 0L to ""
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                val parser = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    if (pattern.endsWith("'Z'")) {
                        timeZone = TimeZone.getTimeZone("UTC")
                    } else {
                        timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                    }
                }
                parser.parse(trimmed)
            }.getOrNull()
            if (parsed != null) {
                val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                }
                return parsed.time to dateFmt.format(parsed)
            }
        }
        val prefixDate = trimmed.take(10)
        return if (prefixDate.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
            0L to prefixDate
        } else {
            0L to ""
        }
    }

    /**
     * Splits a `RELEASE_NOTES.md` document into structured [ChangelogRelease] entries.
     */
    fun parseReleaseNotesMarkdown(
        markdown: String,
        isFromRemote: Boolean = false
    ): List<ChangelogRelease> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').lines()

        val sections = mutableListOf<ChangelogRelease>()
        var currentTag: String? = null
        var currentDate = ""
        val bodyLines = mutableListOf<String>()

        fun flushCurrent() {
            val tag = currentTag ?: return
            val body = bodyLines.joinToString("\n").trim()
            if (body.isNotBlank()) {
                val cleanTag = normalizeTag(tag)
                val version = normalizeVersion(cleanTag)
                sections += ChangelogRelease(
                    tagName = cleanTag,
                    versionName = version,
                    dateLabel = currentDate,
                    publishedAtMs = if (currentDate.isNotBlank()) parseIsoToBeijingDate(currentDate).first else 0L,
                    markdownBody = body,
                    blocks = parseMarkdownBlocks(body),
                    htmlUrl = "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/releases/tag/$cleanTag",
                    isFromRemote = isFromRemote
                )
            }
            currentTag = null
            currentDate = ""
            bodyLines.clear()
        }

        for (line in lines) {
            val headerMatch = VERSION_HEADER_REGEX.find(line.trim())
            if (headerMatch != null) {
                flushCurrent()
                currentTag = headerMatch.groupValues[1]
                currentDate = headerMatch.groupValues.getOrNull(2).orEmpty().replace('/', '-').replace('.', '-')
            } else if (currentTag != null) {
                bodyLines += line
            }
        }
        flushCurrent()

        return sections.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    /**
     * Parses ALL published entries from GitHub's `releases.atom` feed (zero REST API quota).
     */
    fun parseReleasesAtomTimeline(xml: String): List<AtomReleaseEntry> {
        if (xml.isBlank()) return emptyList()
        val result = mutableListOf<AtomReleaseEntry>()
        for (match in ENTRY_REGEX.findAll(xml)) {
            val entry = match.groupValues.getOrNull(1) ?: continue
            val rawTag = TAG_IN_ENTRY_REGEX.find(entry)?.groupValues?.getOrNull(1)?.trim() ?: continue
            val decodedTag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag).trim()
            val cleanTag = normalizeTag(decodedTag)
            if (cleanTag.isBlank()) continue
            val version = normalizeVersion(cleanTag)

            val rawUpdated = UPDATED_REGEX.find(entry)?.groupValues?.getOrNull(1).orEmpty().trim()
            val (publishedMs, dateLabel) = parseIsoToBeijingDate(rawUpdated)

            val rawTitle = TITLE_REGEX.find(entry)?.groupValues?.getOrNull(1).orEmpty()
            val title = unescapeHtml(rawTitle).trim().ifBlank { cleanTag }

            val rawContent = CONTENT_REGEX.find(entry)?.groupValues?.getOrNull(1).orEmpty()
            val mdBody = htmlToCleanMarkdown(rawContent)

            result += AtomReleaseEntry(
                tagName = cleanTag,
                versionName = version,
                title = title,
                dateLabel = dateLabel,
                publishedAtMs = publishedMs,
                markdownBody = mdBody,
                htmlUrl = "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/releases/tag/$cleanTag"
            )
        }
        return result.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    /**
     * Parses up to 100 releases from `api.github.com/repos/<slug>/releases?per_page=100`,
     * providing exact publish timestamps for every historical GitHub Release in one request.
     */
    fun parseReleasesJsonTimeline(json: String): List<AtomReleaseEntry> {
        if (json.isBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<AtomReleaseEntry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val rawTag = obj.optString("tag_name", "").trim()
            if (rawTag.isBlank()) continue
            val cleanTag = normalizeTag(rawTag)
            val version = normalizeVersion(cleanTag)
            val rawTimestamp = obj.optString("published_at", "")
                .ifBlank { obj.optString("created_at", "") }
                .trim()
            val (publishedMs, dateLabel) = parseIsoToBeijingDate(rawTimestamp)
            val title = obj.optString("name", "").trim().ifBlank { cleanTag }
            val body = obj.optString("body", "").trim()
            val htmlUrl = obj.optString("html_url", "").trim()
                .ifBlank { "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/releases/tag/$cleanTag" }
            result += AtomReleaseEntry(
                tagName = cleanTag,
                versionName = version,
                title = title,
                dateLabel = dateLabel,
                publishedAtMs = publishedMs,
                markdownBody = body,
                htmlUrl = htmlUrl
            )
        }
        return result.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    /**
     * Parses release/tag dates from GitHub's public HTML `/releases?page=N` or `/tags` pages
     * (zero REST API quota — covers releases older than the 10-entry `releases.atom` limit).
     */
    fun parseReleasesHtmlTimeline(html: String): List<AtomReleaseEntry> {
        if (html.isBlank()) return emptyList()
        val found = LinkedHashMap<String, AtomReleaseEntry>()

        fun recordEntry(rawTag: String, rawDatetime: String) {
            val decodedTag = runCatching { URLDecoder.decode(rawTag.trim(), "UTF-8") }
                .getOrDefault(rawTag.trim()).trim()
            if (decodedTag.isBlank()) return
            val cleanTag = normalizeTag(decodedTag)
            val version = normalizeVersion(cleanTag)
            val (publishedMs, dateLabel) = parseIsoToBeijingDate(rawDatetime)
            if (dateLabel.isBlank()) return
            val key = normalizeVersion(version)
            val existing = found[key]
            if (existing == null || (existing.publishedAtMs == 0L && publishedMs > 0L)) {
                found[key] = AtomReleaseEntry(
                    tagName = cleanTag,
                    versionName = version,
                    title = cleanTag,
                    dateLabel = dateLabel,
                    publishedAtMs = publishedMs,
                    markdownBody = existing?.markdownBody.orEmpty(),
                    htmlUrl = "https://github.com/${AppUpdateManager.GITHUB_REPO_SLUG}/releases/tag/$cleanTag"
                )
            }
        }

        // Strategy 1: <section>...</section> blocks on GitHub Releases HTML pages
        for (match in HTML_SECTION_REGEX.findAll(html)) {
            val section = match.groupValues.getOrNull(1) ?: continue
            val tag = TAG_IN_ENTRY_REGEX.find(section)?.groupValues?.getOrNull(1) ?: continue
            val dt = ISO_DATETIME_ATTR_REGEX.find(section)?.groupValues?.getOrNull(1) ?: continue
            recordEntry(tag, dt)
        }

        // Strategy 2: fallback for /tags page or altered layout — scan tag links & nearest datetime
        if (found.isEmpty()) {
            val matches = TAG_IN_ENTRY_REGEX.findAll(html).toList()
            for (i in matches.indices) {
                val m = matches[i]
                val rawTag = m.groupValues.getOrNull(1) ?: continue
                val searchStart = m.range.last + 1
                val nextTagStart = matches.getOrNull(i + 1)?.range?.first ?: html.length
                val searchEnd = minOf(nextTagStart, searchStart + 3500)
                if (searchStart >= searchEnd) continue
                val slice = html.substring(searchStart, searchEnd)
                val dt = ISO_DATETIME_ATTR_REGEX.find(slice)?.groupValues?.getOrNull(1) ?: continue
                recordEntry(rawTag, dt)
            }
        }

        return found.values.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    /**
     * Checks whether a GitHub HTML `/releases?page=N` response links to page `currentPage + 1`.
     */
    fun hasNextReleasesPage(html: String, currentPage: Int): Boolean {
        if (html.isBlank()) return false
        val nextPage = currentPage + 1
        return Regex("""/releases\?page=$nextPage\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(html) ||
            Regex("""<a\b[^>]*rel\s*=\s*["']next["'][^>]*\bpage=$nextPage\b""", RegexOption.IGNORE_CASE)
                .containsMatchIn(html)
    }

    /**
     * Merges multiple timeline entry lists (e.g. REST JSON + Atom + paginated HTML),
     * preserving the richest date and Markdown body per version.
     */
    fun mergeTimelineEntries(vararg lists: List<AtomReleaseEntry>): List<AtomReleaseEntry> {
        val merged = LinkedHashMap<String, AtomReleaseEntry>()
        for (list in lists) {
            for (entry in list) {
                val key = normalizeVersion(entry.versionName)
                val existing = merged[key]
                merged[key] = if (existing == null) {
                    entry
                } else {
                    existing.copy(
                        tagName = existing.tagName.ifBlank { entry.tagName },
                        title = existing.title.ifBlank { entry.title },
                        dateLabel = existing.dateLabel.ifBlank { entry.dateLabel },
                        publishedAtMs = if (existing.publishedAtMs > 0L) existing.publishedAtMs else entry.publishedAtMs,
                        markdownBody = existing.markdownBody.ifBlank { entry.markdownBody },
                        htmlUrl = existing.htmlUrl.ifBlank { entry.htmlUrl }
                    )
                }
            }
        }
        return merged.values.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    /**
     * Merges pure Markdown sections from `RELEASE_NOTES.md` with exact GitHub publish dates
     * (and any GitHub-only release entries) from `releases.atom`.
     */
    fun mergeChangelogSources(
        markdownReleases: List<ChangelogRelease>,
        atomEntries: List<AtomReleaseEntry>
    ): List<ChangelogRelease> {
        val atomByVersion = atomEntries.associateBy { normalizeVersion(it.versionName) }
        val merged = LinkedHashMap<String, ChangelogRelease>()

        for (md in markdownReleases) {
            val key = normalizeVersion(md.versionName)
            val atom = atomByVersion[key]
            merged[key] = if (atom != null) {
                md.copy(
                    tagName = atom.tagName.ifBlank { md.tagName },
                    dateLabel = atom.dateLabel.ifBlank { md.dateLabel },
                    publishedAtMs = if (atom.publishedAtMs > 0L) atom.publishedAtMs else md.publishedAtMs,
                    htmlUrl = atom.htmlUrl.ifBlank { md.htmlUrl },
                    isFromRemote = md.isFromRemote || atom.publishedAtMs > 0L
                )
            } else {
                md
            }
        }

        for (atom in atomEntries) {
            val key = normalizeVersion(atom.versionName)
            if (key !in merged && atom.markdownBody.isNotBlank()) {
                merged[key] = ChangelogRelease(
                    tagName = atom.tagName,
                    versionName = atom.versionName,
                    dateLabel = atom.dateLabel,
                    publishedAtMs = atom.publishedAtMs,
                    markdownBody = atom.markdownBody,
                    blocks = parseMarkdownBlocks(atom.markdownBody),
                    htmlUrl = atom.htmlUrl,
                    isFromRemote = true
                )
            }
        }

        return merged.values.sortedWith { a, b ->
            AppUpdateManager.compareVersions(b.versionName, a.versionName)
        }
    }

    /**
     * Parses a release section's Markdown body into flat renderable [MarkdownBlock] items.
     */
    fun parseMarkdownBlocks(body: String): List<MarkdownBlock> {
        if (body.isBlank()) return emptyList()
        val lines = body.replace("\r\n", "\n").replace('\r', '\n').lines()
        val blocks = mutableListOf<MarkdownBlock>()

        var inCodeFence = false
        val codeBuffer = mutableListOf<String>()
        val paraBuffer = mutableListOf<String>()

        fun flushParagraph() {
            if (paraBuffer.isNotEmpty()) {
                val text = paraBuffer.joinToString("\n").trim()
                if (text.isNotBlank()) {
                    blocks += MarkdownBlock.Paragraph(text)
                }
                paraBuffer.clear()
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                flushParagraph()
                if (inCodeFence) {
                    val code = codeBuffer.joinToString("\n").trimEnd()
                    if (code.isNotBlank()) {
                        blocks += MarkdownBlock.CodeBlock(code)
                    }
                    codeBuffer.clear()
                    inCodeFence = false
                } else {
                    inCodeFence = true
                }
                continue
            }
            if (inCodeFence) {
                codeBuffer += rawLine
                continue
            }
            if (trimmed.isBlank()) {
                flushParagraph()
                continue
            }

            val headingMatch = SUB_HEADING_REGEX.find(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                blocks += MarkdownBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2].trim()
                )
                continue
            }

            val bulletMatch = BULLET_REGEX.find(rawLine)
            if (bulletMatch != null) {
                flushParagraph()
                val leadingSpaces = bulletMatch.groupValues[1].replace("\t", "  ").length
                val indentLevel = (leadingSpaces / 2).coerceIn(0, 2)
                blocks += MarkdownBlock.BulletItem(
                    indentLevel = indentLevel,
                    text = bulletMatch.groupValues[2].trim()
                )
                continue
            }

            val orderedMatch = ORDERED_REGEX.find(rawLine)
            if (orderedMatch != null) {
                flushParagraph()
                val leadingSpaces = orderedMatch.groupValues[1].replace("\t", "  ").length
                val indentLevel = (leadingSpaces / 2).coerceIn(0, 2)
                blocks += MarkdownBlock.BulletItem(
                    indentLevel = indentLevel,
                    text = orderedMatch.groupValues[2].trim()
                )
                continue
            }

            val quoteMatch = QUOTE_REGEX.find(trimmed)
            if (quoteMatch != null) {
                flushParagraph()
                val quoteText = quoteMatch.groupValues[1].trim()
                if (quoteText.isNotBlank()) {
                    blocks += MarkdownBlock.BlockQuote(quoteText)
                }
                continue
            }

            paraBuffer += trimmed
        }

        flushParagraph()
        if (inCodeFence && codeBuffer.isNotEmpty()) {
            blocks += MarkdownBlock.CodeBlock(codeBuffer.joinToString("\n").trimEnd())
        }
        return blocks
    }

    private fun unescapeHtml(input: String): String {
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

    private fun htmlToCleanMarkdown(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        val decoded = unescapeHtml(rawHtml)
        val normalized = decoded
            .replace(Regex("""(?i)<\s*(strong|b)\b[^>]*>"""), "**")
            .replace(Regex("""(?i)<\s*/\s*(strong|b)\s*>"""), "**")
            .replace(Regex("""(?i)<\s*code\b[^>]*>"""), "`")
            .replace(Regex("""(?i)<\s*/\s*code\s*>"""), "`")
            .replace(HTML_LIST_ITEM_REGEX, "- ")
            .replace(HTML_BLOCK_BREAK_REGEX, "\n")
            .replace(HTML_TAG_REGEX, "")
        return unescapeHtml(normalized)
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()
    }
}
