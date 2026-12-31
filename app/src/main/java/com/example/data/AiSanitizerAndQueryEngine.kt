package com.example.data

import com.example.model.AnalyticsTrendGranularity
import com.example.model.AnalyticsUiState
import com.example.model.ChinaProvinces
import com.example.model.NlDateRangeIntent
import com.example.model.NlOrderQueryIntent
import com.example.model.NlOrderSortBy
import com.example.model.NlProvinceScopeIntent
import com.example.model.OrderItem
import com.example.util.BeijingTime
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ParsedNlQueryResponse(
    val answerMarkdown: String,
    val intent: NlOrderQueryIntent
)

/**
 * Pure-JVM privacy sanitizer, prompt builder, structured JSON intent parser,
 * and deterministic on-device order filter engine.
 *
 * Design invariant: personal names, phone numbers, detailed addresses, order numbers,
 * tracking numbers, tokens, and letter bodies NEVER leave the device.
 */
object AiSanitizerAndQueryEngine {

    private val MOBILE_PHONE_REGEX = Regex("""(?<!\d)1[3-9]\d[\s-]?\d{4}[\s-]?\d{4}(?!\d)""")
    private val LANDLINE_PHONE_REGEX = Regex("""(?<!\d)0\d{2,3}[\s-]?\d{7,8}(?!\d)""")
    private val WAYBILL_LIKE_REGEX = Regex("""(?<![A-Za-z0-9])(?:[A-Za-z]{2}\d{9}[A-Za-z]{2}|\d{13,20})(?![A-Za-z0-9])""")
    private val PROVINCE_PREFIX =
        """(?:(?:北京|天津|上海|重庆|河北|山西|辽宁|吉林|黑龙江|江苏|浙江|安徽|福建|江西|山东|河南|湖北|湖南|广东|海南|四川|贵州|云南|陕西|甘肃|青海|台湾|内蒙古|广西|西藏|宁夏|新疆|香港|澳门)(?:省|市|壮族自治区|回族自治区|维吾尔自治区|自治区|特别行政区))"""
    private val ADMIN_SEG = """[^\s，。；：、！？的在从到往和与及0-9号月日年帮我查找看问筛]"""
    private val STREET_SEG = """[^\s，。；：、！？的在从到往和与及]"""
    private val UNIT_SUFFIX = """(?:号|栋|幢|座|单元|楼|层|室|院|弄|组)"""
    // Matches district/street/building/room addresses without swallowing surrounding prose (e.g. "广东和广西昨天发往") or bare dates (e.g. "31号")
    private val DETAILED_ADDRESS_REGEX = Regex(
        """$PROVINCE_PREFIX?(?:${ADMIN_SEG}{1,6}市)?(?:${ADMIN_SEG}{1,8}(?:区|县|镇|乡|街道))(?:${STREET_SEG}{1,10}(?:大道|公路|路|街|巷|弄|村))?(?:[A-Za-z0-9#\-]{1,10}$UNIT_SUFFIX)*""" +
            """|(?:${STREET_SEG}{1,10}(?:大道|公路|路|街|巷|弄|村))(?:[A-Za-z0-9#\-]{1,10}$UNIT_SUFFIX)+""" +
            """|(?:[A-Za-z0-9#\-]{1,10}(?:栋|幢|座|单元|楼|层|室|院|弄|组))(?:[A-Za-z0-9#\-]{1,10}$UNIT_SUFFIX)*"""
    )
    private val CODE_FENCE_REGEX = Regex("""```(?:json)?\s*(.*?)\s*```""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    const val ANALYTICS_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的资深运营数据分析助手。业务核心负责区域为「广东和广西」，其余为「非广东和广西」。" +
            "你只会收到完全脱敏的聚合统计指标（不含任何个人信息）。" +
            "请用简洁、克制、专业的中文 Markdown 输出经营简报与异常解读，严格基于提供的数据，不要编造不存在的数字。" +
            "建议包含：### 核心概览、### 区域与结构观察、### 异常与波动提示、### 简短行动建议（总字数控制在 320 字以内，善用加粗数字和短列表）。"

    const val NL_QUERY_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的本地订单智能查询解析助手。你只会收到脱敏后的当前已加载订单汇总统计和用户的脱敏提问。" +
            "不要编造订单姓名、手机号或单号。核心负责区域是「广东和广西」（对应枚举 GUANGDONG_GUANGXI）。" +
            "请严格只返回一个合法 JSON 对象，字段如下：\n" +
            "{\n" +
            "  \"answerMarkdown\": \"简明中文回答，引用给定统计说明结论或筛选规则，不超过120字\",\n" +
            "  \"provinceScope\": \"KEEP | ALL | GUANGDONG_GUANGXI | NON_GUANGDONG_GUANGXI | SPECIFIC\",\n" +
            "  \"specificProvinces\": [\"广西\"],\n" +
            "  \"orderTypeKeywords\": [\"钢笔\"],\n" +
            "  \"statusKeywords\": [\"待发货\"],\n" +
            "  \"minPrice\": null,\n" +
            "  \"maxPrice\": null,\n" +
            "  \"dateRange\": \"NONE | TODAY | YESTERDAY | LAST_6H | LAST_12H | LAST_24H | LAST_3_DAYS | LAST_7_DAYS\",\n" +
            "  \"sortBy\": \"DEFAULT | PRICE_DESC | PRICE_ASC | TIME_DESC | TIME_ASC\",\n" +
            "  \"applyFilter\": true,\n" +
            "  \"localKeywordHint\": \"\"\n" +
            "}\n" +
            "注意：\n" +
            "1. 如果用户仅提问某特定省份（如只要广西、只要广东、只要浙江），provinceScope 设 SPECIFIC，specificProvinces 填简称数组（如 [\"广西\"]）。\n" +
            "2. 如果用户提到「广东和广西」「两广」，provinceScope 设 GUANGDONG_GUANGXI；提到「非广东和广西」「其他省份」，设 NON_GUANGDONG_GUANGXI；提到「全部/全国」，设 ALL。\n" +
            "3. 如果用户提到「钢笔」「代写」，orderTypeKeywords 填 [\"钢笔\"] 或 [\"代写\"]；提到「在线填写」「在线」，填 [\"在线\"]。\n" +
            "4. 若用户问题只是统计问答且不需要修改列表筛选，applyFilter 设为 false。\n" +
            "5. localKeywordHint 保持为空字符串，除非用户明确给出简短非隐私词。"

    fun sanitizeText(input: String): String {
        if (input.isBlank()) return ""
        var out = input
        out = MOBILE_PHONE_REGEX.replace(out, "[已脱敏手机]")
        out = LANDLINE_PHONE_REGEX.replace(out, "[已脱敏电话]")
        out = WAYBILL_LIKE_REGEX.replace(out, "[已脱敏单号]")
        out = DETAILED_ADDRESS_REGEX.replace(out) { match ->
            val v = match.value
            // Keep brief pure province/city tokens unless they carry street/room detail
            val hasStreetDetail = v.contains("路") || v.contains("街") || v.contains("巷") ||
                v.contains("弄") || v.contains("号") || v.contains("栋") || v.contains("幢") ||
                v.contains("座") || v.contains("单元") || v.contains("室") || v.contains("楼") ||
                v.contains("层") || v.contains("村") || v.contains("大道") || v.contains("镇") ||
                v.contains("区") || v.contains("县") || v.contains("街道")
            if (hasStreetDetail && v.length >= 4) "[已脱敏地址]" else v
        }
        return out.trim()
    }

    fun maskPartyName(rawName: String): String {
        val clean = rawName.trim()
        if (clean.isEmpty() || clean == "-") return "-"
        return "${clean.first()}*"
    }

    fun buildAnalyticsScopeSignature(state: AnalyticsUiState): String {
        return listOf(
            state.selectedTimeRange.preset.name,
            state.selectedTimeRange.startMs.toString(),
            state.selectedTimeRange.endMs.toString(),
            state.selectedRegion.displayLabel(),
            state.summary.orderCount.toString(),
            String.format(Locale.US, "%.2f", state.summary.totalAmount)
        ).joinToString("|")
    }

    fun buildAnalyticsBriefingPrompt(state: AnalyticsUiState): String {
        val s = state.summary
        val sb = StringBuilder()
        sb.appendLine("【统计口径】")
        sb.appendLine("- 时间范围：${state.selectedTimeRange.label}（${state.selectedTimeRange.spanDescription}，北京时间）")
        sb.appendLine("- 地区范围：${state.selectedRegion.displayLabel()}")
        sb.appendLine()
        sb.appendLine("【核心汇总】")
        sb.appendLine("- 当前筛选订单数：${s.orderCount} 单")
        sb.appendLine("- 当前筛选合计金额：¥${fmtMoney(s.totalAmount)}")
        sb.appendLine("- 当前筛选均价：¥${fmtMoney(s.avgPrice)}/单")
        sb.appendLine("- 活跃省份数：${s.activeProvinceCount}")
        val natCount = s.nationalOrderCount.coerceAtLeast(0)
        val gdShare = if (natCount > 0) (s.gdCount * 100.0 / natCount) else 0.0
        val nonGdShare = if (natCount > 0) (s.nonGdCount * 100.0 / natCount) else 0.0
        sb.appendLine("- 同周期全国总单量：$natCount 单，总金额：¥${fmtMoney(s.nationalTotalAmount)}")
        sb.appendLine("- 广东和广西：${s.gdCount} 单（${fmtPct(gdShare)}%），¥${fmtMoney(s.gdAmount)}")
        sb.appendLine("- 非广东和广西：${s.nonGdCount} 单（${fmtPct(nonGdShare)}%），¥${fmtMoney(s.nonGdAmount)}")

        if (state.statusBreakdown.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【订单状态分布】")
            state.statusBreakdown.take(8).forEach { item ->
                sb.appendLine(
                    "- ${item.statusName}：${item.orderCount} 单（${fmtPct(item.shareFraction * 100.0)}%），" +
                        "¥${fmtMoney(item.totalAmount)}，均价 ¥${fmtMoney(item.avgPrice)}"
                )
            }
        }

        if (state.provinceBreakdown.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【省份分布 Top 12】")
            state.provinceBreakdown.take(12).forEach { item ->
                sb.appendLine(
                    "- ${item.shortName}：${item.orderCount} 单（${fmtPct(item.shareFraction * 100.0)}%），" +
                        "¥${fmtMoney(item.totalAmount)}，均价 ¥${fmtMoney(item.avgPrice)}"
                )
            }
        }

        if (state.trendBuckets.isNotEmpty()) {
            val granLabel = when (state.trendGranularity) {
                AnalyticsTrendGranularity.HOURLY -> "按小时"
                AnalyticsTrendGranularity.DAILY -> "按日"
                AnalyticsTrendGranularity.MONTHLY -> "按月"
            }
            sb.appendLine()
            sb.appendLine("【趋势序列（$granLabel，仅保留最近最多 31 个点）】")
            state.trendBuckets.takeLast(31).forEach { b ->
                sb.appendLine("- ${b.fullLabel}：${b.orderCount} 单，¥${fmtMoney(b.totalAmount)}")
            }
        }

        sb.appendLine()
        sb.append("请输出经营简报与异常解读。")
        return sanitizeText(sb.toString())
    }

    /**
     * Builds a strictly anonymized aggregate digest of currently loaded orders.
     * Zero personal names, phones, addresses, order numbers, or tracking numbers are included.
     */
    fun buildLocalOrdersDigest(orders: List<OrderItem>): String {
        if (orders.isEmpty()) return "当前无已加载订单。"
        val count = orders.size
        val totalAmount = orders.sumOf { it.price }
        val avgPrice = totalAmount / count
        val minPrice = orders.minOf { it.price }
        val maxPrice = orders.maxOf { it.price }

        val gdCount = orders.count { ChinaProvinces.isGuangdong(it.province) }
        val gxCount = orders.count { ChinaProvinces.isGuangxi(it.province) }
        val otherCount = count - gdCount - gxCount

        val provinceTop = orders.groupingBy { ChinaProvinces.shortName(it.province) }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(10)
            .joinToString("，") { "${it.key} ${it.value}单" }

        val statusSummary = orders.groupingBy { it.statusName.trim().ifBlank { "其他" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
            .joinToString("，") { "${it.key} ${it.value}单" }

        val typeSummary = orders.groupingBy { it.orderTypeLabel.trim().ifBlank { "未标注类型" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
            .joinToString("，") { "${it.key} ${it.value}单" }

        val timestamps = orders.mapNotNull { it.createTimeMs }
        val dateRangeText = if (timestamps.isNotEmpty()) {
            "${BeijingTime.formatShortDateMinute(timestamps.min())} ~ ${BeijingTime.formatShortDateMinute(timestamps.max())}"
        } else {
            "未知"
        }

        val sb = StringBuilder()
        sb.appendLine("- 总单数：$count 单，合计 ¥${fmtMoney(totalAmount)}，均价 ¥${fmtMoney(avgPrice)}")
        sb.appendLine("- 单价区间：¥${fmtMoney(minPrice)} ~ ¥${fmtMoney(maxPrice)}")
        sb.appendLine("- 广东：$gdCount 单，广西：$gxCount 单，其他省份：$otherCount 单")
        sb.appendLine("- 时间跨度：$dateRangeText")
        sb.appendLine("- 省份分布：$provinceTop")
        sb.appendLine("- 状态分布：$statusSummary")
        sb.appendLine("- 订单类型：$typeSummary")
        return sb.toString().trim()
    }

    fun buildNlOrderQueryPrompt(
        userQuery: String,
        currentTabLabel: String,
        currentScopeLabel: String,
        orders: List<OrderItem>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val safeQuery = sanitizeText(userQuery)
        val todayYmd = BeijingTime.formatYmd(nowMs)
        val digest = buildLocalOrdersDigest(orders)
        return """
            |当前日期（北京时间）：$todayYmd
            |当前所在标签：$currentTabLabel
            |当前顶部地区视图：$currentScopeLabel
            |已加载订单脱敏汇总：
            |$digest
            |
            |用户查询：$safeQuery
            |请严格返回 JSON。
        """.trimMargin()
    }

    fun parseNlQueryResponse(rawText: String): Result<ParsedNlQueryResponse> {
        return runCatching {
            val cleaned = stripJsonFence(rawText)
            val json = JSONObject(cleaned)
            val answer = json.optString("answerMarkdown", "").trim()
                .ifBlank { "已完成查询意图解析，请查看下方筛选结果。" }
            val provinceScope = NlProvinceScopeIntent.fromApi(json.optString("provinceScope"))
            val specificProvinces = readStringArray(json.optJSONArray("specificProvinces"))
                .map { ChinaProvinces.shortName(it) }
                .filter { it.isNotBlank() && it != ChinaProvinces.UNKNOWN }
                .distinct()
            val orderTypeKeywords = readStringArray(json.optJSONArray("orderTypeKeywords"))
            val statusKeywords = readStringArray(json.optJSONArray("statusKeywords"))
            val minPrice = json.optDoubleOrNull("minPrice")?.takeIf { it >= 0.0 }
            val maxPrice = json.optDoubleOrNull("maxPrice")?.takeIf { it >= 0.0 }
            val dateRange = NlDateRangeIntent.fromApi(json.optString("dateRange"))
            val sortBy = NlOrderSortBy.fromApi(json.optString("sortBy"))
            val applyFilter = json.optBoolean("applyFilter", false)
            val localKeywordHint = json.optString("localKeywordHint", "").trim().take(24)

            val intent = NlOrderQueryIntent(
                provinceScope = provinceScope,
                specificProvinces = specificProvinces,
                orderTypeKeywords = orderTypeKeywords,
                statusKeywords = statusKeywords,
                minPrice = minPrice,
                maxPrice = maxPrice,
                dateRange = dateRange,
                sortBy = sortBy,
                applyFilter = applyFilter,
                localKeywordHint = localKeywordHint
            )
            ParsedNlQueryResponse(
                answerMarkdown = answer,
                intent = intent
            )
        }
    }

    fun applyIntentLocally(
        orders: List<OrderItem>,
        intent: NlOrderQueryIntent,
        nowMs: Long = System.currentTimeMillis()
    ): List<OrderItem> {
        var result = orders.filter { order ->
            val normProv = ChinaProvinces.normalize(order.province)
            val shortProv = ChinaProvinces.shortName(normProv)

            val provinceOk = when (intent.provinceScope) {
                NlProvinceScopeIntent.KEEP, NlProvinceScopeIntent.ALL -> true
                NlProvinceScopeIntent.GUANGDONG_GUANGXI ->
                    normProv == ChinaProvinces.GUANGDONG || normProv == ChinaProvinces.GUANGXI
                NlProvinceScopeIntent.NON_GUANGDONG_GUANGXI ->
                    normProv != ChinaProvinces.GUANGDONG && normProv != ChinaProvinces.GUANGXI
                NlProvinceScopeIntent.SPECIFIC -> {
                    if (intent.specificProvinces.isEmpty()) true
                    else intent.specificProvinces.any { target ->
                        val targetShort = ChinaProvinces.shortName(target)
                        shortProv == targetShort || normProv.contains(targetShort)
                    }
                }
            }
            if (!provinceOk) return@filter false

            if (intent.orderTypeKeywords.isNotEmpty()) {
                val typeHaystack = "${order.orderTypeLabel} ${order.orderType}"
                if (intent.orderTypeKeywords.none { kw -> typeHaystack.contains(kw, ignoreCase = true) }) {
                    return@filter false
                }
            }

            if (intent.statusKeywords.isNotEmpty()) {
                if (intent.statusKeywords.none { kw -> order.statusName.contains(kw, ignoreCase = true) }) {
                    return@filter false
                }
            }

            if (intent.minPrice != null && order.price + 1e-6 < intent.minPrice) {
                return@filter false
            }
            if (intent.maxPrice != null && order.price - 1e-6 > intent.maxPrice) {
                return@filter false
            }

            if (intent.dateRange != NlDateRangeIntent.NONE) {
                val ts = order.createTimeMs ?: return@filter false
                val (startMs, endMs) = resolveDateRangeBounds(intent.dateRange, nowMs)
                if (ts < startMs || ts > endMs) return@filter false
            }

            if (intent.localKeywordHint.isNotBlank()) {
                val kw = intent.localKeywordHint
                val hit = order.senderName.contains(kw, ignoreCase = true) ||
                    order.receiverName.contains(kw, ignoreCase = true) ||
                    order.orderNo.contains(kw, ignoreCase = true) ||
                    order.orderTypeLabel.contains(kw, ignoreCase = true) ||
                    order.statusName.contains(kw, ignoreCase = true) ||
                    shortProv.contains(kw, ignoreCase = true)
                if (!hit) return@filter false
            }

            true
        }

        result = when (intent.sortBy) {
            NlOrderSortBy.DEFAULT -> result
            NlOrderSortBy.PRICE_DESC -> result.sortedByDescending { it.price }
            NlOrderSortBy.PRICE_ASC -> result.sortedBy { it.price }
            NlOrderSortBy.TIME_DESC -> result.sortedByDescending { it.createTimeMs ?: Long.MIN_VALUE }
            NlOrderSortBy.TIME_ASC -> result.sortedBy { it.createTimeMs ?: Long.MAX_VALUE }
        }
        return result
    }

    fun buildFilterChips(intent: NlOrderQueryIntent): List<String> {
        val chips = ArrayList<String>(6)
        when (intent.provinceScope) {
            NlProvinceScopeIntent.ALL -> chips.add("地区: 全部")
            NlProvinceScopeIntent.GUANGDONG_GUANGXI -> chips.add("地区: 广东和广西")
            NlProvinceScopeIntent.NON_GUANGDONG_GUANGXI -> chips.add("地区: 非广东和广西")
            NlProvinceScopeIntent.SPECIFIC -> if (intent.specificProvinces.isNotEmpty()) {
                chips.add("省份: ${intent.specificProvinces.joinToString("/")}")
            }
            NlProvinceScopeIntent.KEEP -> Unit
        }
        if (intent.orderTypeKeywords.isNotEmpty()) {
            chips.add("类型: ${intent.orderTypeKeywords.joinToString("/")}")
        }
        if (intent.statusKeywords.isNotEmpty()) {
            chips.add("状态: ${intent.statusKeywords.joinToString("/")}")
        }
        if (intent.minPrice != null) {
            chips.add("金额 ≥ ¥${fmtPriceChip(intent.minPrice)}")
        }
        if (intent.maxPrice != null) {
            chips.add("金额 ≤ ¥${fmtPriceChip(intent.maxPrice)}")
        }
        if (intent.dateRange != NlDateRangeIntent.NONE) {
            chips.add("时间: ${intent.dateRange.label}")
        }
        if (intent.sortBy != NlOrderSortBy.DEFAULT) {
            chips.add("排序: ${intent.sortBy.label}")
        }
        if (intent.localKeywordHint.isNotBlank()) {
            chips.add("关键词: ${intent.localKeywordHint}")
        }
        return chips
    }

    private fun resolveDateRangeBounds(range: NlDateRangeIntent, nowMs: Long): Pair<Long, Long> {
        val todayStart = BeijingTime.startOfDayMs(nowMs)
        return when (range) {
            NlDateRangeIntent.TODAY -> todayStart to nowMs
            NlDateRangeIntent.YESTERDAY -> (todayStart - BeijingTime.DAY_MS) to (todayStart - 1L)
            NlDateRangeIntent.LAST_6H -> (nowMs - 6L * BeijingTime.HOUR_MS) to nowMs
            NlDateRangeIntent.LAST_12H -> (nowMs - 12L * BeijingTime.HOUR_MS) to nowMs
            NlDateRangeIntent.LAST_24H -> (nowMs - 24L * BeijingTime.HOUR_MS) to nowMs
            NlDateRangeIntent.LAST_3_DAYS -> (todayStart - 2L * BeijingTime.DAY_MS) to nowMs
            NlDateRangeIntent.LAST_7_DAYS -> (todayStart - 6L * BeijingTime.DAY_MS) to nowMs
            NlDateRangeIntent.NONE -> Long.MIN_VALUE to Long.MAX_VALUE
        }
    }

    private fun stripJsonFence(raw: String): String {
        val trimmed = raw.trim()
        val match = CODE_FENCE_REGEX.find(trimmed)
        if (match != null) {
            return match.groupValues[1].trim()
        }
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1)
        }
        return trimmed
    }

    private fun readStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val v = array.optString(i, "").trim()
            if (v.isNotEmpty() && !v.equals("null", ignoreCase = true)) {
                out.add(v)
            }
        }
        return out
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun fmtMoney(amount: Double): String = String.format(Locale.CHINA, "%.2f", amount)
    private fun fmtPct(pct: Double): String = String.format(Locale.CHINA, "%.1f", pct)
    private fun fmtPriceChip(amount: Double): String {
        return if (amount % 1.0 == 0.0) amount.toLong().toString()
        else String.format(Locale.CHINA, "%.2f", amount)
    }
}
