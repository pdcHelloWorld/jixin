package com.example.data

import com.example.model.AnalyticsQaMessage
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsUiState
import com.example.model.ChinaProvinces
import com.example.model.OrderItem
import com.example.util.BeijingTime
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-JVM deep attribution insights engine for the Data Analytics AI assistant.
 *
 * Computes hidden cross-dimensional metrics that static charts do not display:
 * - Period-over-period deltas (exact previous window when cached, plus internal first-vs-second half momentum)
 * - Order type x region x price-mix attribution (separating mix shift vs unit price shift)
 * - Anonymized repeat-buyer & concentration cohorts (sender & receiver, GD+GX vs non-GD+GX)
 * - Price distribution bands, median & P90
 * - Weekday / hour rhythm patterns & top notable spike/dip dates (with type & region composition)
 * - Linear run-rate reference for monthly projection questions
 * - Full order status distribution (retained as requested)
 *
 * Design invariants:
 * - ZERO personal names, phones, addresses, order numbers, or waybills ever leave the device.
 * - ZERO shipping-rate, backlog, overdue-shipment, or risk commentary metrics are produced.
 */
object AnalyticsAiInsightsEngine {

    const val ANALYTICS_ATTRIBUTION_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的经营归因与交叉分析助手。核心负责区域为「广东和广西」，其余为「非广东和广西」。" +
            "你只会收到完全脱敏的聚合交叉指标（不含任何个人信息）。\n" +
            "严格规则：\n" +
            "1. 不要复述页面 KPI 卡片上已经一眼可见的总单数、总金额、均价或单纯区域占比——请重点解读“变化原因、类型交叉、复购与集中度、客单价结构、时段/星期规律”。\n" +
            "2. 绝对不要讨论「发货率」「待发货积压」「超期未发」「发货风险」或「哪里有风险」，也不要给风险预警。\n" +
            "3. 保留并客观参考全状态分布即可，不要评价发货快慢或催发建议。\n" +
            "4. 严格基于给定的本地精确计算数据作答，不要编造数字。若无完整上期数据，如实说明并改用前半期/后半期变化。\n" +
            "5. 使用简洁克制的中文 Markdown，善用加粗结论和短列表，控制在 300 字以内。" +
            "建议包含：### 变化归因、### 类型与客单拆解、### 复购与人群结构、### 时段规律与参考。"

    const val ANALYTICS_FOLLOWUP_SYSTEM_INSTRUCTION =
        "你是「邮信订单」的数据分析追问助手，核心负责区域为「广东和广西」，其余为「非广东和广西」。" +
            "你只会收到完全脱敏的本地精确交叉统计摘要与用户的脱敏问题。\n" +
            "严格规则：\n" +
            "1. 直接回答用户追问，给出明确结论和支撑数字，不要绕圈复述整个大盘 KPI。\n" +
            "2. 绝对不要讨论「发货率」「待发货积压」「超期未发」「发货风险」或「哪里有风险」。\n" +
            "3. 严格依据提供的数据计算与推理，若当前时间范围或缓存无法支撑某问题，直接简短说明需要切换到更长周期。\n" +
            "4. 输出简洁中文 Markdown，控制在 220 字以内。"

    data class CohortMetrics(
        val distinctCount: Int,
        val totalOrders: Int,
        val singleOrderUsers: Int,
        val twoToFourOrderUsers: Int,
        val fivePlusOrderUsers: Int,
        val repeatOrderCount: Int,
        val top5OrderCount: Int,
        val top10OrderCount: Int
    ) {
        val repeatOrderSharePct: Double
            get() = if (totalOrders > 0) repeatOrderCount * 100.0 / totalOrders else 0.0
        val repeatUserSharePct: Double
            get() = if (distinctCount > 0) (twoToFourOrderUsers + fivePlusOrderUsers) * 100.0 / distinctCount else 0.0
        val top5SharePct: Double
            get() = if (totalOrders > 0) top5OrderCount * 100.0 / totalOrders else 0.0
        val top10SharePct: Double
            get() = if (totalOrders > 0) top10OrderCount * 100.0 / totalOrders else 0.0
    }

    data class OrderTypeCrossStats(
        val label: String,
        val count: Int,
        val sharePct: Double,
        val totalAmount: Double,
        val avgPrice: Double,
        val gdGxCount: Int,
        val nonGdGxCount: Int
    ) {
        val gdGxSharePct: Double
            get() = if (count > 0) gdGxCount * 100.0 / count else 0.0
    }

    data class PriceMixAttribution(
        val totalAvgDelta: Double,
        val mixEffect: Double,
        val rateEffect: Double
    )

    data class DayProfile(
        val dateKey: String,
        val weekdayLabel: String,
        val count: Int,
        val amount: Double,
        val avgPrice: Double,
        val topTypeLabel: String,
        val gdGxSharePct: Double
    )

    data class DeepAnalyticsSnapshot(
        val hasExactPreviousPeriod: Boolean,
        val prevPeriodLabel: String,
        val prevOrderCount: Int,
        val prevTotalAmount: Double,
        val prevAvgPrice: Double,
        val orderCountDeltaPct: Double?,
        val amountDeltaPct: Double?,
        val avgPriceDelta: Double?,
        val prevTypeCounts: Map<String, Int>,
        val prevTypeAvgPrices: Map<String, Double>,
        val prevGdGxSharePct: Double?,
        val halfComparisonAvailable: Boolean,
        val firstHalfCount: Int,
        val secondHalfCount: Int,
        val firstHalfAvgPrice: Double,
        val secondHalfAvgPrice: Double,
        val firstHalfTypeCounts: Map<String, Int>,
        val secondHalfTypeCounts: Map<String, Int>,
        val typeCrossBreakdown: List<OrderTypeCrossStats>,
        val priceMixAttribution: PriceMixAttribution?,
        val senderCohort: CohortMetrics,
        val receiverCohort: CohortMetrics,
        val gdGxSenderCohort: CohortMetrics,
        val nonGdGxSenderCohort: CohortMetrics,
        val medianPrice: Double,
        val p90Price: Double,
        val priceBands: List<Pair<String, Int>>,
        val peakHours: List<Pair<Int, Int>>,
        val quietHours: List<Pair<Int, Int>>,
        val weekdayAvgOrders: List<Pair<String, Double>>,
        val weekdayAvgCount: Double?,
        val weekendAvgCount: Double?,
        val topSpikeDays: List<DayProfile>,
        val lowestActiveDays: List<DayProfile>,
        val recentDailyAvgOrders: Double,
        val recentDailyAvgAmount: Double,
        val recentDaysWindow: Int,
        val projected30DayOrders: Int,
        val projected30DayAmount: Double
    )

    fun buildDeepSnapshot(
        state: AnalyticsUiState,
        currentRawOrders: List<OrderItem>,
        previousRawOrders: List<OrderItem>?
    ): DeepAnalyticsSnapshot {
        val scopedCurrent = currentRawOrders.filter {
            ChinaProvinces.matchesFilter(it.province, state.selectedRegion)
        }
        val scopedPrev = previousRawOrders?.filter {
            ChinaProvinces.matchesFilter(it.province, state.selectedRegion)
        }

        // 1. Order type x region breakdown
        val typeCross = buildTypeCrossBreakdown(scopedCurrent)

        // 2. Period-over-period comparison (when exact cached previous period is available)
        val hasExactPrev = scopedPrev != null
        val prevCount = scopedPrev?.size ?: 0
        val prevAmount = scopedPrev?.sumOf { it.price } ?: 0.0
        val prevAvg = if (prevCount > 0) prevAmount / prevCount else 0.0
        val curCount = scopedCurrent.size
        val curAmount = scopedCurrent.sumOf { it.price }
        val curAvg = if (curCount > 0) curAmount / curCount else 0.0

        val prevTypeCounts = HashMap<String, Int>()
        val prevTypeAmounts = HashMap<String, Double>()
        var prevGdGx = 0
        scopedPrev?.forEach { o ->
            val label = resolveTypeLabel(o)
            prevTypeCounts[label] = (prevTypeCounts[label] ?: 0) + 1
            prevTypeAmounts[label] = (prevTypeAmounts[label] ?: 0.0) + o.price
            if (ChinaProvinces.isGuangdongOrGuangxi(o.province)) prevGdGx++
        }
        val prevTypeAvg = prevTypeCounts.mapValues { (k, c) ->
            if (c > 0) (prevTypeAmounts[k] ?: 0.0) / c else 0.0
        }
        val prevGdGxShare = if (prevCount > 0) prevGdGx * 100.0 / prevCount else null

        val countDeltaPct = if (hasExactPrev && prevCount > 0) (curCount - prevCount) * 100.0 / prevCount else null
        val amountDeltaPct = if (hasExactPrev && prevAmount > 0.0) (curAmount - prevAmount) * 100.0 / prevAmount else null
        val avgDelta = if (hasExactPrev && prevCount > 0 && curCount > 0) curAvg - prevAvg else null

        // 3. Internal first-half vs second-half comparison (always available for >=2 days & >=4 orders)
        val spanMs = state.selectedTimeRange.spanMs
        val halfAvailable = spanMs >= 2L * BeijingTime.DAY_MS && curCount >= 4
        var firstHalfCount = 0
        var firstHalfAmount = 0.0
        var secondHalfCount = 0
        var secondHalfAmount = 0.0
        val firstHalfTypes = HashMap<String, Int>()
        val firstHalfTypeAmt = HashMap<String, Double>()
        val secondHalfTypes = HashMap<String, Int>()
        val secondHalfTypeAmt = HashMap<String, Double>()
        if (halfAvailable) {
            val midMs = state.selectedTimeRange.startMs + spanMs / 2L
            for (o in scopedCurrent) {
                val ts = o.createTimeMs ?: continue
                val typeLabel = resolveTypeLabel(o)
                if (ts < midMs) {
                    firstHalfCount++
                    firstHalfAmount += o.price
                    firstHalfTypes[typeLabel] = (firstHalfTypes[typeLabel] ?: 0) + 1
                    firstHalfTypeAmt[typeLabel] = (firstHalfTypeAmt[typeLabel] ?: 0.0) + o.price
                } else {
                    secondHalfCount++
                    secondHalfAmount += o.price
                    secondHalfTypes[typeLabel] = (secondHalfTypes[typeLabel] ?: 0) + 1
                    secondHalfTypeAmt[typeLabel] = (secondHalfTypeAmt[typeLabel] ?: 0.0) + o.price
                }
            }
        }
        val firstAvg = if (firstHalfCount > 0) firstHalfAmount / firstHalfCount else 0.0
        val secondAvg = if (secondHalfCount > 0) secondHalfAmount / secondHalfCount else 0.0

        // Price mix-vs-rate decomposition (prefer exact MoM if both sides have orders; otherwise internal halves)
        val priceMixAttribution = when {
            hasExactPrev && prevCount >= 3 && curCount >= 3 -> computePriceMixAttribution(
                baseCounts = prevTypeCounts,
                baseAvgs = prevTypeAvg,
                curCounts = typeCross.associate { it.label to it.count },
                curAvgs = typeCross.associate { it.label to it.avgPrice }
            )
            halfAvailable && firstHalfCount >= 3 && secondHalfCount >= 3 -> computePriceMixAttribution(
                baseCounts = firstHalfTypes,
                baseAvgs = firstHalfTypes.mapValues { (k, c) -> if (c > 0) (firstHalfTypeAmt[k] ?: 0.0) / c else 0.0 },
                curCounts = secondHalfTypes,
                curAvgs = secondHalfTypes.mapValues { (k, c) -> if (c > 0) (secondHalfTypeAmt[k] ?: 0.0) / c else 0.0 }
            )
            else -> null
        }

        // 4. Anonymized repeat-buyer cohorts (name+province kept strictly in local memory!)
        val senderCohort = computeCohort(scopedCurrent) { it.senderName }
        val receiverCohort = computeCohort(scopedCurrent) { it.receiverName }
        // Cross-region sender repeat comparison across all current-period orders
        val gdGxSenderCohort = computeCohort(
            currentRawOrders.filter { ChinaProvinces.isGuangdongOrGuangxi(it.province) }
        ) { it.senderName }
        val nonGdGxSenderCohort = computeCohort(
            currentRawOrders.filter { !ChinaProvinces.isGuangdongOrGuangxi(it.province) }
        ) { it.senderName }

        // 5. Price distribution & percentiles
        val prices = scopedCurrent.map { it.price }.sorted()
        val medianPrice = percentile(prices, 0.50)
        val p90Price = percentile(prices, 0.90)
        val priceBands = buildPriceBands(prices)

        // 6. Hourly & weekday rhythm + notable spike/dip days
        val hourCounts = IntArray(24)
        val dayBuckets = HashMap<Long, MutableList<OrderItem>>()
        for (o in scopedCurrent) {
            val ts = o.createTimeMs ?: continue
            val hour = BeijingTime.extractHourOfDay(ts, 0)
            if (hour in 0..23) hourCounts[hour]++
            val dayKey = BeijingTime.dayBucketKey(ts)
            dayBuckets.getOrPut(dayKey) { ArrayList() }.add(o)
        }
        val activeHours = (0..23).map { it to hourCounts[it] }
        val peakHours = activeHours.filter { it.second > 0 }.sortedByDescending { it.second }.take(3)
        val quietHours = activeHours.filter { it.second > 0 }.sortedBy { it.second }.take(3)

        val dayProfiles = dayBuckets.entries.map { (_, dayOrders) ->
            val sampleTs = dayOrders.firstNotNullOfOrNull { it.createTimeMs } ?: 0L
            val dateKey = BeijingTime.formatYmd(sampleTs)
            val wd = BeijingTime.newCalendar(sampleTs).get(Calendar.DAY_OF_WEEK)
            val topType = dayOrders.groupingBy(::resolveTypeLabel).eachCount().maxByOrNull { it.value }?.key ?: "未标注"
            val gdShare = if (dayOrders.isNotEmpty()) {
                dayOrders.count { ChinaProvinces.isGuangdongOrGuangxi(it.province) } * 100.0 / dayOrders.size
            } else 0.0
            val sumAmt = dayOrders.sumOf { it.price }
            DayProfile(
                dateKey = dateKey,
                weekdayLabel = weekdayLabel(wd),
                count = dayOrders.size,
                amount = sumAmt,
                avgPrice = if (dayOrders.isNotEmpty()) sumAmt / dayOrders.size else 0.0,
                topTypeLabel = topType,
                gdGxSharePct = gdShare
            )
        }
        val topSpikeDays = dayProfiles.sortedByDescending { it.count }.take(3)
        val lowestActiveDays = if (dayProfiles.size > 3) {
            dayProfiles.sortedBy { it.count }.take(3)
        } else {
            emptyList()
        }

        // Weekday average orders (cover calendar days in range when span >= 7 days)
        val weekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val weekdayOrderSums = IntArray(7)
        val weekdayDayCounts = IntArray(7)
        val totalSpanDays = ((spanMs / BeijingTime.DAY_MS).toInt() + 1).coerceAtLeast(1)
        if (totalSpanDays >= 7) {
            val cal = BeijingTime.newCalendar(state.selectedTimeRange.startMs)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            var guard = 0
            while (cal.timeInMillis <= state.selectedTimeRange.endMs && guard < 400) {
                val idx = calendarWeekdayIndex(cal.get(Calendar.DAY_OF_WEEK))
                weekdayDayCounts[idx]++
                val bucketOrders = dayBuckets[BeijingTime.dayBucketKey(cal.timeInMillis)]
                weekdayOrderSums[idx] += bucketOrders?.size ?: 0
                cal.add(Calendar.DAY_OF_MONTH, 1)
                guard++
            }
        }
        val weekdayAvgs = if (totalSpanDays >= 7) {
            (0..6).map { i ->
                val avg = if (weekdayDayCounts[i] > 0) weekdayOrderSums[i].toDouble() / weekdayDayCounts[i] else 0.0
                weekdayLabels[i] to avg
            }
        } else {
            emptyList()
        }
        val wdDayTotal = (0..4).sumOf { weekdayDayCounts[it] }
        val weDayTotal = (5..6).sumOf { weekdayDayCounts[it] }
        val weekdayAvg = if (wdDayTotal > 0) (0..4).sumOf { weekdayOrderSums[it] }.toDouble() / wdDayTotal else null
        val weekendAvg = if (weDayTotal > 0) (5..6).sumOf { weekdayOrderSums[it] }.toDouble() / weDayTotal else null

        // 7. Recent linear run-rate reference (last up-to-7 active/calendar days)
        val recentDaysWindow = minOf(totalSpanDays, 7).coerceAtLeast(1)
        val recentCutoffMs = state.selectedTimeRange.endMs - recentDaysWindow * BeijingTime.DAY_MS
        val recentOrders = if (totalSpanDays <= 7) scopedCurrent else scopedCurrent.filter {
            (it.createTimeMs ?: 0L) >= recentCutoffMs
        }
        val effectiveRecentDays = if (state.selectedTimeRange.preset == AnalyticsTimePreset.TODAY) {
            val elapsedHours = ((state.selectedTimeRange.endMs - state.selectedTimeRange.startMs).toDouble() / BeijingTime.HOUR_MS)
                .coerceAtLeast(1.0)
            (elapsedHours / 24.0).coerceAtLeast(0.1)
        } else {
            recentDaysWindow.toDouble()
        }
        val dailyAvgOrders = recentOrders.size / effectiveRecentDays
        val dailyAvgAmount = recentOrders.sumOf { it.price } / effectiveRecentDays

        val prevLabel = when (state.selectedTimeRange.preset) {
            AnalyticsTimePreset.TODAY -> "昨日同时段"
            AnalyticsTimePreset.YESTERDAY -> "前日全天"
            else -> "前一周期"
        }

        return DeepAnalyticsSnapshot(
            hasExactPreviousPeriod = hasExactPrev,
            prevPeriodLabel = prevLabel,
            prevOrderCount = prevCount,
            prevTotalAmount = prevAmount,
            prevAvgPrice = prevAvg,
            orderCountDeltaPct = countDeltaPct,
            amountDeltaPct = amountDeltaPct,
            avgPriceDelta = avgDelta,
            prevTypeCounts = prevTypeCounts,
            prevTypeAvgPrices = prevTypeAvg,
            prevGdGxSharePct = prevGdGxShare,
            halfComparisonAvailable = halfAvailable,
            firstHalfCount = firstHalfCount,
            secondHalfCount = secondHalfCount,
            firstHalfAvgPrice = firstAvg,
            secondHalfAvgPrice = secondAvg,
            firstHalfTypeCounts = firstHalfTypes,
            secondHalfTypeCounts = secondHalfTypes,
            typeCrossBreakdown = typeCross,
            priceMixAttribution = priceMixAttribution,
            senderCohort = senderCohort,
            receiverCohort = receiverCohort,
            gdGxSenderCohort = gdGxSenderCohort,
            nonGdGxSenderCohort = nonGdGxSenderCohort,
            medianPrice = medianPrice,
            p90Price = p90Price,
            priceBands = priceBands,
            peakHours = peakHours,
            quietHours = quietHours,
            weekdayAvgOrders = weekdayAvgs,
            weekdayAvgCount = weekdayAvg,
            weekendAvgCount = weekendAvg,
            topSpikeDays = topSpikeDays,
            lowestActiveDays = lowestActiveDays,
            recentDailyAvgOrders = dailyAvgOrders,
            recentDailyAvgAmount = dailyAvgAmount,
            recentDaysWindow = recentDaysWindow,
            projected30DayOrders = (dailyAvgOrders * 30.0).toInt(),
            projected30DayAmount = dailyAvgAmount * 30.0
        )
    }

    fun buildBriefingUserPrompt(
        state: AnalyticsUiState,
        snapshot: DeepAnalyticsSnapshot
    ): String {
        val sb = StringBuilder()
        sb.appendLine(buildDigestBlock(state, snapshot))
        sb.appendLine()
        sb.append("请严格避免复述页面已知大盘总数，不要提及发货率、积压或风险；重点输出变化归因、类型与客单拆解、复购结构及规律参考。")
        return AiSanitizerAndQueryEngine.sanitizeText(sb.toString())
    }

    fun buildFollowUpUserPrompt(
        state: AnalyticsUiState,
        snapshot: DeepAnalyticsSnapshot,
        history: List<AnalyticsQaMessage>,
        question: String
    ): String {
        val safeQuestion = AiSanitizerAndQueryEngine.sanitizeText(question)
        val sb = StringBuilder()
        sb.appendLine(buildDigestBlock(state, snapshot))
        val completedHistory = history.filter { !it.isLoading && !it.answerMarkdown.isNullOrBlank() }.takeLast(4)
        if (completedHistory.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【最近追问上下文】")
            completedHistory.forEach { msg ->
                sb.appendLine("问：${AiSanitizerAndQueryEngine.sanitizeText(msg.question)}")
                sb.appendLine("答：${msg.answerMarkdown!!.take(180)}")
            }
        }
        sb.appendLine()
        sb.append("【用户当前追问】$safeQuestion")
        return AiSanitizerAndQueryEngine.sanitizeText(sb.toString())
    }

    fun buildDigestBlock(
        state: AnalyticsUiState,
        snapshot: DeepAnalyticsSnapshot
    ): String {
        val s = state.summary
        val sb = StringBuilder()
        sb.appendLine("【统计口径】${state.selectedTimeRange.label}（${state.selectedTimeRange.spanDescription}，北京时间） | 地区：${state.selectedRegion.displayLabel()}")
        sb.appendLine("【基础背景（仅作参考，简报请勿逐项复述）】单量=${s.orderCount}单，总额=¥${fmtMoney(s.totalAmount)}，均价=¥${fmtMoney(s.avgPrice)}；同周期全国=${s.nationalOrderCount}单（广东和广西=${s.gdCount}单，非广东和广西=${s.nonGdCount}单）")

        sb.appendLine()
        sb.appendLine("【周期变化（环比/内部动量）】")
        if (snapshot.hasExactPreviousPeriod) {
            val cntDelta = snapshot.orderCountDeltaPct?.let { fmtSignedPct(it) } ?: "基数为0"
            val amtDelta = snapshot.amountDeltaPct?.let { fmtSignedPct(it) } ?: "基数为0"
            val avgDelta = snapshot.avgPriceDelta?.let { fmtSignedMoney(it) } ?: "—"
            sb.appendLine("- 对比${snapshot.prevPeriodLabel}：单量 ${snapshot.prevOrderCount}→${s.orderCount}（$cntDelta），总额 ¥${fmtMoney(snapshot.prevTotalAmount)}→¥${fmtMoney(s.totalAmount)}（$amtDelta），均价 ¥${fmtMoney(snapshot.prevAvgPrice)}→¥${fmtMoney(s.avgPrice)}（$avgDelta）")
            snapshot.prevGdGxSharePct?.let { prevShare ->
                val curNat = s.nationalOrderCount.coerceAtLeast(1)
                val curShare = s.gdCount * 100.0 / curNat
                sb.appendLine("- 广东和广西占比变化：${fmtPct(prevShare)}% → ${fmtPct(curShare)}%（${fmtSignedPctPts(curShare - prevShare)}）")
            }
            if (snapshot.prevTypeCounts.isNotEmpty()) {
                val allLabels = (snapshot.prevTypeCounts.keys + snapshot.typeCrossBreakdown.map { it.label }).distinct()
                val curMap = snapshot.typeCrossBreakdown.associateBy { it.label }
                val deltaSummary = allLabels.joinToString("；") { lbl ->
                    val pc = snapshot.prevTypeCounts[lbl] ?: 0
                    val cc = curMap[lbl]?.count ?: 0
                    "$lbl $pc→${cc}单"
                }
                sb.appendLine("- 各类型单量变化：$deltaSummary")
            }
        } else if (snapshot.halfComparisonAvailable) {
            sb.appendLine("- （缓存未覆盖完整上期，改用当前周期前后半段对比）")
            sb.appendLine("- 前半段：${snapshot.firstHalfCount}单（均价¥${fmtMoney(snapshot.firstHalfAvgPrice)}） → 后半段：${snapshot.secondHalfCount}单（均价¥${fmtMoney(snapshot.secondHalfAvgPrice)}）")
            val allLabels = (snapshot.firstHalfTypeCounts.keys + snapshot.secondHalfTypeCounts.keys).distinct()
            val halfTypeLine = allLabels.joinToString("；") { lbl ->
                val fc = snapshot.firstHalfTypeCounts[lbl] ?: 0
                val sc = snapshot.secondHalfTypeCounts[lbl] ?: 0
                "$lbl $fc→${sc}单"
            }
            sb.appendLine("- 各类型前后半段：$halfTypeLine")
        } else {
            sb.appendLine("- 周期较短且未命中上期缓存，暂无环比对比。")
        }

        snapshot.priceMixAttribution?.let { attr ->
            sb.appendLine("- 均价变动拆解（总变动 ${fmtSignedMoney(attr.totalAvgDelta)}）：订单类型结构变化贡献 ${fmtSignedMoney(attr.mixEffect)}，各类型自身单价变化贡献 ${fmtSignedMoney(attr.rateEffect)}")
        }

        if (snapshot.typeCrossBreakdown.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【订单类型 × 区域交叉结构】")
            snapshot.typeCrossBreakdown.take(6).forEach { t ->
                sb.appendLine("- ${t.label}：${t.count}单（${fmtPct(t.sharePct)}%），¥${fmtMoney(t.totalAmount)}，均价¥${fmtMoney(t.avgPrice)}，其中广东和广西占 ${fmtPct(t.gdGxSharePct)}%")
            }
        }

        sb.appendLine()
        sb.appendLine("【客单价分布】中位数 ¥${fmtMoney(snapshot.medianPrice)}，P90 ¥${fmtMoney(snapshot.p90Price)}")
        val bandText = snapshot.priceBands.filter { it.second > 0 }.joinToString("，") { (label, cnt) ->
            val pct = if (s.orderCount > 0) cnt * 100.0 / s.orderCount else 0.0
            "$label ${cnt}单(${fmtPct(pct)}%)"
        }
        if (bandText.isNotEmpty()) sb.appendLine("- 价格带：$bandText")

        sb.appendLine()
        sb.appendLine("【脱敏复购与客户集中度分桶（不含姓名）】")
        sb.appendLine("- 寄件人（去重${snapshot.senderCohort.distinctCount}位）：1单 ${snapshot.senderCohort.singleOrderUsers}位 / 2-4单 ${snapshot.senderCohort.twoToFourOrderUsers}位 / 5单+ ${snapshot.senderCohort.fivePlusOrderUsers}位；复购订单占比 ${fmtPct(snapshot.senderCohort.repeatOrderSharePct)}%；Top5 集中度 ${fmtPct(snapshot.senderCohort.top5SharePct)}%，Top10 ${fmtPct(snapshot.senderCohort.top10SharePct)}%")
        sb.appendLine("- 收件人（去重${snapshot.receiverCohort.distinctCount}位）：复购订单占比 ${fmtPct(snapshot.receiverCohort.repeatOrderSharePct)}%；Top5 集中度 ${fmtPct(snapshot.receiverCohort.top5SharePct)}%")
        sb.appendLine("- 区域复购对比（寄件人）：广东和广西 ${fmtPct(snapshot.gdGxSenderCohort.repeatOrderSharePct)}%（复购人数占比${fmtPct(snapshot.gdGxSenderCohort.repeatUserSharePct)}%） vs 非广东和广西 ${fmtPct(snapshot.nonGdGxSenderCohort.repeatOrderSharePct)}%（复购人数占比${fmtPct(snapshot.nonGdGxSenderCohort.repeatUserSharePct)}%）")

        if (state.statusBreakdown.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【全状态分布（原样保留）】")
            state.statusBreakdown.take(8).forEach { st ->
                sb.appendLine("- ${st.statusName}：${st.orderCount}单（${fmtPct(st.shareFraction * 100.0)}%），¥${fmtMoney(st.totalAmount)}，均价¥${fmtMoney(st.avgPrice)}")
            }
        }

        if (state.provinceBreakdown.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("【省份 Top 8】")
            sb.appendLine(
                state.provinceBreakdown.take(8).joinToString("；") { p ->
                    "${p.shortName} ${p.orderCount}单/均价¥${fmtMoney(p.avgPrice)}"
                }
            )
        }

        sb.appendLine()
        sb.appendLine("【时段与星期规律（北京时间）】")
        if (snapshot.peakHours.isNotEmpty()) {
            sb.appendLine("- 下单波峰小时：${snapshot.peakHours.joinToString("、") { "${it.first}时(${it.second}单)" }}")
        }
        if (snapshot.quietHours.isNotEmpty()) {
            sb.appendLine("- 低谷有单小时：${snapshot.quietHours.joinToString("、") { "${it.first}时(${it.second}单)" }}")
        }
        if (snapshot.weekdayAvgOrders.isNotEmpty()) {
            sb.appendLine("- 星期日均：${snapshot.weekdayAvgOrders.joinToString("，") { "${it.first} ${String.format(Locale.CHINA, "%.1f", it.second)}" }}")
            if (snapshot.weekdayAvgCount != null && snapshot.weekendAvgCount != null) {
                sb.appendLine("- 工作日日均 ${String.format(Locale.CHINA, "%.1f", snapshot.weekdayAvgCount)}单 vs 周末日均 ${String.format(Locale.CHINA, "%.1f", snapshot.weekendAvgCount)}单")
            }
        }
        if (snapshot.topSpikeDays.isNotEmpty()) {
            sb.appendLine("- 最高波动日：${snapshot.topSpikeDays.joinToString("；") { "${it.dateKey}(${it.weekdayLabel}) ${it.count}单/均价¥${fmtMoney(it.avgPrice)}/主力${it.topTypeLabel}/两广${fmtPct(it.gdGxSharePct)}%" }}")
        }
        if (snapshot.lowestActiveDays.isNotEmpty()) {
            sb.appendLine("- 较低有单日：${snapshot.lowestActiveDays.joinToString("；") { "${it.dateKey}(${it.weekdayLabel}) ${it.count}单/均价¥${fmtMoney(it.avgPrice)}" }}")
        }

        sb.appendLine()
        sb.appendLine("【线性日均推算参考（仅作趋势参考）】按近${snapshot.recentDaysWindow}天日均 ${String.format(Locale.CHINA, "%.1f", snapshot.recentDailyAvgOrders)}单 / ¥${fmtMoney(snapshot.recentDailyAvgAmount)}，折合30天约 ${snapshot.projected30DayOrders}单 / ¥${fmtMoney(snapshot.projected30DayAmount)}")

        return sb.toString().trim()
    }

    private fun buildTypeCrossBreakdown(orders: List<OrderItem>): List<OrderTypeCrossStats> {
        if (orders.isEmpty()) return emptyList()
        val total = orders.size
        val acc = HashMap<String, Triple<Int, Double, Int>>() // count, amount, gdGxCount
        for (o in orders) {
            val label = resolveTypeLabel(o)
            val prev = acc[label] ?: Triple(0, 0.0, 0)
            val isGdGx = if (ChinaProvinces.isGuangdongOrGuangxi(o.province)) 1 else 0
            acc[label] = Triple(prev.first + 1, prev.second + o.price, prev.third + isGdGx)
        }
        return acc.entries
            .map { (label, t) ->
                OrderTypeCrossStats(
                    label = label,
                    count = t.first,
                    sharePct = t.first * 100.0 / total,
                    totalAmount = t.second,
                    avgPrice = if (t.first > 0) t.second / t.first else 0.0,
                    gdGxCount = t.third,
                    nonGdGxCount = t.first - t.third
                )
            }
            .sortedByDescending { it.count }
    }

    private fun computePriceMixAttribution(
        baseCounts: Map<String, Int>,
        baseAvgs: Map<String, Double>,
        curCounts: Map<String, Int>,
        curAvgs: Map<String, Double>
    ): PriceMixAttribution {
        val baseTotal = baseCounts.values.sum().coerceAtLeast(1).toDouble()
        val curTotal = curCounts.values.sum().coerceAtLeast(1).toDouble()
        val baseOverall = baseCounts.entries.sumOf { (k, c) -> (c / baseTotal) * (baseAvgs[k] ?: 0.0) }
        val curOverall = curCounts.entries.sumOf { (k, c) -> (c / curTotal) * (curAvgs[k] ?: 0.0) }
        val allTypes = baseCounts.keys + curCounts.keys
        var mixEffect = 0.0
        var rateEffect = 0.0
        for (t in allTypes) {
            val w0 = (baseCounts[t] ?: 0) / baseTotal
            val w1 = (curCounts[t] ?: 0) / curTotal
            val p0 = baseAvgs[t] ?: curAvgs[t] ?: 0.0
            val p1 = curAvgs[t] ?: baseAvgs[t] ?: 0.0
            mixEffect += (w1 - w0) * p0
            rateEffect += w1 * (p1 - p0)
        }
        return PriceMixAttribution(
            totalAvgDelta = curOverall - baseOverall,
            mixEffect = mixEffect,
            rateEffect = rateEffect
        )
    }

    private fun computeCohort(
        orders: List<OrderItem>,
        nameSelector: (OrderItem) -> String
    ): CohortMetrics {
        if (orders.isEmpty()) return CohortMetrics(0, 0, 0, 0, 0, 0, 0, 0)
        val counts = HashMap<Pair<String, String>, Int>()
        var validOrders = 0
        for (o in orders) {
            val clean = nameSelector(o).trim()
            if (clean.isEmpty() || clean == "-") continue
            val key = clean to ChinaProvinces.normalize(o.province)
            counts[key] = (counts[key] ?: 0) + 1
            validOrders++
        }
        if (counts.isEmpty()) return CohortMetrics(0, 0, 0, 0, 0, 0, 0, 0)
        var single = 0
        var twoToFour = 0
        var fivePlus = 0
        var repeatOrders = 0
        val sortedFreq = counts.values.sortedDescending()
        for (c in sortedFreq) {
            when {
                c <= 1 -> single++
                c <= 4 -> {
                    twoToFour++
                    repeatOrders += c
                }
                else -> {
                    fivePlus++
                    repeatOrders += c
                }
            }
        }
        return CohortMetrics(
            distinctCount = counts.size,
            totalOrders = validOrders,
            singleOrderUsers = single,
            twoToFourOrderUsers = twoToFour,
            fivePlusOrderUsers = fivePlus,
            repeatOrderCount = repeatOrders,
            top5OrderCount = sortedFreq.take(5).sum(),
            top10OrderCount = sortedFreq.take(10).sum()
        )
    }

    private fun buildPriceBands(sortedPrices: List<Double>): List<Pair<String, Int>> {
        var b1 = 0; var b2 = 0; var b3 = 0; var b4 = 0; var b5 = 0
        for (p in sortedPrices) {
            when {
                p < 10.0 -> b1++
                p < 20.0 -> b2++
                p < 30.0 -> b3++
                p < 50.0 -> b4++
                else -> b5++
            }
        }
        return listOf(
            "<¥10" to b1,
            "¥10-19" to b2,
            "¥20-29" to b3,
            "¥30-49" to b4,
            "≥¥50" to b5
        )
    }

    private fun percentile(sorted: List<Double>, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    private fun resolveTypeLabel(order: OrderItem): String {
        val raw = order.orderTypeLabel.trim()
        return if (raw.isNotEmpty()) raw else "未标注类型"
    }

    private fun calendarWeekdayIndex(calDayOfWeek: Int): Int = when (calDayOfWeek) {
        Calendar.MONDAY -> 0
        Calendar.TUESDAY -> 1
        Calendar.WEDNESDAY -> 2
        Calendar.THURSDAY -> 3
        Calendar.FRIDAY -> 4
        Calendar.SATURDAY -> 5
        else -> 6
    }

    private fun weekdayLabel(calDayOfWeek: Int): String = when (calDayOfWeek) {
        Calendar.MONDAY -> "周一"
        Calendar.TUESDAY -> "周二"
        Calendar.WEDNESDAY -> "周三"
        Calendar.THURSDAY -> "周四"
        Calendar.FRIDAY -> "周五"
        Calendar.SATURDAY -> "周六"
        else -> "周日"
    }

    private fun fmtMoney(amount: Double): String = String.format(Locale.CHINA, "%.2f", amount)
    private fun fmtSignedMoney(delta: Double): String =
        if (delta >= 0) "+¥${fmtMoney(delta)}" else "-¥${fmtMoney(abs(delta))}"
    private fun fmtPct(pct: Double): String = String.format(Locale.CHINA, "%.1f", pct)
    private fun fmtSignedPct(pct: Double): String =
        if (pct >= 0) "+${fmtPct(pct)}%" else "${fmtPct(pct)}%"
    private fun fmtSignedPctPts(pts: Double): String =
        if (pts >= 0) "+${fmtPct(pts)}个百分点" else "${fmtPct(pts)}个百分点"
}
