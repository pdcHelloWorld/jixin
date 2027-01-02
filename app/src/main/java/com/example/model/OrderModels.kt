package com.example.model

import androidx.compose.runtime.Immutable

enum class OrderTab {
    PREPARING,
    PENDING_SHIPMENT,
    RECENT_SHIPPED
}

enum class ProvinceScope {
    GUANGDONG,
    NON_GUANGDONG
}

enum class TimePreset {
    ALL,
    TODAY,
    LAST_6H,
    LAST_12H,
    LAST_24H,
    CUSTOM
}

@Immutable
data class TimeFilterState(
    val preset: TimePreset = TimePreset.ALL,
    val customStartMs: Long? = null,
    val customEndMs: Long? = null
) {
    val isActive: Boolean
        get() = preset != TimePreset.ALL
}

@Immutable
data class OrderItem(
    val id: String,
    val orderNo: String,
    val senderName: String,
    val receiverName: String,
    val createTimeText: String,
    val createTimeMs: Long?,
    val province: String,
    val price: Double,
    val statusName: String,
    val orderStatusCode: String,
    val isShipped: Boolean,
    val isPending: Boolean,
    val listLogisticsNumbers: List<String> = emptyList(),
    val listLogisticsRawNote: String = "",
    val orderType: String = "",
    val orderTypeLabel: String = ""
) {
    val isPreparing: Boolean
        get() = isPending && !isShipped && com.example.data.OrderJsonParser.isPreparingStatus(statusName)

    val isAwaitingShipment: Boolean
        get() = isPending && !isShipped && !isPreparing
}

@Immutable
data class ScanProgress(
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val matchedCount: Int = 0,
    val totalAmount: Double = 0.0,
    val statusText: String = ""
)

@Immutable
sealed interface LogisticsState {
    data object Idle : LogisticsState
    data class Loading(val order: OrderItem) : LogisticsState
    data class Success(
        val order: OrderItem,
        val numbers: List<String>,
        val rawNote: String = ""
    ) : LogisticsState
    data class Error(
        val order: OrderItem,
        val message: String
    ) : LogisticsState
}

enum class AuthStatus {
    CHECKING,
    LOGGING_IN,
    AUTHENTICATED,
    NEEDS_MANUAL_LOGIN
}
