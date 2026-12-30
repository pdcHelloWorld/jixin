package com.example.model

/**
 * Single parsed version entry displayed in the Changelog timeline.
 */
data class ChangelogRelease(
    val tagName: String,
    val versionName: String,
    val dateLabel: String = "",
    val publishedAtMs: Long = 0L,
    val markdownBody: String = "",
    val blocks: List<MarkdownBlock> = emptyList(),
    val htmlUrl: String = "",
    val isFromRemote: Boolean = false
)

/**
 * Lightweight immutable Markdown AST used for crisp native Compose rendering
 * without introducing any third-party Markdown or WebView dependency.
 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class CodeBlock(val code: String) : MarkdownBlock
}

enum class ChangelogSyncSource {
    BUNDLED,
    CACHE,
    GITHUB
}

data class ChangelogUiState(
    val releases: List<ChangelogRelease> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val syncSource: ChangelogSyncSource = ChangelogSyncSource.BUNDLED,
    val lastSyncedAtMs: Long? = null,
    val errorMessage: String? = null
)
