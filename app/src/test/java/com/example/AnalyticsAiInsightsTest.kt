package com.example

import com.example.data.AnalyticsAiInsightsEngine
import com.example.model.AnalyticsQaMessage
import com.example.model.AnalyticsSummary
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTimeRanges
import com.example.model.AnalyticsUiState
import com.example.model.OrderItem
import com.example.model.StatusBreakdownItem
import com.example.util.BeijingTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsAiInsightsTest {

    private fun order(
        id: String,
        sender: String,
        receiver: String,
        province: String,
        price: Double,
        typeLabel: String,
        timeText: String,
        status: String = "已发货"
    ): OrderItem {
        val ms = BeijingTime.parseDateTimeMs(timeText)
        return OrderItem(
            id = id,
            orderNo = "ORD$id",
            senderName = sender,
            receiverName = receiver,
            createTimeText = timeText,
            createTimeMs = ms,
            province = province,
            price = price,
            statusName = status,
            orderStatusCode = if (status == "已发货") "2" else "1",
            isShipped = status == "已发货",
            isPending = status != "已发货",
            orderTypeLabel = typeLabel
        )
    }

    private fun sampleState(orders: List<OrderItem>): AnalyticsUiState {
        val start = BeijingTime.parseDateTimeMs("2026-12-20 00:00:00")!!
        val end = BeijingTime.parseDateTimeMs("2026-12-26 23:59:59")!!
        val total = orders.sumOf { it.price }
        val gd = orders.filter { it.province.contains("广东") || it.province.contains("广西") }
        val nonGd = orders.filterNot { it.province.contains("广东") || it.province.contains("广西") }
        val statuses = orders.groupingBy { it.statusName }.eachCount().entries.map { (k, cnt) ->
            val subAmt = orders.filter { it.statusName == k }.sumOf { it.price }
            StatusBreakdownItem(
                statusName = k,
                orderCount = cnt,
                totalAmount = subAmt,
                avgPrice = subAmt / cnt,
                shareFraction = cnt.toFloat() / orders.size.coerceAtLeast(1)
            )
        }
        return AnalyticsUiState(
            selectedTimeRange = AnalyticsTimeRanges.custom(start, end),
            summary = AnalyticsSummary(
                orderCount = orders.size,
                totalAmount = total,
                avgPrice = if (orders.isNotEmpty()) total / orders.size else 0.0,
                gdCount = gd.size,
                gdAmount = gd.sumOf { it.price },
                nonGdCount = nonGd.size,
                nonGdAmount = nonGd.sumOf { it.price },
                nationalOrderCount = orders.size,
                nationalTotalAmount = total,
                activeProvinceCount = orders.map { it.province }.distinct().size
            ),
            statusBreakdown = statuses
        )
    }

    @Test
    fun buildDeepSnapshot_exactMomMixAndRateAttributionAndZeroLeakage() {
        val prevOrders = listOf(
            order("p1", "张三丰", "李四海", "广东省", 10.0, "在线填写", "2026-12-13 10:00:00"),
            order("p2", "王小二", "赵六甲", "广东省", 10.0, "在线填写", "2026-12-14 10:00:00"),
            order("p3", "孙悟空", "猪八戒", "浙江省", 10.0, "在线填写", "2026-12-15 11:00:00"),
            order("p4", "林黛玉", "贾宝玉", "广西壮族自治区", 30.0, "钢笔代写", "2026-12-16 14:00:00")
        )
        val curOrders = listOf(
            order("c1", "陈独秀", "胡适之", "广东省", 12.0, "在线填写", "2026-12-20 09:00:00", "已发货"),
            order("c2", "陈独秀", "胡适之", "广东省", 12.0, "在线填写", "2026-12-21 09:30:00", "已发货"),
            order("c3", "周树人", "许广平", "广西壮族自治区", 35.0, "钢笔代写", "2026-12-22 20:00:00", "待发货"),
            order("c4", "周树人", "许广平", "广西壮族自治区", 35.0, "钢笔代写", "2026-12-23 20:15:00", "已完成"),
            order("c5", "钱学森", "蒋英", "江苏省", 35.0, "钢笔代写", "2026-12-24 20:45:00", "已发货"),
            order("c6", "邓稼先", "许鹿希", "浙江省", 55.0, "钢笔代写", "2026-12-25 15:00:00", "已退款")
        )

        val state = sampleState(curOrders)
        val snapshot = AnalyticsAiInsightsEngine.buildDeepSnapshot(state, curOrders, prevOrders)

        assertTrue(snapshot.hasExactPreviousPeriod)
        assertEquals(4, snapshot.prevOrderCount)
        assertEquals(50.0, snapshot.orderCountDeltaPct!!, 0.01)

        // Price mix attribution: prev avg = 60/4 = 15.0; cur avg = 184/6 = 30.6667
        val attr = snapshot.priceMixAttribution
        assertNotNull(attr)
        assertEquals(attr!!.totalAvgDelta, attr.mixEffect + attr.rateEffect, 0.001)
        assertTrue(attr.mixEffect > 0.0) // shifted heavily into higher-priced 钢笔代写
        assertTrue(attr.rateEffect > 0.0) // both types increased unit price

        // Repeat cohorts: in GD+GX, 陈独秀(2) and 周树人(2) are all repeats (100% repeat order share)
        assertEquals(100.0, snapshot.gdGxSenderCohort.repeatOrderSharePct, 0.01)
        assertEquals(0.0, snapshot.nonGdGxSenderCohort.repeatOrderSharePct, 0.01)

        // Hour rhythm: peak hour is 20时 (3 orders)
        assertEquals(20, snapshot.peakHours.first().first)
        assertEquals(3, snapshot.peakHours.first().second)

        // Check digest block privacy + content rules
        val digest = AnalyticsAiInsightsEngine.buildDigestBlock(state, snapshot)
        listOf("陈独秀", "胡适之", "周树人", "许广平", "钱学森", "邓稼先", "ORDc1").forEach { secret ->
            assertFalse("Digest leaked PII: $secret", digest.contains(secret))
        }
        // Must NOT contain shipping rate, backlog, overdue, or risk metrics in digest
        listOf("发货率", "积压", "超期", "风险").forEach { forbidden ->
            assertFalse("Digest contained forbidden metric: $forbidden", digest.contains(forbidden))
        }
        // Full status distribution MUST be retained
        assertTrue(digest.contains("全状态分布"))
        assertTrue(digest.contains("已发货"))
        assertTrue(digest.contains("待发货"))
        assertTrue(digest.contains("已完成"))
        assertTrue(digest.contains("已退款"))
    }

    @Test
    fun buildDeepSnapshot_withoutPrevCacheUsesInternalHalfComparison() {
        val curOrders = listOf(
            order("1", "甲", "乙", "广东省", 15.0, "在线填写", "2026-12-20 10:00:00"),
            order("2", "丙", "丁", "广东省", 15.0, "在线填写", "2026-12-21 10:00:00"),
            order("3", "戊", "己", "广西壮族自治区", 25.0, "钢笔代写", "2026-12-22 10:00:00"),
            order("4", "庚", "辛", "广东省", 28.0, "钢笔代写", "2026-12-24 10:00:00"),
            order("5", "壬", "癸", "广东省", 28.0, "钢笔代写", "2026-12-25 10:00:00"),
            order("6", "子", "丑", "广东省", 28.0, "钢笔代写", "2026-12-26 10:00:00")
        )
        val state = sampleState(curOrders)
        val snapshot = AnalyticsAiInsightsEngine.buildDeepSnapshot(state, curOrders, previousRawOrders = null)

        assertFalse(snapshot.hasExactPreviousPeriod)
        assertTrue(snapshot.halfComparisonAvailable)
        assertEquals(3, snapshot.firstHalfCount)
        assertEquals(3, snapshot.secondHalfCount)

        val digest = AnalyticsAiInsightsEngine.buildDigestBlock(state, snapshot)
        assertTrue(digest.contains("前半段"))
        assertTrue(digest.contains("后半段"))
    }

    @Test
    fun buildFollowUpUserPrompt_keepsOnlyLastFourCompletedTurns() {
        val curOrders = listOf(
            order("1", "甲", "乙", "广东省", 15.0, "在线填写", "2026-12-25 10:00:00")
        )
        val state = sampleState(curOrders).copy(
            selectedTimeRange = AnalyticsTimeRanges.forPreset(AnalyticsTimePreset.LAST_7_DAYS)
        )
        val snapshot = AnalyticsAiInsightsEngine.buildDeepSnapshot(state, curOrders, null)
        val history = (1..6).map { i ->
            AnalyticsQaMessage(
                id = i.toLong(),
                question = "历史问题$i",
                answerMarkdown = "历史回答$i"
            )
        } + AnalyticsQaMessage(id = 7L, question = "进行中问题", isLoading = true)

        val prompt = AnalyticsAiInsightsEngine.buildFollowUpUserPrompt(
            state = state,
            snapshot = snapshot,
            history = history,
            question = "两广和外省谁复购高"
        )
        assertFalse(prompt.contains("历史问题1"))
        assertFalse(prompt.contains("历史问题2"))
        assertFalse(prompt.contains("进行中问题"))
        assertTrue(prompt.contains("历史问题3"))
        assertTrue(prompt.contains("历史问题6"))
        assertTrue(prompt.contains("【用户当前追问】两广和外省谁复购高"))
    }
}
