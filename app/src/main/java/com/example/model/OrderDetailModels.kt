package com.example.model

data class OrderUserInfo(
    val nickname: String = "",
    val avatarUrl: String = "",
    val userMoney: String = ""
) {
    val hasAnyInfo: Boolean
        get() = nickname.isNotBlank() || avatarUrl.isNotBlank() || userMoney.isNotBlank()
}

data class OrderAddressInfo(
    val receiverName: String = "",
    val receiverPhone: String = "",
    val receiverDetail: String = "",
    val senderName: String = "",
    val senderPhone: String = "",
    val senderDetail: String = ""
) {
    val hasReceiver: Boolean
        get() = receiverName.isNotBlank() || receiverPhone.isNotBlank() || receiverDetail.isNotBlank()

    val hasSender: Boolean
        get() = senderName.isNotBlank() || senderPhone.isNotBlank() || senderDetail.isNotBlank()
}

data class OrderFeeItem(
    val label: String,
    val amount: Double,
    val subtitle: String = "",
    val isDiscount: Boolean = false
)

data class OrderGoodsFeeItem(
    val title: String,
    val unitPrice: Double,
    val quantity: Int
) {
    val subtotal: Double
        get() = unitPrice * quantity
}

data class OrderLetterContent(
    val templateName: String = "",
    val backgroundImageUrl: String = "",
    val salutation: String = "",
    val body: String = "",
    val signature: String = "",
    val dateText: String = ""
) {
    val hasLetterText: Boolean
        get() = salutation.isNotBlank() || body.isNotBlank() || signature.isNotBlank() || dateText.isNotBlank()
}

data class OrderMediaGroup(
    val key: String,
    val title: String,
    val badgeText: String,
    val subtitle: String = "",
    val imageUrls: List<String>
)

data class OrderUploadFile(
    val name: String,
    val url: String,
    val isImage: Boolean
)

data class OrderDetail(
    val id: String,
    val orderNo: String,
    val orderName: String,
    val orderType: String,
    val orderTypeLabel: String,
    val orderStatusCode: String,
    val statusName: String,
    val createTime: String,
    val payTime: String,
    val outDeliveryNo: String,
    val groupedDeliveryNo: String,
    val totalPrice: Double,
    val user: OrderUserInfo,
    val address: OrderAddressInfo,
    val feeItems: List<OrderFeeItem>,
    val goodsFeeItems: List<OrderGoodsFeeItem>,
    val orderRemarks: String,
    val envelopeMessage: String,
    val letterContent: OrderLetterContent,
    val mediaGroups: List<OrderMediaGroup>,
    val uploadFiles: List<OrderUploadFile>,
    val fetchedAtMs: Long = System.currentTimeMillis()
) {
    val totalImageCount: Int
        get() = mediaGroups.sumOf { it.imageUrls.size } + uploadFiles.count { it.isImage }

    val hasMessages: Boolean
        get() = orderRemarks.isNotBlank() || envelopeMessage.isNotBlank()

    val hasFeeDetails: Boolean
        get() = feeItems.isNotEmpty() || goodsFeeItems.isNotEmpty() || totalPrice > 0.0
}

sealed interface OrderDetailUiState {
    data object Closed : OrderDetailUiState
    data class Loading(val previewOrder: OrderItem) : OrderDetailUiState
    data class Success(
        val previewOrder: OrderItem,
        val detail: OrderDetail,
        val isRefreshing: Boolean = false
    ) : OrderDetailUiState

    data class Error(
        val previewOrder: OrderItem,
        val message: String
    ) : OrderDetailUiState
}
