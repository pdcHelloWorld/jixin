package com.example.model

import androidx.compose.runtime.Immutable

enum class AiThinkingLevel(val apiValue: String) {
    MINIMAL("minimal"),
    LOW("low")
}

enum class AiErrorKind {
    MISSING_KEY,
    INVALID_KEY,
    RATE_LIMITED,
    TIMEOUT_OR_UNREACHABLE,
    EMPTY_DATA,
    BAD_RESPONSE,
    UNKNOWN
}

@Immutable
data class AiUsageStats(
    val todayDateKey: String = "",
    val todayCalls: Int = 0,
    val totalCalls: Int = 0,
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val lastCallAtMs: Long? = null,
    val lastCallSucceeded: Boolean? = null
) {
    val totalTokens: Long
        get() = totalInputTokens + totalOutputTokens
}

@Immutable
data class AiCallUsageMetadata(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val totalTokens: Int = 0
)

@Immutable
sealed interface AiConnectionTestState {
    data object Idle : AiConnectionTestState
    data object Testing : AiConnectionTestState
    data class Success(
        val latencyMs: Long,
        val totalTokens: Int
    ) : AiConnectionTestState
    data class Error(
        val message: String,
        val kind: AiErrorKind
    ) : AiConnectionTestState
}

@Immutable
data class AiSettingsState(
    val isInitialized: Boolean = false,
    val enabled: Boolean = false,
    val hasApiKey: Boolean = false,
    val maskedKeyPreview: String = "",
    val keyNeedsReentry: Boolean = false,
    val usageStats: AiUsageStats = AiUsageStats(),
    val isSavingKey: Boolean = false,
    val testState: AiConnectionTestState = AiConnectionTestState.Idle,
    val statusNotice: String? = null
) {
    val isReadyForRequests: Boolean
        get() = enabled && hasApiKey && !keyNeedsReentry
}

@Immutable
sealed interface AiBriefingState {
    data object Idle : AiBriefingState
    data class Loading(val scopeLabel: String) : AiBriefingState
    data class Success(
        val markdown: String,
        val scopeSignature: String,
        val scopeLabel: String,
        val generatedAtMs: Long,
        val totalTokens: Int,
        val isStale: Boolean = false,
        val hasExactMomComparison: Boolean = false
    ) : AiBriefingState
    data class Error(
        val message: String,
        val kind: AiErrorKind
    ) : AiBriefingState
}

@Immutable
data class AnalyticsQaMessage(
    val id: Long,
    val question: String,
    val answerMarkdown: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val totalTokens: Int = 0
)

@Immutable
data class AnalyticsQaUiState(
    val inputText: String = "",
    val messages: List<AnalyticsQaMessage> = emptyList(),
    val scopeSignature: String = "",
    val isStale: Boolean = false
) {
    val isAsking: Boolean
        get() = messages.any { it.isLoading }
}

enum class NlOrderSortBy(val apiValue: String, val label: String) {
    DEFAULT("DEFAULT", "默认顺序"),
    PRICE_DESC("PRICE_DESC", "金额从高到低"),
    PRICE_ASC("PRICE_ASC", "金额从低到高"),
    TIME_DESC("TIME_DESC", "时间从新到旧"),
    TIME_ASC("TIME_ASC", "时间从旧到新");

    companion object {
        fun fromApi(raw: String?): NlOrderSortBy {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.apiValue == clean } ?: DEFAULT
        }
    }
}

enum class NlProvinceScopeIntent(val apiValue: String) {
    KEEP("KEEP"),
    ALL("ALL"),
    GUANGDONG_GUANGXI("GUANGDONG_GUANGXI"),
    NON_GUANGDONG_GUANGXI("NON_GUANGDONG_GUANGXI"),
    SPECIFIC("SPECIFIC");

    companion object {
        fun fromApi(raw: String?): NlProvinceScopeIntent {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.apiValue == clean } ?: KEEP
        }
    }
}

enum class NlDateRangeIntent(val apiValue: String, val label: String) {
    NONE("NONE", ""),
    TODAY("TODAY", "今天"),
    YESTERDAY("YESTERDAY", "昨天"),
    LAST_6H("LAST_6H", "近6小时"),
    LAST_12H("LAST_12H", "近12小时"),
    LAST_24H("LAST_24H", "近24小时"),
    LAST_3_DAYS("LAST_3_DAYS", "近3天"),
    LAST_7_DAYS("LAST_7_DAYS", "近7天");

    companion object {
        fun fromApi(raw: String?): NlDateRangeIntent {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.apiValue == clean } ?: NONE
        }
    }
}

@Immutable
data class NlOrderQueryIntent(
    val provinceScope: NlProvinceScopeIntent = NlProvinceScopeIntent.KEEP,
    val specificProvinces: List<String> = emptyList(),
    val orderTypeKeywords: List<String> = emptyList(),
    val statusKeywords: List<String> = emptyList(),
    val minPrice: Double? = null,
    val maxPrice: Double? = null,
    val dateRange: NlDateRangeIntent = NlDateRangeIntent.NONE,
    val sortBy: NlOrderSortBy = NlOrderSortBy.DEFAULT,
    val applyFilter: Boolean = false,
    val localKeywordHint: String = ""
) {
    val hasFilterCriteria: Boolean
        get() = provinceScope != NlProvinceScopeIntent.KEEP ||
            specificProvinces.isNotEmpty() ||
            orderTypeKeywords.isNotEmpty() ||
            statusKeywords.isNotEmpty() ||
            minPrice != null ||
            maxPrice != null ||
            dateRange != NlDateRangeIntent.NONE ||
            sortBy != NlOrderSortBy.DEFAULT ||
            localKeywordHint.isNotBlank()
}

@Immutable
data class NlOrderQueryResult(
    val originalQuery: String,
    val answerMarkdown: String,
    val intent: NlOrderQueryIntent,
    val filterChips: List<String>,
    val matchedCount: Int,
    val matchedTotalAmount: Double,
    val sourceOrderCount: Int,
    val generatedAtMs: Long,
    val totalTokens: Int
)

@Immutable
sealed interface NlQueryPhase {
    data object Idle : NlQueryPhase
    data object Loading : NlQueryPhase
    data class Success(val result: NlOrderQueryResult) : NlQueryPhase
    data class Error(
        val message: String,
        val kind: AiErrorKind
    ) : NlQueryPhase
}

@Immutable
data class NlOrderQueryUiState(
    val isSheetOpen: Boolean = false,
    val queryText: String = "",
    val phase: NlQueryPhase = NlQueryPhase.Idle
)

@Immutable
data class ActiveAiOrderFilter(
    val querySummary: String,
    val intent: NlOrderQueryIntent,
    val chips: List<String>
)
