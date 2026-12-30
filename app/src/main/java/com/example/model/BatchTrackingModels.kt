package com.example.model

import androidx.compose.runtime.Immutable

enum class BatchTrackingTab(val label: String) {
    HAS_TRACE("已有轨迹"),
    NO_TRACE("未查询到轨迹"),
    ABNORMAL("异常")
}

enum class BatchItemStatus {
    PENDING,
    QUERYING,
    HAS_TRACE,
    NO_TRACE,
    ABNORMAL
}

enum class BatchTimePreset(val label: String) {
    TODAY("今天"),
    LAST_6H("近6小时"),
    LAST_12H("近12小时"),
    LAST_24H("近24小时"),
    LAST_48H("近48小时"),
    LAST_3D("近3天"),
    CUSTOM("自定义时段"),
    AFTER_ORDER("自某订单后"),
    SELECTED_ORDERS("已选订单")
}

@Immutable
data class BatchTimeRange(
    val preset: BatchTimePreset,
    val startMs: Long,
    val endMs: Long,
    val displayLabel: String,
    val anchorOrder: OrderItem? = null
)

@Immutable
data class AnchorOrderCandidate(
    val order: OrderItem,
    val matchedTrackingNumbers: List<String> = emptyList(),
    val matchReason: String = ""
)

@Immutable
data class BatchTrackingItem(
    val itemId: String,
    val order: OrderItem,
    val trackingNumber: String,
    val status: BatchItemStatus = BatchItemStatus.PENDING,
    val statusDetail: String = "",
    val trackingResult: TrackingResult? = null,
    val isPostalAnomaly: Boolean = false,
    val updatedAtMs: Long = 0L
) {
    val tab: BatchTrackingTab
        get() = when (status) {
            BatchItemStatus.HAS_TRACE -> BatchTrackingTab.HAS_TRACE
            BatchItemStatus.ABNORMAL -> BatchTrackingTab.ABNORMAL
            BatchItemStatus.PENDING,
            BatchItemStatus.QUERYING,
            BatchItemStatus.NO_TRACE -> BatchTrackingTab.NO_TRACE
        }
}

@Immutable
sealed interface BatchQueryOutcome {
    data class HasTrace(val result: TrackingResult) : BatchQueryOutcome
    data class NoTrace(val reason: String) : BatchQueryOutcome
    data class Abnormal(val reason: String) : BatchQueryOutcome
}
