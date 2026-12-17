package com.example.data

import com.example.model.OrderAddressInfo
import com.example.model.OrderDetail
import com.example.model.OrderFeeItem
import com.example.model.OrderGoodsFeeItem
import com.example.model.OrderItem
import com.example.model.OrderLetterContent
import com.example.model.OrderMediaGroup
import com.example.model.OrderUploadFile
import com.example.model.OrderUserInfo
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

data class ParsedOrderDetailBundle(
    val detail: OrderDetail,
    val logistics: ParsedLogistics
)

object OrderDetailParser {

    private val IMAGE_EXT_REGEX = Regex("""\.(png|jpe?g|webp|gif|bmp|heic|avif)(\?.*)?$""", RegexOption.IGNORE_CASE)

    fun parseFullDetailResponse(
        body: String,
        fallbackOrder: OrderItem,
        httpCode: Int = 200
    ): Result<ParsedOrderDetailBundle> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            return Result.failure(IllegalStateException("订单详情返回格式异常"))
        }
        val root = runCatching { JSONObject(trimmed) }.getOrElse {
            return Result.failure(IllegalStateException("订单详情解析失败"))
        }
        val code = root.optInt("code", 0)
        val msg = root.optString("msg", "")
        if (OrderJsonParser.isAuthFailure(code, msg, httpCode)) {
            return Result.failure(AuthExpiredException(msg.ifBlank { "登录状态已失效" }))
        }
        val dataObj = root.optJSONObject("data")
        if (code != 1 || dataObj == null) {
            return Result.failure(IllegalStateException(msg.ifBlank { "订单详情读取失败" }))
        }

        val logistics = OrderJsonParser.extractLogisticsFromObject(dataObj)
        val detail = parseOrderDetailObject(dataObj, fallbackOrder, logistics)
        return Result.success(ParsedOrderDetailBundle(detail = detail, logistics = logistics))
    }

    private fun parseOrderDetailObject(
        data: JSONObject,
        fallback: OrderItem,
        logistics: ParsedLogistics
    ): OrderDetail {
        val id = firstNonBlank(str(data.opt("id")), fallback.id)
        val orderNo = firstNonBlank(str(data.opt("order_no")), str(data.opt("orderNo")), fallback.orderNo, id)
        val orderName = firstNonBlank(str(data.opt("order_name")), str(data.opt("orderName")))
        val orderType = firstNonBlank(str(data.opt("order_type")), str(data.opt("orderType"))).lowercase(Locale.ROOT)
        val orderStatusCode = firstNonBlank(
            str(data.opt("order_status")),
            str(data.opt("status")),
            fallback.orderStatusCode
        )
        val statusName = firstNonBlank(
            str(data.opt("status_name")),
            str(data.opt("statusName")),
            fallback.statusName
        )
        val createTime = formatDateTimeField(
            firstNonBlank(
                str(data.opt("create_time")),
                str(data.opt("createTime")),
                fallback.createTimeText
            )
        )
        val payTime = formatDateTimeField(
            firstNonBlank(
                str(data.opt("pay_time")),
                str(data.opt("payTime"))
            )
        )
        val rawDeliveryNo = firstNonBlank(
            str(data.opt("out_delive_no")),
            str(data.opt("out_delivery_no")),
            logistics.numbers.joinToString(" / "),
            logistics.rawNote
        )
        val groupedDeliveryNo = formatGroupedTrackingNumber(
            logistics.numbers.firstOrNull() ?: rawDeliveryNo
        )

        val totalPrice = parseDoubleOrNull(data.opt("price")) ?: fallback.price

        val userObj = data.optJSONObject("user")
        val user = OrderUserInfo(
            nickname = firstNonBlank(
                userObj?.let { str(it.opt("nickname")) }.orEmpty(),
                userObj?.let { str(it.opt("name")) }.orEmpty()
            ),
            avatarUrl = resolveMediaUrl(userObj?.let { str(it.opt("avatar")) }.orEmpty()),
            userMoney = formatMoneyValue(userObj?.opt("user_money"))
        )

        val addrObj = data.optJSONObject("addressInfo") ?: data.optJSONObject("address_info")
        val address = OrderAddressInfo(
            receiverName = firstNonBlank(
                addrObj?.let { str(it.opt("re_name")) }.orEmpty(),
                str(data.opt("re_name")),
                fallback.receiverName.takeUnless { it == "—" }.orEmpty()
            ),
            receiverPhone = firstNonBlank(
                addrObj?.let { str(it.opt("re_phone")) }.orEmpty(),
                str(data.opt("re_phone"))
            ),
            receiverDetail = firstNonBlank(
                addrObj?.let { str(it.opt("re_detail")) }.orEmpty(),
                buildCombinedAddress(addrObj, prefix = "re_")
            ),
            senderName = if (orderType == "shop") "" else firstNonBlank(
                addrObj?.let { str(it.opt("name")) }.orEmpty(),
                str(data.opt("name")),
                fallback.senderName.takeUnless { it == "—" }.orEmpty()
            ),
            senderPhone = if (orderType == "shop") "" else firstNonBlank(
                addrObj?.let { str(it.opt("phone")) }.orEmpty(),
                str(data.opt("phone"))
            ),
            senderDetail = if (orderType == "shop") "" else firstNonBlank(
                addrObj?.let { str(it.opt("detail")) }.orEmpty(),
                buildCombinedAddress(addrObj, prefix = "")
            )
        )

        val priceInfoObj = data.optJSONObject("priceInfo") ?: data.optJSONObject("price_info")
        val (feeItems, goodsFeeItems, photoSpecTitle) = parsePriceInfo(priceInfoObj, orderType)

        // Note: backend field is literally spelled "remaks" in order_detail.24c93093.js
        val orderRemarks = firstNonBlank(
            str(data.opt("remaks")),
            str(data.opt("remarks")),
            str(data.opt("remark"))
        )
        val envelopeMessage = str(data.opt("message"))

        val bgObj = data.optJSONObject("bg")
        val bgName = bgObj?.let { str(it.opt("name")) }.orEmpty()
        val bgImage = resolveMediaUrl(bgObj?.let { str(it.opt("image")) }.orEmpty())
        val letterContent = OrderLetterContent(
            templateName = bgName,
            backgroundImageUrl = bgImage,
            salutation = str(data.opt("content_name")),
            body = preserveMultilineText(data.opt("content")),
            signature = str(data.opt("content_sign")),
            dateText = str(data.opt("content_date"))
        )

        val imgInfoObj = data.optJSONObject("imgInfo") ?: data.optJSONObject("img_info")
        val (mediaGroups, uploadFiles) = parseImgInfo(
            imgInfo = imgInfoObj,
            bgName = bgName,
            photoSpecTitle = photoSpecTitle
        )

        val orderTypeLabel = resolveOrderTypeLabel(orderType, orderName)

        return OrderDetail(
            id = id,
            orderNo = orderNo,
            orderName = orderName.ifBlank { orderTypeLabel },
            orderType = orderType,
            orderTypeLabel = orderTypeLabel,
            orderStatusCode = orderStatusCode,
            statusName = statusName,
            createTime = createTime,
            payTime = payTime,
            outDeliveryNo = rawDeliveryNo,
            groupedDeliveryNo = groupedDeliveryNo,
            totalPrice = totalPrice,
            user = user,
            address = address,
            feeItems = feeItems,
            goodsFeeItems = goodsFeeItems,
            orderRemarks = orderRemarks,
            envelopeMessage = envelopeMessage,
            letterContent = letterContent,
            mediaGroups = mediaGroups,
            uploadFiles = uploadFiles
        )
    }

    private data class ParsedPriceBundle(
        val feeItems: List<OrderFeeItem>,
        val goodsItems: List<OrderGoodsFeeItem>,
        val photoSpecTitle: String
    )

    private fun parsePriceInfo(priceInfo: JSONObject?, orderType: String): ParsedPriceBundle {
        if (priceInfo == null) return ParsedPriceBundle(emptyList(), emptyList(), "")

        val items = mutableListOf<OrderFeeItem>()
        val goods = mutableListOf<OrderGoodsFeeItem>()
        val handledKeys = mutableSetOf<String>()

        fun readFeeObj(
            key: String,
            label: String,
            isDiscount: Boolean = false
        ): String {
            handledKeys.add(key)
            val obj = priceInfo.optJSONObject(key)
            if (obj != null) {
                val amount = parseDoubleOrNull(obj.opt("price")) ?: 0.0
                val title = str(obj.opt("title"))
                if (amount != 0.0 || title.isNotBlank()) {
                    items.add(
                        OrderFeeItem(
                            label = label,
                            amount = amount,
                            subtitle = title,
                            isDiscount = isDiscount
                        )
                    )
                }
                return title
            } else {
                val scalar = parseDoubleOrNull(priceInfo.opt(key))
                if (scalar != null && scalar != 0.0) {
                    items.add(OrderFeeItem(label = label, amount = scalar, isDiscount = isDiscount))
                }
                return ""
            }
        }

        if (orderType == "write" || orderType == "pen" || priceInfo.has("text") || priceInfo.has("letter") || priceInfo.has("bg")) {
            readFeeObj("letter", "信件费用")
            readFeeObj("text", "信件费用")
            readFeeObj("bg", "模板费用")
        }
        if (orderType == "hand" || priceInfo.has("img")) {
            readFeeObj("img", "手写拍照费用")
        }
        if (orderType == "upload" || priceInfo.has("upload")) {
            readFeeObj("upload", "文件费用")
        }
        val photoSpecTitle = readFeeObj("photo", "冲洗照片费用")
        readFeeObj("color", "彩印截图费用")
        readFeeObj("receive", "代收费用")

        handledKeys.add("goods")
        val goodsArray = priceInfo.optJSONArray("goods")
        if (goodsArray != null) {
            for (i in 0 until goodsArray.length()) {
                val gObj = goodsArray.optJSONObject(i) ?: continue
                val title = firstNonBlank(str(gObj.opt("title")), str(gObj.opt("name")), "商品 ${i + 1}")
                val unitPrice = parseDoubleOrNull(gObj.opt("price")) ?: 0.0
                val qty = (gObj.optInt("num", 1)).coerceAtLeast(1)
                goods.add(OrderGoodsFeeItem(title = title, unitPrice = unitPrice, quantity = qty))
            }
        }

        readFeeObj("mail", "邮费(快递)")
        readFeeObj("coupon", "优惠券", isDiscount = true)

        // Capture any additional backend fee keys defensively so nothing is ever lost
        val extraKeys = priceInfo.keys()
        while (extraKeys.hasNext()) {
            val key = extraKeys.next()
            if (key in handledKeys) continue
            val obj = priceInfo.optJSONObject(key)
            if (obj != null) {
                val amount = parseDoubleOrNull(obj.opt("price")) ?: continue
                val title = str(obj.opt("title"))
                val fallbackLabel = title.ifBlank { key }
                items.add(
                    OrderFeeItem(
                        label = fallbackLabel,
                        amount = amount,
                        subtitle = if (title.isNotBlank() && fallbackLabel != title) title else ""
                    )
                )
            }
        }

        return ParsedPriceBundle(
            feeItems = items,
            goodsItems = goods,
            photoSpecTitle = photoSpecTitle
        )
    }

    private fun parseImgInfo(
        imgInfo: JSONObject?,
        bgName: String,
        photoSpecTitle: String
    ): Pair<List<OrderMediaGroup>, List<OrderUploadFile>> {
        if (imgInfo == null) return emptyList<OrderMediaGroup>() to emptyList()

        val groups = mutableListOf<OrderMediaGroup>()
        val uploads = mutableListOf<OrderUploadFile>()

        fun extractUrls(key: String): List<String> {
            val raw = imgInfo.opt(key) ?: return emptyList()
            val urls = mutableListOf<String>()
            when (raw) {
                is JSONArray -> {
                    for (i in 0 until raw.length()) {
                        val entry = raw.opt(i)
                        val urlStr = when (entry) {
                            is String -> entry
                            is JSONObject -> firstNonBlank(
                                str(entry.opt("url")),
                                str(entry.opt("image")),
                                str(entry.opt("src"))
                            )
                            else -> ""
                        }
                        val resolved = resolveMediaUrl(urlStr)
                        if (resolved.isNotBlank()) urls.add(resolved)
                    }
                }
                is String -> {
                    raw.split(",", ";", "\n")
                        .map { resolveMediaUrl(it) }
                        .filter { it.isNotBlank() }
                        .forEach { urls.add(it) }
                }
            }
            return urls
        }

        fun addGroup(key: String, title: String, badge: (Int) -> String, subtitle: String = "") {
            val urls = extractUrls(key)
            if (urls.isNotEmpty()) {
                groups.add(
                    OrderMediaGroup(
                        key = key,
                        title = title,
                        badgeText = badge(urls.size),
                        subtitle = subtitle,
                        imageUrls = urls
                    )
                )
            }
        }

        addGroup("write", "在线填写", badge = { "${it} 张" })
        addGroup("img", "手写拍照", badge = { "${it} 张" })
        addGroup(
            key = "photo",
            title = "冲洗照片",
            badge = { "${it} 张" },
            subtitle = photoSpecTitle
        )
        addGroup(
            key = "color",
            title = "彩印截图",
            badge = { count -> "共 ${count} 张 · ${ceil(count / 3.0).toInt()} 组" },
            subtitle = "每 3 张为一组排版"
        )
        addGroup("card", "寄明信片", badge = { "${it} 张" })
        addGroup("physical", "实物图片", badge = { "${it} 张" })

        val uploadUrls = extractUrls("upload")
        uploadUrls.forEachIndexed { idx, url ->
            val fileName = when {
                idx == 0 && bgName.isNotBlank() -> bgName
                else -> url.substringAfterLast('/').substringBefore('?').ifBlank { "上传文件 ${idx + 1}" }
            }
            uploads.add(
                OrderUploadFile(
                    name = fileName,
                    url = url,
                    isImage = IMAGE_EXT_REGEX.containsMatchIn(url)
                )
            )
        }

        return groups to uploads
    }

    /**
     * Mirrors web helper W(f): formats 13-17 char tracking numbers into readable groups
     * e.g. "XB - 1566 - 8258 - 544".
     */
    fun formatGroupedTrackingNumber(raw: String): String {
        val f = raw.trim()
        val len = f.length
        if (len <= 2 || len >= 18) return ""
        val sb = StringBuilder(f.substring(0, 2))
        var cursor = 2
        if (len > 6) {
            cursor = 6
            sb.append(" - ").append(f.substring(2, 6))
        }
        if (len > 10) {
            cursor = 10
            sb.append(" - ").append(f.substring(6, 10))
        }
        if (len > 13) {
            cursor = 13
            sb.append(" - ").append(f.substring(10, 13))
        }
        if (cursor < len) {
            sb.append(" - ").append(f.substring(cursor, len))
        }
        return sb.toString()
    }

    fun resolveMediaUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return ""
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> {
                // Keep http for youjixin.asia (allowed in network_security_config); upgrade other hosts to https
                val host = trimmed.removePrefix("http://").substringBefore('/').substringBefore(':').lowercase(Locale.ROOT)
                if (host == "youjixin.asia" || host.endsWith(".youjixin.asia")) {
                    trimmed
                } else {
                    "https://" + trimmed.removePrefix("http://")
                }
            }
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "${OrderApiClient.BASE_ORIGIN}$trimmed"
            else -> "${OrderApiClient.BASE_ORIGIN}/$trimmed"
        }
    }

    private fun resolveOrderTypeLabel(orderType: String, orderName: String): String {
        return when (orderType) {
            "write" -> "在线写信"
            "pen" -> "钢笔代写"
            "hand" -> "手写拍照"
            "upload" -> "文件上传"
            "shop" -> "商城订单"
            "card" -> "寄明信片"
            else -> orderName.ifBlank { "寄信订单" }
        }
    }

    private fun buildCombinedAddress(addrObj: JSONObject?, prefix: String): String {
        if (addrObj == null) return ""
        val parts = listOf(
            str(addrObj.opt("${prefix}province")),
            str(addrObj.opt("${prefix}city")),
            str(addrObj.opt("${prefix}district")),
            str(addrObj.opt("${prefix}address"))
        ).filter { it.isNotBlank() }
        return parts.joinToString("")
    }

    private fun formatDateTimeField(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val numeric = trimmed.toLongOrNull()
            ?: trimmed.toDoubleOrNull()?.takeIf { it.isFinite() && it == kotlin.math.floor(it) }?.toLong()
        if (numeric != null) {
            if (numeric <= 0L) return ""
            val epochMs = when {
                numeric in 100_000_000L..99_999_999_999L -> numeric * 1000L
                numeric in 100_000_000_000L..99_999_999_999_999L -> numeric
                else -> return trimmed
            }
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply {
                timeZone = TimeZone.getTimeZone("Asia/Shanghai")
            }
            return formatter.format(Date(epochMs))
        }
        return trimmed
    }

    private fun formatMoneyValue(raw: Any?): String {
        val num = parseDoubleOrNull(raw) ?: return str(raw)
        return String.format(Locale.CHINA, "%.2f", num)
    }

    private fun preserveMultilineText(raw: Any?): String {
        if (raw == null || raw === JSONObject.NULL) return ""
        val text = raw.toString()
        if (text.trim().equals("null", ignoreCase = true)) return ""
        return text.trim('\r', '\n')
    }

    private fun firstNonBlank(vararg values: String): String {
        for (value in values) {
            if (value.isNotBlank()) return value.trim()
        }
        return ""
    }

    private fun str(value: Any?): String {
        if (value == null || value === JSONObject.NULL) return ""
        val s = value.toString().trim()
        return if (s.equals("null", ignoreCase = true)) "" else s
    }

    private fun parseDoubleOrNull(value: Any?): Double? {
        if (value == null || value === JSONObject.NULL) return null
        return when (value) {
            is Number -> value.toDouble().takeIf { it.isFinite() }
            else -> value.toString().trim().toDoubleOrNull()?.takeIf { it.isFinite() }
        }
    }
}
