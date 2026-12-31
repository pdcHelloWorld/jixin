package com.example.data

import com.example.model.AiHubActionType
import com.example.model.AiHubAnalyticsRequest
import com.example.model.AiHubTargetTab
import com.example.model.AnalyticsTimePreset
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

data class ParsedAiHubCommand(
    val actionType: AiHubActionType,
    val targetTab: AiHubTargetTab,
    val answerMarkdown: String,
    val intent: NlOrderQueryIntent,
    val phoneTailOverride: String?,
    val analyticsRequest: AiHubAnalyticsRequest?
)

/**
 * Pure-JVM privacy sanitizer, prompt builder, structured JSON intent parser,
 * and deterministic on-device order filter & AI Hub command engine.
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
    private val PHONE_TAIL_REGEX = Regex("""(?:手机?尾号|尾号|后四位|后4位)[:：\s是设为用]*(\d{4})(?!\d)""")
    private val CLOCK_RANGE_REGEX = Regex(
        """(今天|昨天|前天)?\s*(凌晨|早上|上午|中午|下午|傍晚|晚上)?\s*(\d{1,2})(?:[:：点时](\d{1,2}|半)?)\s*(?:分)?\s*(?:到|至|~|-|—)\s*(今天|昨天|前天)?\s*(凌晨|早上|上午|中午|下午|傍晚|晚上)?\s*(\d{1,2})(?:[:：点时](\d{1,2}|半)?)\s*(?:分)?"""
    )
    private val CLOCK_BOUND_REGEX = Regex(
        """(今天|昨天|前天)?\s*(凌晨|早上|上午|中午|下午|傍晚|晚上)?\s*(\d{1,2})(?:点|时|:|：)(?:(\d{1,2})分?|半)?\s*(以前|之前|前|以内|以后|之后|后|起)?"""
    )
    private val STRICT_MIN_PRICE_REGEX = Regex("""(?:大于|超过|高于|多于|不止|高于)\s*¥?\s*(\d+(?:\.\d{1,2})?)\s*元?""")
    private val INCLUSIVE_MIN_PRICE_REGEX = Regex("""(?:不低于|至少|满|满额|以上)\s*¥?\s*(\d+(?:\.\d{1,2})?)\s*元?|¥?\s*(\d+(?:\.\d{1,2})?)\s*元?(?:及以上|以上|起)""")
    private val STRICT_MAX_PRICE_REGEX = Regex("""(?:小于|低于|少于|不足|未满)\s*¥?\s*(\d+(?:\.\d{1,2})?)\s*元?""")
    private val INCLUSIVE_MAX_PRICE_REGEX = Regex("""(?:不超过|最多|以内|以下)\s*¥?\s*(\d+(?:\.\d{1,2})?)\s*元?|¥?\s*(\d+(?:\.\d{1,2})?)\s*元?(?:及以下|以下|以内)""")
    private val CLOCK_HM_PARSE_REGEX = Regex("""^(\d{1,2}):(\d{2})$""")

    const val ANALYTICS_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的资深运营数据分析助手。业务核心负责区域为「广东和广西」，其余为「非广东和广西」。" +
            "你只会收到完全脱敏的聚合统计指标（不含任何个人信息）。" +
            "请用简洁、克制、专业的中文 Markdown 输出经营简报与异常解读，严格基于提供的数据，不要编造不存在的数字。" +
            "建议包含：### 核心概览、### 区域与结构观察、### 异常与波动提示、### 简短行动建议（总字数控制在 320 字以内，善用加粗数字和短列表）。"

    const val NL_QUERY_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的本地订单智能查询解析助手。你只会收到脱敏后的当前已加载订单汇总统计和用户的脱敏提问。" +
            "不要编造订单姓名、手机号或单号，绝对不要在 answerMarkdown 中猜测或声称最终筛选命中的单数（例如不要写“共1单”“命中X单”），因为精确单数由手机本地计算并展示。" +
            "核心负责区域是「广东和广西」（对应枚举 GUANGDONG_GUANGXI）。" +
            "请严格只返回一个合法 JSON 对象，字段如下：\n" +
            "{\n" +
            "  \"answerMarkdown\": \"简明说明解析出的筛选规则，不编造命中单数，不超过80字\",\n" +
            "  \"provinceScope\": \"KEEP | ALL | GUANGDONG_GUANGXI | NON_GUANGDONG_GUANGXI | SPECIFIC\",\n" +
            "  \"specificProvinces\": [\"广西\"],\n" +
            "  \"orderTypeKeywords\": [\"钢笔\"],\n" +
            "  \"statusKeywords\": [],\n" +
            "  \"minPrice\": null,\n" +
            "  \"minPriceExclusive\": false,\n" +
            "  \"maxPrice\": null,\n" +
            "  \"maxPriceExclusive\": false,\n" +
            "  \"dateRange\": \"NONE | TODAY | YESTERDAY | LAST_6H | LAST_12H | LAST_24H | LAST_3_DAYS | LAST_7_DAYS\",\n" +
            "  \"startDateTime\": null,\n" +
            "  \"endDateTime\": null,\n" +
            "  \"beforeTime\": null,\n" +
            "  \"afterTime\": null,\n" +
            "  \"sortBy\": \"DEFAULT | PRICE_DESC | PRICE_ASC | TIME_DESC | TIME_ASC\",\n" +
            "  \"applyFilter\": true,\n" +
            "  \"localKeywordHint\": \"\"\n" +
            "}\n" +
            "规则：\n" +
            "1. 仅指定某省份时 provinceScope 设 SPECIFIC，specificProvinces 填简称（如 [\"广西\"]）。\n" +
            "2. 提到「广东和广西」「两广」设 GUANGDONG_GUANGXI；「非广东和广西」设 NON_GUANGDONG_GUANGXI；「全部/全国」设 ALL。\n" +
            "3. 提到「钢笔」「代写」填 [\"钢笔\"]；「在线填写」「在线」填 [\"在线\"]；「手写」「拍照」填 [\"手写\"]；「上传」「文件」填 [\"上传\"]。\n" +
            "4. 只有用户明确提到要筛状态时才填 statusKeywords（如 [\"待发货\"] 或 [\"已发货\"]），否则留空 []，不要凭当前所在标签擅自填充。\n" +
            "5. 「大于5元」「超过20元」设 minPrice=5/20 且 minPriceExclusive=true；「满20元」「20元以上」设 minPriceExclusive=false。「小于/低于」设 maxPriceExclusive=true。\n" +
            "6. 提到具体钟点（如「2点前」「下午2点前」「9点到12点」「昨天14点后」），请输出北京时间 startDateTime/endDateTime（格式 yyyy-MM-dd HH:mm）或 beforeTime/afterTime（格式 HH:mm）。\n" +
            "7. 若仅是统计问答无需筛选列表，applyFilter 设 false。"

    const val AI_HUB_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的 AI 智能中心指令路由器。你只会收到脱敏后的当前已加载订单汇总与用户脱敏指令。" +
            "绝对不要编造姓名、手机号、单号，也不要在 answerMarkdown 中猜测筛选后的具体单数（精确结果由本地引擎计算）。" +
            "支持 4 类 actionType：\n" +
            "- SEARCH_ORDERS：精细自然语言找单/筛选订单（支持钟点边界、严格大于/小于金额、省份、类型、状态、排序）。\n" +
            "- BATCH_TRACK_LOGISTICS：精细自然语言批量查物流（如“查昨天广西钢笔单的物流”“查一下已发货订单物流，尾号1234”）。若用户指定了4位手机尾号，填入 phoneTailOverride；没说填 null。\n" +
            "- OPEN_ANALYTICS：发起数据分析请求（如“分析近7天广东和广西订单并生成简报”“看本月数据分析”）。\n" +
            "- STATS_QA：仅做汇总统计问答，不跳转不筛选。\n" +
            "请严格只返回一个合法 JSON 对象：\n" +
            "{\n" +
            "  \"actionType\": \"SEARCH_ORDERS | BATCH_TRACK_LOGISTICS | OPEN_ANALYTICS | STATS_QA\",\n" +
            "  \"targetTab\": \"CURRENT | PENDING_SHIPMENT | RECENT_SHIPPED | BOTH\",\n" +
            "  \"answerMarkdown\": \"简短说明将要执行的动作或统计回答，不编造命中单数，不超过90字\",\n" +
            "  \"provinceScope\": \"KEEP | ALL | GUANGDONG_GUANGXI | NON_GUANGDONG_GUANGXI | SPECIFIC\",\n" +
            "  \"specificProvinces\": [],\n" +
            "  \"orderTypeKeywords\": [],\n" +
            "  \"statusKeywords\": [],\n" +
            "  \"minPrice\": null,\n" +
            "  \"minPriceExclusive\": false,\n" +
            "  \"maxPrice\": null,\n" +
            "  \"maxPriceExclusive\": false,\n" +
            "  \"dateRange\": \"NONE | TODAY | YESTERDAY | LAST_6H | LAST_12H | LAST_24H | LAST_3_DAYS | LAST_7_DAYS\",\n" +
            "  \"startDateTime\": null,\n" +
            "  \"endDateTime\": null,\n" +
            "  \"beforeTime\": null,\n" +
            "  \"afterTime\": null,\n" +
            "  \"sortBy\": \"DEFAULT | PRICE_DESC | PRICE_ASC | TIME_DESC | TIME_ASC\",\n" +
            "  \"applyFilter\": true,\n" +
            "  \"localKeywordHint\": \"\",\n" +
            "  \"phoneTailOverride\": null,\n" +
            "  \"analyticsPreset\": \"TODAY | YESTERDAY | LAST_3_DAYS | LAST_7_DAYS | LAST_30_DAYS | THIS_MONTH | LAST_3_MONTHS | LAST_6_MONTHS | LAST_1_YEAR\",\n" +
            "  \"autoGenerateBriefing\": false,\n" +
            "  \"followUpQuestion\": \"\"\n" +
            "}\n" +
            "注意：\n" +
            "1. 批量查物流默认从已发货订单排查，targetTab 设 RECENT_SHIPPED。\n" +
            "2. 提到「待发货」「未发货」设 targetTab=PENDING_SHIPMENT；提到「已发货」「寄出」设 RECENT_SHIPPED；没说明时设 BOTH（AI 中心会同时展示两边命中结果）。\n" +
            "3. 只有用户明确提到要筛状态时才填 statusKeywords，不要擅自填充。\n" +
            "4. 具体钟点如「2点前」「下午2点前」必须输出 startDateTime/endDateTime 或 beforeTime/afterTime。"

    fun sanitizeText(input: String): String {
        if (input.isBlank()) return ""
        var out = input
        out = MOBILE_PHONE_REGEX.replace(out, "[已脱敏手机]")
        out = LANDLINE_PHONE_REGEX.replace(out, "[已脱敏电话]")
        out = WAYBILL_LIKE_REGEX.replace(out, "[已脱敏单号]")
        out = DETAILED_ADDRESS_REGEX.replace(out) { match ->
            val v = match.value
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

    fun extractPhoneTailOverride(rawQuery: String): String? {
        val match = PHONE_TAIL_REGEX.find(rawQuery) ?: return null
        return match.groupValues[1].takeIf { it.length == 4 && it.all(Char::isDigit) }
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
        val todayYmd = BeijingTime.formatFullDateTime(nowMs)
        val digest = buildLocalOrdersDigest(orders)
        return """
            |当前时间（北京时间）：$todayYmd
            |当前所在标签：$currentTabLabel
            |当前顶部地区视图：$currentScopeLabel
            |已加载订单脱敏汇总：
            |$digest
            |
            |用户查询：$safeQuery
            |请严格返回 JSON。
        """.trimMargin()
    }

    fun buildAiHubCommandPrompt(
        userQuery: String,
        currentTabLabel: String,
        currentScopeLabel: String,
        defaultPhoneTail: String,
        pendingOrders: List<OrderItem>,
        shippedOrders: List<OrderItem>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val safeQuery = sanitizeText(userQuery)
        val nowText = BeijingTime.formatFullDateTime(nowMs)
        val pendingDigest = if (pendingOrders.isEmpty()) "无已加载订单" else buildLocalOrdersDigest(pendingOrders)
        val shippedDigest = if (shippedOrders.isEmpty()) "无已加载订单" else buildLocalOrdersDigest(shippedOrders)
        return """
            |当前时间（北京时间）：$nowText
            |当前页面标签：$currentTabLabel
            |当前顶部地区视图：$currentScopeLabel
            |默认物流查询手机尾号：$defaultPhoneTail
            |【待发货】脱敏汇总：
            |$pendingDigest
            |
            |【近两天已发货】脱敏汇总：
            |$shippedDigest
            |
            |用户指令：$safeQuery
            |请严格返回 JSON。
        """.trimMargin()
    }

    fun parseNlQueryResponse(
        rawText: String,
        rawUserQuery: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): Result<ParsedNlQueryResponse> {
        return runCatching {
            val cleaned = stripJsonFence(rawText)
            val json = JSONObject(cleaned)
            val answer = json.optString("answerMarkdown", "").trim()
                .ifBlank { "已完成筛选条件解析，精确命中结果见下方。" }
            val intent = parseIntentFromJson(json, nowMs)
            val enriched = if (rawUserQuery.isNotBlank()) {
                enrichIntentFromRawQuery(rawUserQuery, intent, nowMs)
            } else {
                intent
            }
            ParsedNlQueryResponse(
                answerMarkdown = answer,
                intent = enriched
            )
        }
    }

    fun parseAiHubCommandResponse(
        rawText: String,
        rawUserQuery: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<ParsedAiHubCommand> {
        return runCatching {
            val cleaned = stripJsonFence(rawText)
            val json = JSONObject(cleaned)
            val actionType = AiHubActionType.fromApi(json.optString("actionType"))
            val targetTab = AiHubTargetTab.fromApi(json.optString("targetTab"))
            val answer = json.optString("answerMarkdown", "").trim()
                .ifBlank { "已完成指令解析，精确结果见下方。" }
            val baseIntent = parseIntentFromJson(json, nowMs)
            val enrichedIntent = enrichIntentFromRawQuery(rawUserQuery, baseIntent, nowMs)

            // Prefer explicit tail in raw user text so user intent is never lost
            val explicitTail = extractPhoneTailOverride(rawUserQuery)
                ?: json.optString("phoneTailOverride", "")
                    .filter { it.isDigit() }
                    .takeIf { it.length == 4 }

            val analyticsRequest = if (actionType == AiHubActionType.OPEN_ANALYTICS) {
                val presetName = json.optString("analyticsPreset", "").trim().uppercase()
                val preset = AnalyticsTimePreset.entries.firstOrNull { it.name == presetName }
                    ?: inferAnalyticsPresetFromQuery(rawUserQuery)
                val analyticsRegion = if (enrichedIntent.provinceScope != NlProvinceScopeIntent.KEEP) {
                    enrichedIntent.provinceScope
                } else {
                    NlProvinceScopeIntent.fromApi(json.optString("analyticsRegionScope"))
                }
                AiHubAnalyticsRequest(
                    preset = preset,
                    regionScope = analyticsRegion,
                    specificProvinces = enrichedIntent.specificProvinces,
                    autoGenerateBriefing = json.optBoolean("autoGenerateBriefing", false) ||
                        rawUserQuery.contains("简报") || rawUserQuery.contains("总结") || rawUserQuery.contains("归因"),
                    followUpQuestion = json.optString("followUpQuestion", "").trim().take(120)
                )
            } else {
                null
            }

            ParsedAiHubCommand(
                actionType = actionType,
                targetTab = targetTab,
                answerMarkdown = answer,
                intent = enrichedIntent,
                phoneTailOverride = explicitTail,
                analyticsRequest = analyticsRequest
            )
        }
    }

    private fun parseIntentFromJson(json: JSONObject, nowMs: Long): NlOrderQueryIntent {
        val provinceScope = NlProvinceScopeIntent.fromApi(json.optString("provinceScope"))
        val specificProvinces = readStringArray(json.optJSONArray("specificProvinces"))
            .map { ChinaProvinces.shortName(it) }
            .filter { it.isNotBlank() && it != ChinaProvinces.UNKNOWN }
            .distinct()
        val orderTypeKeywords = readStringArray(json.optJSONArray("orderTypeKeywords"))
        val statusKeywords = readStringArray(json.optJSONArray("statusKeywords"))
        val minPrice = json.optDoubleOrNull("minPrice")?.takeIf { it >= 0.0 }
        val maxPrice = json.optDoubleOrNull("maxPrice")?.takeIf { it >= 0.0 }
        val minPriceExclusive = json.optBoolean("minPriceExclusive", false)
        val maxPriceExclusive = json.optBoolean("maxPriceExclusive", false)
        val dateRange = NlDateRangeIntent.fromApi(json.optString("dateRange"))
        val sortBy = NlOrderSortBy.fromApi(json.optString("sortBy"))
        val applyFilter = json.optBoolean("applyFilter", false)
        val localKeywordHint = json.optString("localKeywordHint", "").trim().take(24)

        val todayStart = BeijingTime.startOfDayMs(nowMs)
        val baseDayStart = when (dateRange) {
            NlDateRangeIntent.YESTERDAY -> todayStart - BeijingTime.DAY_MS
            else -> todayStart
        }

        var startTimeMs = parseDateTimeField(json.optString("startDateTime", ""))
        var endTimeMs = parseDateTimeField(json.optString("endDateTime", ""))

        val afterHm = parseClockHm(json.optString("afterTime", ""))
        val beforeHm = parseClockHm(json.optString("beforeTime", ""))
        if (startTimeMs == null && afterHm != null) {
            startTimeMs = baseDayStart + afterHm.first * BeijingTime.HOUR_MS + afterHm.second * 60_000L
        }
        if (endTimeMs == null && beforeHm != null) {
            endTimeMs = baseDayStart + beforeHm.first * BeijingTime.HOUR_MS + beforeHm.second * 60_000L
        }
        if (startTimeMs != null && endTimeMs == null && dateRange != NlDateRangeIntent.NONE) {
            val (_, rangeEnd) = resolveDateRangeBounds(dateRange, nowMs)
            endTimeMs = rangeEnd
        }
        if (endTimeMs != null && startTimeMs == null && (dateRange == NlDateRangeIntent.TODAY || dateRange == NlDateRangeIntent.YESTERDAY || dateRange == NlDateRangeIntent.NONE)) {
            startTimeMs = baseDayStart
        }

        val timeWindowLabel = if (startTimeMs != null || endTimeMs != null) {
            formatTimeWindowLabel(startTimeMs, endTimeMs, nowMs)
        } else {
            ""
        }

        return NlOrderQueryIntent(
            provinceScope = provinceScope,
            specificProvinces = specificProvinces,
            orderTypeKeywords = orderTypeKeywords,
            statusKeywords = statusKeywords,
            minPrice = minPrice,
            minPriceExclusive = minPriceExclusive,
            maxPrice = maxPrice,
            maxPriceExclusive = maxPriceExclusive,
            dateRange = dateRange,
            startTimeMs = startTimeMs,
            endTimeMs = endTimeMs,
            timeWindowLabel = timeWindowLabel,
            sortBy = sortBy,
            applyFilter = applyFilter,
            localKeywordHint = localKeywordHint
        )
    }

    /**
     * Deterministic local enrichment so fine-grained Beijing clock bounds ("2点前", "下午2点前")
     * and strict inequalities ("大于5元", "超过20元") always work reliably even when a lightweight
     * LLM omits optional JSON fields.
     */
    fun enrichIntentFromRawQuery(
        rawQuery: String,
        intent: NlOrderQueryIntent,
        nowMs: Long = System.currentTimeMillis()
    ): NlOrderQueryIntent {
        var result = intent

        // 1. Strict/inclusive price comparison operators
        STRICT_MIN_PRICE_REGEX.find(rawQuery)?.let { match ->
            val v = match.groupValues[1].toDoubleOrNull()
            if (v != null && (result.minPrice == null || kotlin.math.abs(result.minPrice!! - v) < 0.01)) {
                result = result.copy(minPrice = v, minPriceExclusive = true)
            }
        }
        if (!result.minPriceExclusive) {
            INCLUSIVE_MIN_PRICE_REGEX.find(rawQuery)?.let { match ->
                val v = (match.groupValues[1].ifBlank { match.groupValues[2] }).toDoubleOrNull()
                if (v != null && result.minPrice == null) {
                    result = result.copy(minPrice = v, minPriceExclusive = false)
                }
            }
        }
        STRICT_MAX_PRICE_REGEX.find(rawQuery)?.let { match ->
            val v = match.groupValues[1].toDoubleOrNull()
            if (v != null && (result.maxPrice == null || kotlin.math.abs(result.maxPrice!! - v) < 0.01)) {
                result = result.copy(maxPrice = v, maxPriceExclusive = true)
            }
        }
        if (!result.maxPriceExclusive) {
            INCLUSIVE_MAX_PRICE_REGEX.find(rawQuery)?.let { match ->
                val v = (match.groupValues[1].ifBlank { match.groupValues[2] }).toDoubleOrNull()
                if (v != null && result.maxPrice == null) {
                    result = result.copy(maxPrice = v, maxPriceExclusive = false)
                }
            }
        }

        // 2. Exact Beijing time-of-day bounds if AI omitted explicit bounds
        if (!result.hasExplicitTimeBounds) {
            val todayStart = BeijingTime.startOfDayMs(nowMs)
            val nowHour = BeijingTime.extractHourOfDay(nowMs, 12)
            val rangeMatch = CLOCK_RANGE_REGEX.find(rawQuery)
            if (rangeMatch != null) {
                val startDayWord = rangeMatch.groupValues[1]
                val startPeriod = rangeMatch.groupValues[2]
                val startRawH = rangeMatch.groupValues[3].toIntOrNull()
                val startMinToken = rangeMatch.groupValues[4]
                val endDayWord = rangeMatch.groupValues[5].ifBlank { startDayWord }
                val endPeriod = rangeMatch.groupValues[6].ifBlank { startPeriod }
                val endRawH = rangeMatch.groupValues[7].toIntOrNull()
                val endMinToken = rangeMatch.groupValues[8]

                if (startRawH != null && endRawH != null && startRawH in 0..23 && endRawH in 0..23) {
                    val sDay = resolveDayStartMs(startDayWord, result.dateRange, todayStart)
                    val eDay = resolveDayStartMs(endDayWord, result.dateRange, todayStart)
                    val sHour = resolveChineseHour(startRawH, startPeriod, nowHour)
                    val eHour = resolveChineseHour(endRawH, endPeriod, nowHour)
                    val sMin = parseMinuteToken(startMinToken)
                    val eMin = parseMinuteToken(endMinToken)
                    val sMs = sDay + sHour * BeijingTime.HOUR_MS + sMin * 60_000L
                    val eMs = eDay + eHour * BeijingTime.HOUR_MS + eMin * 60_000L
                    if (eMs >= sMs) {
                        result = result.copy(
                            startTimeMs = sMs,
                            endTimeMs = eMs,
                            timeWindowLabel = formatTimeWindowLabel(sMs, eMs, nowMs)
                        )
                    }
                }
            } else {
                val boundMatch = CLOCK_BOUND_REGEX.find(rawQuery)
                if (boundMatch != null) {
                    val dayWord = boundMatch.groupValues[1]
                    val period = boundMatch.groupValues[2]
                    val rawH = boundMatch.groupValues[3].toIntOrNull()
                    val minToken = boundMatch.groupValues[4]
                    val minText = if (boundMatch.value.contains("半")) "半" else minToken
                    val dirWord = boundMatch.groupValues[5]
                    if (rawH != null && rawH in 0..23 && (dirWord.isNotBlank() || period.isNotBlank() || boundMatch.value.contains("点") || boundMatch.value.contains(":"))) {
                        val dayStart = resolveDayStartMs(dayWord, result.dateRange, todayStart)
                        val hour24 = resolveChineseHour(rawH, period, nowHour)
                        val minute = parseMinuteToken(minText)
                        val targetMs = dayStart + hour24 * BeijingTime.HOUR_MS + minute * 60_000L
                        val isBefore = dirWord.contains("前") || dirWord == "以内"
                        val isAfter = dirWord.contains("后") || dirWord == "起"
                        if (isBefore) {
                            result = result.copy(
                                startTimeMs = dayStart,
                                endTimeMs = targetMs,
                                timeWindowLabel = formatTimeWindowLabel(dayStart, targetMs, nowMs)
                            )
                        } else if (isAfter) {
                            val dayEnd = dayStart + BeijingTime.DAY_MS - 1L
                            val effectiveEnd = minOf(dayEnd, if (dayStart == todayStart) maxOf(nowMs, targetMs) else dayEnd)
                            result = result.copy(
                                startTimeMs = targetMs,
                                endTimeMs = effectiveEnd,
                                timeWindowLabel = formatTimeWindowLabel(targetMs, effectiveEnd, nowMs)
                            )
                        }
                    }
                }
            }
        }

        // 3. Avoid redundant coarse "今天" label if exact time window already expresses it
        if (result.hasExplicitTimeBounds && result.timeWindowLabel.isBlank()) {
            result = result.copy(
                timeWindowLabel = formatTimeWindowLabel(result.startTimeMs, result.endTimeMs, nowMs)
            )
        }
        return result
    }

    private fun resolveDayStartMs(
        dayWord: String,
        fallbackRange: NlDateRangeIntent,
        todayStartMs: Long
    ): Long = when {
        dayWord == "前天" -> todayStartMs - 2L * BeijingTime.DAY_MS
        dayWord == "昨天" -> todayStartMs - BeijingTime.DAY_MS
        dayWord == "今天" -> todayStartMs
        fallbackRange == NlDateRangeIntent.YESTERDAY -> todayStartMs - BeijingTime.DAY_MS
        else -> todayStartMs
    }

    private fun resolveChineseHour(rawHour: Int, period: String, nowHour: Int): Int {
        if (rawHour >= 13) return rawHour.coerceIn(0, 23)
        return when (period) {
            "凌晨", "早上", "上午" -> if (rawHour == 12) 0 else rawHour
            "中午" -> if (rawHour in 1..6) rawHour + 12 else rawHour
            "下午", "傍晚", "晚上" -> if (rawHour in 1..11) rawHour + 12 else rawHour
            else -> {
                // Bare hour like "2点前" in Chinese daytime order workflows: 1..6 defaults to PM when now is >= 12:00
                if (rawHour in 1..6 && nowHour >= 12) rawHour + 12 else rawHour
            }
        }.coerceIn(0, 23)
    }

    private fun parseMinuteToken(token: String): Int = when (token) {
        "半" -> 30
        "" -> 0
        else -> token.toIntOrNull()?.coerceIn(0, 59) ?: 0
    }

    private fun parseDateTimeField(raw: String): Long? {
        val clean = raw.trim()
        if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null
        return BeijingTime.parseDateTimeMs(clean)
    }

    private fun parseClockHm(raw: String): Pair<Int, Int>? {
        val clean = raw.trim()
        if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null
        val m = CLOCK_HM_PARSE_REGEX.find(clean) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: return null
        return if (h in 0..23 && min in 0..59) h to min else null
    }

    private fun formatTimeWindowLabel(startMs: Long?, endMs: Long?, nowMs: Long): String {
        val todayStart = BeijingTime.startOfDayMs(nowMs)
        val yesterdayStart = todayStart - BeijingTime.DAY_MS

        fun dayPrefix(ms: Long): String {
            val dStart = BeijingTime.startOfDayMs(ms)
            return when (dStart) {
                todayStart -> "今天"
                yesterdayStart -> "昨天"
                else -> BeijingTime.formatMd(ms)
            }
        }

        return when {
            startMs != null && endMs != null -> {
                val sDay = BeijingTime.startOfDayMs(startMs)
                val eDay = BeijingTime.startOfDayMs(endMs)
                val isStartOfDay = startMs == sDay
                val isEndOfDay = endMs >= eDay + BeijingTime.DAY_MS - 60_000L
                val sHm = BeijingTime.formatHourMinute(startMs)
                val eHm = BeijingTime.formatHourMinute(endMs)
                when {
                    sDay == eDay && isStartOfDay -> "${dayPrefix(endMs)} ${eHm}前"
                    sDay == eDay && isEndOfDay -> "${dayPrefix(startMs)} ${sHm}后"
                    sDay == eDay -> "${dayPrefix(startMs)} $sHm-$eHm"
                    else -> "${dayPrefix(startMs)} $sHm ~ ${dayPrefix(endMs)} $eHm"
                }
            }
            endMs != null -> "${dayPrefix(endMs)} ${BeijingTime.formatHourMinute(endMs)}前"
            startMs != null -> "${dayPrefix(startMs)} ${BeijingTime.formatHourMinute(startMs)}后"
            else -> ""
        }
    }

    private fun inferAnalyticsPresetFromQuery(rawQuery: String): AnalyticsTimePreset = when {
        rawQuery.contains("今天") || rawQuery.contains("今日") -> AnalyticsTimePreset.TODAY
        rawQuery.contains("昨天") || rawQuery.contains("昨日") -> AnalyticsTimePreset.YESTERDAY
        rawQuery.contains("3天") || rawQuery.contains("三天") -> AnalyticsTimePreset.LAST_3_DAYS
        rawQuery.contains("30天") || rawQuery.contains("三十天") -> AnalyticsTimePreset.LAST_30_DAYS
        rawQuery.contains("本月") || rawQuery.contains("这个月") -> AnalyticsTimePreset.THIS_MONTH
        rawQuery.contains("3个月") || rawQuery.contains("三个月") || rawQuery.contains("季度") -> AnalyticsTimePreset.LAST_3_MONTHS
        rawQuery.contains("半年") -> AnalyticsTimePreset.LAST_6_MONTHS
        rawQuery.contains("一年") || rawQuery.contains("1年") || rawQuery.contains("全年") -> AnalyticsTimePreset.LAST_1_YEAR
        else -> AnalyticsTimePreset.LAST_7_DAYS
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
                val typeOk = intent.orderTypeKeywords.any { kw -> matchesOrderType(order, kw) }
                if (!typeOk) return@filter false
            }

            if (intent.statusKeywords.isNotEmpty()) {
                val statusOk = intent.statusKeywords.any { kw -> matchesOrderStatus(order, kw) }
                if (!statusOk) return@filter false
            }

            if (intent.minPrice != null) {
                val minOk = if (intent.minPriceExclusive) {
                    order.price > intent.minPrice + 1e-6
                } else {
                    order.price + 1e-6 >= intent.minPrice
                }
                if (!minOk) return@filter false
            }
            if (intent.maxPrice != null) {
                val maxOk = if (intent.maxPriceExclusive) {
                    order.price < intent.maxPrice - 1e-6
                } else {
                    order.price - 1e-6 <= intent.maxPrice
                }
                if (!maxOk) return@filter false
            }

            if (intent.hasExplicitTimeBounds) {
                val ts = order.createTimeMs ?: return@filter false
                if (intent.startTimeMs != null && ts < intent.startTimeMs) return@filter false
                if (intent.endTimeMs != null && ts > intent.endTimeMs) return@filter false
            } else if (intent.dateRange != NlDateRangeIntent.NONE) {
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

    private fun matchesOrderStatus(order: OrderItem, keyword: String): Boolean {
        val clean = keyword.trim()
        if (clean.isEmpty()) return true
        return when {
            clean.contains("待发") || clean.contains("未发") || clean == "待处理" ->
                order.isPending || order.statusName.contains(clean, ignoreCase = true)
            clean.contains("已发") || clean.contains("寄出") || clean == "发货" ->
                order.isShipped || order.statusName.contains(clean, ignoreCase = true)
            else -> order.statusName.contains(clean, ignoreCase = true)
        }
    }

    private fun matchesOrderType(order: OrderItem, keyword: String): Boolean {
        val clean = keyword.trim()
        if (clean.isEmpty()) return true
        val typeCode = order.orderType.trim().lowercase(Locale.ROOT)
        val haystack = "${order.orderTypeLabel} ${order.orderType}"
        if (haystack.contains(clean, ignoreCase = true)) return true
        return when {
            clean.contains("在线") -> typeCode == "write"
            clean.contains("钢笔") || clean.contains("代写") -> typeCode == "pen"
            clean.contains("手写") || clean.contains("拍照") -> typeCode == "hand"
            clean.contains("上传") || clean.contains("文件") -> typeCode == "upload"
            clean.contains("商城") -> typeCode == "shop"
            clean.contains("明信片") -> typeCode == "card"
            else -> false
        }
    }

    fun buildFilterChips(intent: NlOrderQueryIntent): List<String> {
        val chips = ArrayList<String>(8)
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
            val op = if (intent.minPriceExclusive) ">" else "≥"
            chips.add("金额 $op ¥${fmtPriceChip(intent.minPrice)}")
        }
        if (intent.maxPrice != null) {
            val op = if (intent.maxPriceExclusive) "<" else "≤"
            chips.add("金额 $op ¥${fmtPriceChip(intent.maxPrice)}")
        }
        if (intent.hasExplicitTimeBounds && intent.timeWindowLabel.isNotBlank()) {
            chips.add("时间: ${intent.timeWindowLabel}")
        } else if (intent.dateRange != NlDateRangeIntent.NONE) {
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
