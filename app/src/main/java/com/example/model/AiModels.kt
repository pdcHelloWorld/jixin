package com.example.model

import androidx.compose.runtime.Immutable

enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val modelId: String,
    val resetHourBeijing: Int,
    val keyPlaceholder: String,
    val endpointHint: String
) {
    GOOGLE(
        id = "google",
        displayName = "Google AI Studio",
        shortLabel = "Google",
        modelId = "gemini-3.5-flash-lite",
        resetHourBeijing = 16,
        keyPlaceholder = "AIza...",
        endpointHint = "谷歌官方站点"
    ),
    QINIU(
        id = "qiniu",
        displayName = "七牛云",
        shortLabel = "七牛云",
        modelId = "qiniu/conatus-free",
        resetHourBeijing = 0,
        keyPlaceholder = "sk-...",
        endpointHint = "api.qnaigc.com"
    );

    companion object {
        fun fromId(raw: String?): AiProvider {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean } ?: GOOGLE
        }
    }
}

@Immutable
data class AiProviderKeyState(
    val hasApiKey: Boolean = false,
    val maskedKeyPreview: String = "",
    val keyNeedsReentry: Boolean = false
)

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
    val selectedProvider: AiProvider = AiProvider.GOOGLE,
    val providerKeys: Map<AiProvider, AiProviderKeyState> = emptyMap(),
    val providerUsageStats: Map<AiProvider, AiUsageStats> = emptyMap(),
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
    val minPriceExclusive: Boolean = false,
    val maxPrice: Double? = null,
    val maxPriceExclusive: Boolean = false,
    val dateRange: NlDateRangeIntent = NlDateRangeIntent.NONE,
    val startTimeMs: Long? = null,
    val endTimeMs: Long? = null,
    val timeWindowLabel: String = "",
    val sortBy: NlOrderSortBy = NlOrderSortBy.DEFAULT,
    val applyFilter: Boolean = false,
    val localKeywordHint: String = ""
) {
    val hasExplicitTimeBounds: Boolean
        get() = startTimeMs != null || endTimeMs != null

    val hasFilterCriteria: Boolean
        get() = provinceScope != NlProvinceScopeIntent.KEEP ||
            specificProvinces.isNotEmpty() ||
            orderTypeKeywords.isNotEmpty() ||
            statusKeywords.isNotEmpty() ||
            minPrice != null ||
            maxPrice != null ||
            dateRange != NlDateRangeIntent.NONE ||
            hasExplicitTimeBounds ||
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

enum class AiHubActionType(val apiValue: String, val label: String) {
    SEARCH_ORDERS("SEARCH_ORDERS", "精细找单"),
    BATCH_TRACK_LOGISTICS("BATCH_TRACK_LOGISTICS", "批量查物流"),
    OPEN_ANALYTICS("OPEN_ANALYTICS", "数据分析"),
    STATS_QA("STATS_QA", "统计问答");

    companion object {
        fun fromApi(raw: String?): AiHubActionType {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.apiValue == clean } ?: SEARCH_ORDERS
        }
    }
}

enum class AiHubTargetTab(val apiValue: String) {
    CURRENT("CURRENT"),
    PENDING_SHIPMENT("PENDING_SHIPMENT"),
    RECENT_SHIPPED("RECENT_SHIPPED"),
    BOTH("BOTH");

    companion object {
        fun fromApi(raw: String?): AiHubTargetTab {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.apiValue == clean } ?: CURRENT
        }
    }
}

@Immutable
data class AiHubAnalyticsRequest(
    val preset: AnalyticsTimePreset = AnalyticsTimePreset.LAST_7_DAYS,
    val customStartMs: Long? = null,
    val customEndMs: Long? = null,
    val regionScope: NlProvinceScopeIntent = NlProvinceScopeIntent.KEEP,
    val specificProvinces: List<String> = emptyList(),
    val autoGenerateBriefing: Boolean = false,
    val followUpQuestion: String = ""
)

@Immutable
data class AiHubEntry(
    val id: Long,
    val originalQuery: String,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val actionType: AiHubActionType = AiHubActionType.SEARCH_ORDERS,
    val targetTab: AiHubTargetTab = AiHubTargetTab.CURRENT,
    val answerMarkdown: String = "",
    val orderIntent: NlOrderQueryIntent = NlOrderQueryIntent(),
    val filterChips: List<String> = emptyList(),
    val matchedPendingOrders: List<OrderItem> = emptyList(),
    val matchedShippedOrders: List<OrderItem> = emptyList(),
    val matchedOrders: List<OrderItem> = emptyList(),
    val matchedTotalAmount: Double = 0.0,
    val phoneTailOverride: String? = null,
    val analyticsRequest: AiHubAnalyticsRequest? = null,
    val provider: AiProvider = AiProvider.GOOGLE,
    val totalTokens: Int = 0
) {
    val matchedCount: Int
        get() = matchedOrders.size
}

@Immutable
data class AiHubUiState(
    val inputText: String = "",
    val isBusy: Boolean = false,
    val entries: List<AiHubEntry> = emptyList()
)
