package com.example.data

import com.example.model.OrderItem
import com.example.model.ProvinceScope
import com.example.util.BeijingTime
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ParsedOrderPage(
    val code: Int,
    val msg: String,
    val count: Int,
    val orders: List<OrderItem>,
    val isAuthError: Boolean
)

data class ParsedLogistics(
    val numbers: List<String>,
    val rawNote: String
)

object OrderJsonParser {

    const val TARGET_PROVINCE = "广东省"
    const val TARGET_PROVINCE_GUANGXI = "广西壮族自治区"

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val BEARER_PREFIX_REGEX = Regex("""^Bearer\s+""", RegexOption.IGNORE_CASE)
    private val SPLIT_LOGISTICS_REGEX = Regex("""[\s,，;；|、]+""")
    private val TRACKING_NUMBER_REGEX = Regex("""^[A-Za-z0-9]{5,80}$""")
    private val FIVE_DIGITS_REGEX = Regex("""^\d{5}$""")

    fun normalizeText(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        var hasWhitespace = false
        for (i in 0 until value.length) {
            if (value[i].isWhitespace()) {
                hasWhitespace = true
                break
            }
        }
        return if (!hasWhitespace) value else WHITESPACE_REGEX.replace(value, "")
    }

    fun isAwaitingShipmentStatus(statusName: String?): Boolean {
        val normalized = normalizeText(statusName)
        return normalized == "待发货" || normalized.contains("待发货")
    }

    fun isPreparingStatus(statusName: String?): Boolean {
        val normalized = normalizeText(statusName)
        return normalized == "准备中" || normalized.contains("准备")
    }

    fun isGuangdongProvince(province: String): Boolean {
        val normalized = normalizeText(province)
        return normalized == TARGET_PROVINCE || normalized == "广东" || normalized.contains("广东")
    }

    fun isGuangxiProvince(province: String): Boolean {
        val normalized = normalizeText(province)
        return normalized == TARGET_PROVINCE_GUANGXI || normalized == "广西" || normalized.contains("广西")
    }

    fun isGuangdongOrGuangxiProvince(province: String): Boolean {
        return isGuangdongProvince(province) || isGuangxiProvince(province)
    }

    fun matchesProvinceScope(province: String, scope: ProvinceScope): Boolean {
        val inPrimaryScope = isGuangdongOrGuangxiProvince(province)
        return when (scope) {
            ProvinceScope.GUANGDONG -> inPrimaryScope
            ProvinceScope.NON_GUANGDONG -> !inPrimaryScope
        }
    }

    private val KNOWN_ORDER_TYPES = setOf("write", "pen", "hand", "upload", "shop", "card")

    /**
     * Resolves a concise badge label for order cards (e.g. "在线填写", "钢笔代写")
     * from backend `order_type` / `order_name` fields, stripping redundant "寄信-" prefixes.
     */
    fun resolveOrderTypeBadgeLabel(orderType: String, orderName: String): String {
        val normalizedType = orderType.trim().lowercase(Locale.ROOT)
        val cleanedName = orderName.trim()
            .removePrefix("寄信-")
            .removePrefix("寄信—")
            .removePrefix("寄信·")
            .removePrefix("寄信 ")
            .trim()
        return when (normalizedType) {
            "write" -> cleanedName.ifBlank { "在线填写" }
            "pen" -> cleanedName.ifBlank { "钢笔代写" }
            "hand" -> cleanedName.ifBlank { "手写拍照" }
            "upload" -> cleanedName.ifBlank { "文件上传" }
            "shop" -> cleanedName.ifBlank { "商城订单" }
            "card" -> cleanedName.ifBlank { "寄明信片" }
            else -> cleanedName
        }
    }

    fun parseDateTimeMs(value: String?): Long? = BeijingTime.parseDateTimeMs(value)

    fun isAuthFailure(code: Int, msg: String, httpCode: Int = 200): Boolean {
        if (httpCode == 401 || httpCode == 403) return true
        if (code == -1 || code == 401 || code == 403) return true
        val lower = msg.lowercase(Locale.ROOT)
        return lower.contains("token") ||
            lower.contains("登录") ||
            lower.contains("登陆") ||
            lower.contains("未授权") ||
            lower.contains("身份失效") ||
            lower.contains("重新登录")
    }

    fun parseOrderListResponse(body: String, httpCode: Int = 200): ParsedOrderPage {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            return ParsedOrderPage(
                code = -1,
                msg = "接口返回非 JSON 数据",
                count = 0,
                orders = emptyList(),
                isAuthError = httpCode == 401 || httpCode == 403 || trimmed.contains("<html", ignoreCase = true)
            )
        }
        val root = JSONObject(trimmed)
        val code = root.optInt("code", 0)
        val msg = root.optString("msg", "")
        if (isAuthFailure(code, msg, httpCode)) {
            return ParsedOrderPage(code, msg, 0, emptyList(), isAuthError = true)
        }
        val dataObj = root.optJSONObject("data")
        if (code != 1 || dataObj == null) {
            return ParsedOrderPage(
                code = code,
                msg = msg.ifBlank { "订单列表读取失败" },
                count = 0,
                orders = emptyList(),
                isAuthError = false
            )
        }

        val count = parseIntFlexible(dataObj.opt("count"))
        val listsArray = dataObj.optJSONArray("lists") ?: JSONArray()
        val orders = ArrayList<OrderItem>(listsArray.length())
        for (i in 0 until listsArray.length()) {
            val row = listsArray.optJSONObject(i) ?: continue
            orders.add(parseOrderRow(row))
        }
        return ParsedOrderPage(
            code = code,
            msg = msg,
            count = count,
            orders = orders,
            isAuthError = false
        )
    }

    fun parseOrderRow(row: JSONObject): OrderItem {
        val addressObj = row.optJSONObject("addressInfo") ?: row.optJSONObject("address_info")

        val id = firstNonBlank(
            stringFlexible(row.opt("id")),
            stringFlexible(row.opt("order_id")),
            stringFlexible(row.opt("orderId")),
            stringFlexible(row.opt("order_no"))
        )
        val orderNo = firstNonBlank(
            stringFlexible(row.opt("order_no")),
            stringFlexible(row.opt("orderNo")),
            id
        )

        val province = normalizeText(
            firstNonBlank(
                stringFlexible(row.opt("area_province")),
                stringFlexible(row.opt("province")),
                addressObj?.let { stringFlexible(it.opt("area_province")) }.orEmpty(),
                addressObj?.let { stringFlexible(it.opt("province")) }.orEmpty(),
                stringFlexible(row.opt("re_province"))
            )
        )

        val senderName = firstNonBlank(
            addressObj?.let { stringFlexible(it.opt("name")) }.orEmpty(),
            stringFlexible(row.opt("sender_name")),
            stringFlexible(row.opt("name")),
            stringFlexible(row.opt("send_name")),
            stringFlexible(row.opt("from_name")),
            stringFlexible(row.opt("sender"))
        ).ifBlank { "—" }

        val receiverName = firstNonBlank(
            addressObj?.let { stringFlexible(it.opt("re_name")) }.orEmpty(),
            stringFlexible(row.opt("receiver_name")),
            stringFlexible(row.opt("re_name")),
            stringFlexible(row.opt("receive_name")),
            stringFlexible(row.opt("to_name")),
            stringFlexible(row.opt("receiver"))
        ).ifBlank { "—" }

        val createTimeText = firstNonBlank(
            stringFlexible(row.opt("create_time")),
            stringFlexible(row.opt("createTime")),
            stringFlexible(row.opt("row_create_time"))
        )
        val createTimeMs = parseDateTimeMs(createTimeText)

        val price = parseDoubleFlexible(row.opt("price"))

        val rawStatusCode = firstNonBlank(
            stringFlexible(row.opt("order_status")),
            stringFlexible(row.opt("status"))
        )
        val rawStatusName = firstNonBlank(
            stringFlexible(row.opt("status_name")),
            stringFlexible(row.opt("statusName"))
        )
        val statusName = rawStatusName.ifBlank {
            when (rawStatusCode) {
                "1" -> "待发货"
                "2" -> "待发货"
                "3" -> "已发货"
                "5" -> "已完成"
                else -> "未知状态"
            }
        }

        val normalizedStatusName = normalizeText(statusName)
        val normalizedStatusCode = normalizeText(rawStatusCode)
        val isShipped = normalizedStatusCode == "3" || normalizedStatusName == "已发货"
        val isAwaitingShipment = isAwaitingShipmentStatus(statusName)
        val isPreparing = isPreparingStatus(statusName)
        val isExcludedFromPending = isShipped ||
            normalizedStatusName.contains("已完成") ||
            normalizedStatusName.contains("已收货") ||
            normalizedStatusName.contains("已签收") ||
            normalizedStatusName.contains("待付款") ||
            normalizedStatusName.contains("待支付") ||
            normalizedStatusName.contains("未付款") ||
            normalizedStatusName.contains("未支付") ||
            normalizedStatusName.contains("已取消") ||
            normalizedStatusName.contains("已关闭") ||
            normalizedStatusName.contains("已退款") ||
            normalizedStatusName.contains("退款")
        val isPending = !isExcludedFromPending && (
            isAwaitingShipment ||
                isPreparing ||
                (rawStatusName.isBlank() && (normalizedStatusCode == "1" || normalizedStatusCode == "2"))
            )

        val parsedLogistics = extractLogisticsFromObject(row)
        val rawOrderTypeCandidate = firstNonBlank(
            stringFlexible(row.opt("order_type")),
            stringFlexible(row.opt("orderType"))
        ).trim().lowercase(Locale.ROOT)
        val fallbackKnownType = stringFlexible(row.opt("type"))
            .trim()
            .lowercase(Locale.ROOT)
            .takeIf { it in KNOWN_ORDER_TYPES }
            .orEmpty()
        val orderType = rawOrderTypeCandidate.ifBlank { fallbackKnownType }
        val rawOrderName = firstNonBlank(
            stringFlexible(row.opt("order_name")),
            stringFlexible(row.opt("orderName")),
            stringFlexible(row.opt("order_type_name")),
            stringFlexible(row.opt("order_type_text")),
            stringFlexible(row.opt("order_type_desc")),
            stringFlexible(row.opt("orderTypeName")),
            stringFlexible(row.opt("type_name"))
        )
        val orderTypeLabel = resolveOrderTypeBadgeLabel(orderType, rawOrderName)

        return OrderItem(
            id = id,
            orderNo = orderNo,
            senderName = senderName,
            receiverName = receiverName,
            createTimeText = createTimeText,
            createTimeMs = createTimeMs,
            province = province,
            price = price,
            statusName = statusName,
            orderStatusCode = rawStatusCode,
            isShipped = isShipped,
            isPending = isPending,
            listLogisticsNumbers = parsedLogistics.numbers,
            listLogisticsRawNote = parsedLogistics.rawNote,
            orderType = orderType,
            orderTypeLabel = orderTypeLabel
        )
    }

    fun parseDetailResponse(body: String, httpCode: Int = 200): Result<ParsedLogistics> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            return Result.failure(IllegalStateException("订单详情返回格式异常"))
        }
        val root = JSONObject(trimmed)
        val code = root.optInt("code", 0)
        val msg = root.optString("msg", "")
        if (isAuthFailure(code, msg, httpCode)) {
            return Result.failure(AuthExpiredException(msg.ifBlank { "登录状态已失效" }))
        }
        val dataObj = root.optJSONObject("data")
        if (code != 1 || dataObj == null) {
            return Result.failure(IllegalStateException(msg.ifBlank { "订单详情读取失败" }))
        }
        return Result.success(extractLogisticsFromObject(dataObj))
    }

    fun extractLogisticsFromObject(obj: JSONObject): ParsedLogistics {
        val deliveryInfo = obj.optJSONObject("deliveryInfo")
        val deliveryInfoSnake = obj.optJSONObject("delivery_info")
        val logisticsInfo = obj.optJSONObject("logisticsInfo")
        val expressInfo = obj.optJSONObject("expressInfo")

        val rawCandidates = listOf(
            stringFlexible(obj.opt("out_delive_no")),
            stringFlexible(obj.opt("out_delivery_no")),
            stringFlexible(obj.opt("delive_no")),
            stringFlexible(obj.opt("delivery_no")),
            stringFlexible(obj.opt("express_no")),
            stringFlexible(obj.opt("logistics_no")),
            stringFlexible(obj.opt("tracking_no")),
            stringFlexible(obj.opt("waybill_no")),
            deliveryInfo?.let { stringFlexible(it.opt("out_delive_no")) }.orEmpty(),
            deliveryInfo?.let { stringFlexible(it.opt("delivery_no")) }.orEmpty(),
            deliveryInfoSnake?.let { stringFlexible(it.opt("out_delive_no")) }.orEmpty(),
            deliveryInfoSnake?.let { stringFlexible(it.opt("delivery_no")) }.orEmpty(),
            logisticsInfo?.let { stringFlexible(it.opt("out_delive_no")) }.orEmpty(),
            logisticsInfo?.let { stringFlexible(it.opt("delivery_no")) }.orEmpty(),
            expressInfo?.let { stringFlexible(it.opt("express_no")) }.orEmpty()
        ).filter { it.isNotBlank() }

        val validNumbers = LinkedHashSet<String>()
        rawCandidates.forEach { candidate ->
            candidate.split(SPLIT_LOGISTICS_REGEX)
                .map { it.trim() }
                .filter { TRACKING_NUMBER_REGEX.matches(it) && !it.contains("平信") }
                .forEach { validNumbers.add(it) }
        }

        val rawNote = if (validNumbers.isEmpty()) {
            rawCandidates.firstOrNull().orEmpty()
        } else {
            ""
        }

        return ParsedLogistics(
            numbers = validNumbers.toList(),
            rawNote = rawNote
        )
    }

    /**
     * Mirrors userscript addressTrackingHighlightRange:
     * highlights the 5-digit verification segment [len-7, len-2) for registered mail tracking numbers.
     */
    fun trackingHighlightRange(trackingNumber: String): IntRange? {
        val text = trackingNumber.trim()
        val start = text.length - 7
        val end = text.length - 2
        if (start < 0 || end > text.length) return null
        val segment = text.substring(start, end)
        return if (FIVE_DIGITS_REGEX.matches(segment)) start until end else null
    }

    fun extractTokenFromLoginJson(body: String): String? {
        val trimmed = body.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val root = JSONObject(trimmed)
            val code = root.optInt("code", -1)
            if (code != 1 && code != 200) return@runCatching null
            val dataObj = root.optJSONObject("data")
            val dataString = if (dataObj == null) {
                val rawData = root.opt("data")
                if (rawData is String) rawData.trim() else ""
            } else {
                ""
            }
            val raw = firstNonBlank(
                dataObj?.let { stringFlexible(it.opt("token")) }.orEmpty(),
                dataObj?.let { stringFlexible(it.opt("access_token")) }.orEmpty(),
                dataObj?.let { stringFlexible(it.opt("admin_token")) }.orEmpty(),
                dataString,
                stringFlexible(root.opt("token")),
                stringFlexible(root.opt("access_token"))
            )
            BEARER_PREFIX_REGEX.replace(raw, "").trim()
                .takeIf { it.length >= 6 }
        }.getOrNull()
    }

    private fun firstNonBlank(vararg values: String): String {
        for (value in values) {
            if (value.isNotBlank()) return value.trim()
        }
        return ""
    }

    private fun stringFlexible(value: Any?): String {
        if (value == null || value === JSONObject.NULL) return ""
        val str = value.toString().trim()
        return if (str == "null") "" else str
    }

    private fun parseDoubleFlexible(value: Any?): Double {
        if (value == null || value === JSONObject.NULL) return 0.0
        return when (value) {
            is Number -> value.toDouble().takeIf { it.isFinite() } ?: 0.0
            else -> value.toString().trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
        }
    }

    private fun parseIntFlexible(value: Any?): Int {
        if (value == null || value === JSONObject.NULL) return 0
        return when (value) {
            is Number -> value.toInt()
            else -> value.toString().trim().toIntOrNull() ?: 0
        }
    }
}

class AuthExpiredException(message: String) : Exception(message)
