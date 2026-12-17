package com.example.model

import androidx.compose.runtime.Immutable

enum class TrackingChannel(
    val storageKey: String,
    val displayName: String,
    val shortLabel: String
) {
    BAIDU(
        storageKey = "baidu",
        displayName = "百度快捷查件",
        shortLabel = "百度免尾号"
    ),
    CHINA_POST(
        storageKey = "china_post",
        displayName = "中国邮政官方",
        shortLabel = "中国邮政"
    );

    fun opposite(): TrackingChannel = when (this) {
        BAIDU -> CHINA_POST
        CHINA_POST -> BAIDU
    }

    companion object {
        fun fromStorageKey(raw: String?): TrackingChannel {
            return entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) }
                ?: BAIDU
        }
    }
}

@Immutable
data class TrackingSettings(
    val channel: TrackingChannel = TrackingChannel.BAIDU,
    val chinaPostPhoneTail: String = DEFAULT_CHINA_POST_PHONE_TAIL
) {
    val effectivePhoneTail: String
        get() = chinaPostPhoneTail.filter { it.isDigit() }.takeLast(4).ifBlank { DEFAULT_CHINA_POST_PHONE_TAIL }

    companion object {
        const val DEFAULT_CHINA_POST_PHONE_TAIL = "3796"
    }
}

@Immutable
data class TrackingTraceNode(
    val time: String,
    val description: String,
    val location: String = "",
    val statusTag: String = ""
)

@Immutable
data class TrackingResult(
    val trackingNumber: String,
    val statusLabel: String,
    val traces: List<TrackingTraceNode>,
    val channel: TrackingChannel = TrackingChannel.CHINA_POST,
    val carrierName: String = "",
    val fetchedAtMs: Long = System.currentTimeMillis()
)

@Immutable
sealed interface InlineTrackingState {
    data object Idle : InlineTrackingState

    data class Loading(
        val trackingNumber: String,
        val channel: TrackingChannel = TrackingChannel.CHINA_POST,
        val statusText: String = "正在后台自动查询实时轨迹…"
    ) : InlineTrackingState

    data class Success(
        val result: TrackingResult
    ) : InlineTrackingState

    data class Error(
        val trackingNumber: String,
        val channel: TrackingChannel = TrackingChannel.CHINA_POST,
        val message: String,
        val suggestManualPage: Boolean = true
    ) : InlineTrackingState
}
