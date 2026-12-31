package com.example

import com.example.data.AiKeyCrypto
import com.example.data.AiSanitizerAndQueryEngine
import com.example.data.AiUsageStatsCalculator
import com.example.data.GeminiApiException
import com.example.data.GeminiDirectClient
import com.example.model.AiCallUsageMetadata
import com.example.model.AiErrorKind
import com.example.model.AiThinkingLevel
import com.example.model.AiUsageStats
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsSummary
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTimeRanges
import com.example.model.AnalyticsTrendGranularity
import com.example.model.AnalyticsUiState
import com.example.model.NlDateRangeIntent
import com.example.model.NlOrderQueryIntent
import com.example.model.NlOrderSortBy
import com.example.model.NlProvinceScopeIntent
import com.example.model.OrderItem
import com.example.model.ProvinceBreakdownItem
import com.example.model.StatusBreakdownItem
import com.example.model.TrendBucket
import com.example.util.BeijingTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.SocketTimeoutException
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class AiAssistantTest {

    @Test
    fun sanitizeText_masksPhonesWaybillsAndDetailedAddressesWhileKeepingProvinces() {
        val raw = "广东和广西昨天发往广东省广州市天河区体育西路101号3栋502室，联系13812345678或020-88886666，单号XA123456789CN和9988776655443322"
        val sanitized = AiSanitizerAndQueryEngine.sanitizeText(raw)

        assertFalse("Mobile must be masked", sanitized.contains("13812345678"))
        assertFalse("Landline must be masked", sanitized.contains("020-88886666"))
        assertFalse("EMS waybill must be masked", sanitized.contains("XA123456789CN"))
        assertFalse("Numeric waybill must be masked", sanitized.contains("9988776655443322"))
        assertFalse("Street detail must be masked", sanitized.contains("体育西路"))
        assertFalse("Room detail must be masked", sanitized.contains("502室"))
        assertTrue("Province context preserved", sanitized.contains("广东和广西"))

        val gxSanitized = AiSanitizerAndQueryEngine.sanitizeText("帮我查31号广西壮族自治区南宁市青秀区民族大道100号，以及广东省深圳市南山区科技园南区B座502室")
        assertTrue("Calendar day preserved", gxSanitized.contains("31号"))
        assertFalse("Guangxi street masked", gxSanitized.contains("民族大道"))
        assertFalse("Guangxi building number masked", gxSanitized.contains("100号"))
        assertFalse("Shenzhen district masked", gxSanitized.contains("科技园南区"))
        assertFalse("Shenzhen room masked", gxSanitized.contains("502室"))

        assertEquals("张*", AiSanitizerAndQueryEngine.maskPartyName("张三丰"))
        assertEquals("李*", AiSanitizerAndQueryEngine.maskPartyName(" 李四 "))
        assertEquals("-", AiSanitizerAndQueryEngine.maskPartyName(""))
        assertEquals("-", AiSanitizerAndQueryEngine.maskPartyName("-"))
    }

    @Test
    fun digestAndAnalyticsPrompt_neverLeakPersonalData() {
        val orders = listOf(
            OrderItem(
                id = "101",
                orderNo = "YX202612319999",
                senderName = "陈晓明",
                receiverName = "林小红",
                createTimeText = "2026-12-31 09:00:00",
                createTimeMs = BeijingTime.parseDateTimeMs("2026-12-31 09:00:00"),
                province = "广西壮族自治区",
                price = 28.5,
                statusName = "已发货",
                orderStatusCode = "3",
                isShipped = true,
                isPending = false,
                orderType = "pen",
                orderTypeLabel = "钢笔代写",
                listLogisticsNumbers = listOf("XA12345678944")
            )
        )

        val digest = AiSanitizerAndQueryEngine.buildLocalOrdersDigest(orders)
        assertFalse(digest.contains("陈晓明"))
        assertFalse(digest.contains("林小红"))
        assertFalse(digest.contains("YX202612319999"))
        assertFalse(digest.contains("XA12345678944"))
        assertTrue(digest.contains("广西：1 单"))
        assertTrue(digest.contains("钢笔代写"))

        val nowMs = BeijingTime.parseDateTimeMs("2026-12-31 15:00:00")!!
        val state = AnalyticsUiState(
            selectedTimeRange = AnalyticsTimeRanges.forPreset(AnalyticsTimePreset.TODAY, nowMs),
            selectedRegion = AnalyticsRegionFilter.Guangdong,
            trendGranularity = AnalyticsTrendGranularity.HOURLY,
            summary = AnalyticsSummary(
                orderCount = 12,
                totalAmount = 240.0,
                avgPrice = 20.0,
                gdCount = 8,
                gdAmount = 160.0,
                nonGdCount = 4,
                nonGdAmount = 80.0,
                nationalOrderCount = 12,
                nationalTotalAmount = 240.0,
                activeProvinceCount = 3
            ),
            statusBreakdown = listOf(StatusBreakdownItem("已发货", 9, 180.0, 20.0, 0.75f)),
            provinceBreakdown = listOf(ProvinceBreakdownItem("广东省", "广东", 5, 100.0, 20.0, 0.416f)),
            trendBuckets = listOf(TrendBucket("2026-12-31-09", "09", "09:00", 3, 60.0, 20.0))
        )

        val prompt = AiSanitizerAndQueryEngine.buildAnalyticsBriefingPrompt(state)
        assertTrue(prompt.contains("广东和广西"))
        assertTrue(prompt.contains("12 单"))
        assertTrue(prompt.contains("¥240.00"))
        assertTrue(prompt.contains("已发货"))
    }

    @Test
    fun parseNlQueryResponse_stripsMarkdownFenceAndClampsFields() {
        val fenced = """
            ```json
            {
              "answerMarkdown": "已筛选 **广西** 的钢笔代写订单。",
              "provinceScope": "SPECIFIC",
              "specificProvinces": ["广西壮族自治区", "广西", ""],
              "orderTypeKeywords": ["钢笔"],
              "statusKeywords": ["待发货"],
              "minPrice": 15,
              "maxPrice": -5,
              "dateRange": "YESTERDAY",
              "sortBy": "PRICE_DESC",
              "applyFilter": true,
              "localKeywordHint": ""
            }
            ```
        """.trimIndent()

        val parsed = AiSanitizerAndQueryEngine.parseNlQueryResponse(fenced).getOrThrow()
        assertEquals("已筛选 **广西** 的钢笔代写订单。", parsed.answerMarkdown)
        assertEquals(NlProvinceScopeIntent.SPECIFIC, parsed.intent.provinceScope)
        assertEquals(listOf("广西"), parsed.intent.specificProvinces)
        assertEquals(listOf("钢笔"), parsed.intent.orderTypeKeywords)
        assertEquals(listOf("待发货"), parsed.intent.statusKeywords)
        assertEquals(15.0, parsed.intent.minPrice!!, 0.001)
        assertNull("Negative maxPrice must be dropped", parsed.intent.maxPrice)
        assertEquals(NlDateRangeIntent.YESTERDAY, parsed.intent.dateRange)
        assertEquals(NlOrderSortBy.PRICE_DESC, parsed.intent.sortBy)
        assertTrue(parsed.intent.applyFilter)
    }

    @Test
    fun applyIntentLocally_filtersByProvinceTypePriceDateAndSorts() {
        val nowMs = BeijingTime.parseDateTimeMs("2026-12-31 14:00:00")!!
        val todayTs = BeijingTime.parseDateTimeMs("2026-12-31 10:00:00")!!
        val yesterdayTs = BeijingTime.parseDateTimeMs("2026-12-30 16:00:00")!!

        val orders = listOf(
            OrderItem(
                id = "1", orderNo = "O1", senderName = "A", receiverName = "B",
                createTimeText = "2026-12-31 10:00:00", createTimeMs = todayTs,
                province = "广东省", price = 12.0, statusName = "待发货",
                orderStatusCode = "2", isShipped = false, isPending = true,
                orderType = "write", orderTypeLabel = "在线填写"
            ),
            OrderItem(
                id = "2", orderNo = "O2", senderName = "C", receiverName = "D",
                createTimeText = "2026-12-31 10:30:00", createTimeMs = todayTs + 1800_000L,
                province = "广西壮族自治区", price = 25.0, statusName = "待发货",
                orderStatusCode = "2", isShipped = false, isPending = true,
                orderType = "pen", orderTypeLabel = "钢笔代写"
            ),
            OrderItem(
                id = "3", orderNo = "O3", senderName = "E", receiverName = "F",
                createTimeText = "2026-12-30 16:00:00", createTimeMs = yesterdayTs,
                province = "广西", price = 40.0, statusName = "待发货",
                orderStatusCode = "2", isShipped = false, isPending = true,
                orderType = "pen", orderTypeLabel = "钢笔代写"
            ),
            OrderItem(
                id = "4", orderNo = "O4", senderName = "G", receiverName = "H",
                createTimeText = "2026-12-31 11:00:00", createTimeMs = todayTs + 3600_000L,
                province = "浙江省", price = 50.0, statusName = "待发货",
                orderStatusCode = "2", isShipped = false, isPending = true,
                orderType = "pen", orderTypeLabel = "钢笔代写"
            )
        )

        val gdGxIntent = NlOrderQueryIntent(
            provinceScope = NlProvinceScopeIntent.GUANGDONG_GUANGXI,
            orderTypeKeywords = listOf("钢笔"),
            minPrice = 20.0,
            sortBy = NlOrderSortBy.PRICE_DESC,
            applyFilter = true
        )
        val matched = AiSanitizerAndQueryEngine.applyIntentLocally(orders, gdGxIntent, nowMs)
        assertEquals(listOf("3", "2"), matched.map { it.id })

        val chips = AiSanitizerAndQueryEngine.buildFilterChips(gdGxIntent)
        assertTrue(chips.contains("地区: 广东和广西"))
        assertTrue(chips.contains("类型: 钢笔"))
        assertTrue(chips.contains("金额 ≥ ¥20"))
        assertTrue(chips.contains("排序: 金额从高到低"))

        val yesterdayOnly = AiSanitizerAndQueryEngine.applyIntentLocally(
            orders,
            NlOrderQueryIntent(dateRange = NlDateRangeIntent.YESTERDAY),
            nowMs
        )
        assertEquals(listOf("3"), yesterdayOnly.map { it.id })
    }

    @Test
    fun usageStatsCalculator_rollsOverAtBeijing1600() {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val beforeResetDay1 = BeijingTime.parseDateTimeMs("2026-12-30 15:59:59")!!
            val atResetDay1 = BeijingTime.parseDateTimeMs("2026-12-30 16:00:00")!!
            val afterMidnightSameWindow = BeijingTime.parseDateTimeMs("2026-12-31 00:05:00")!!
            val beforeResetDay2 = BeijingTime.parseDateTimeMs("2026-12-31 15:59:59")!!
            val atResetDay2 = BeijingTime.parseDateTimeMs("2026-12-31 16:00:00")!!

            val s1 = AiUsageStatsCalculator.recordCall(
                current = AiUsageStats(),
                nowMs = beforeResetDay1,
                succeeded = true,
                usage = AiCallUsageMetadata(inputTokens = 50, outputTokens = 10, totalTokens = 60)
            )
            assertEquals("2026-12-29", s1.todayDateKey)
            assertEquals(1, s1.todayCalls)

            // 16:00 Beijing Time starts a fresh daily bucket
            val s2 = AiUsageStatsCalculator.recordCall(
                current = s1,
                nowMs = atResetDay1,
                succeeded = true,
                usage = AiCallUsageMetadata(inputTokens = 100, outputTokens = 50, totalTokens = 150)
            )
            assertEquals("2026-12-30", s2.todayDateKey)
            assertEquals(1, s2.todayCalls)
            assertEquals(2, s2.totalCalls)

            // Crossing Beijing midnight (00:05) must NOT reset todayCalls
            val s3 = AiUsageStatsCalculator.recordCall(
                current = s2,
                nowMs = afterMidnightSameWindow,
                succeeded = false,
                usage = AiCallUsageMetadata(inputTokens = 20, outputTokens = 0, totalTokens = 20)
            )
            assertEquals("2026-12-30", s3.todayDateKey)
            assertEquals(2, s3.todayCalls)
            assertEquals(3, s3.totalCalls)
            assertEquals(false, s3.lastCallSucceeded)

            // Still same bucket at 15:59:59 on next day
            assertEquals(2, AiUsageStatsCalculator.normalizeForToday(s3, beforeResetDay2).todayCalls)

            // Rolls over cleanly at 16:00:00 Beijing Time
            val s4 = AiUsageStatsCalculator.normalizeForToday(s3, atResetDay2)
            assertEquals("2026-12-31", s4.todayDateKey)
            assertEquals(0, s4.todayCalls)
            assertEquals(3, s4.totalCalls)
            assertEquals(170L, s4.totalInputTokens)
            assertEquals(60L, s4.totalOutputTokens)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun geminiDirectClient_buildsSpecCompliantBodyParsesThoughtPartsAndMapsErrors() {
        val requestJson = GeminiDirectClient.buildRequestBodyJson(
            systemInstruction = "sys",
            userPrompt = "hello",
            thinkingLevel = AiThinkingLevel.LOW,
            maxOutputTokens = 512,
            jsonOutput = true
        )
        val obj = JSONObject(requestJson)
        val genCfg = obj.getJSONObject("generationConfig")
        assertFalse(genCfg.has("temperature"))
        assertFalse(genCfg.has("topP"))
        assertFalse(genCfg.has("topK"))
        assertEquals("low", genCfg.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertEquals("application/json", genCfg.getString("responseMimeType"))
        assertEquals("user", obj.getJSONArray("contents").getJSONObject(0).getString("role"))
        assertTrue(GeminiDirectClient.ENDPOINT_URL.contains("gemini-3.5-flash-lite"))

        val responseJson = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    { "thought": true, "text": "internal reasoning must be skipped" },
                    { "text": "最终" },
                    { "text": "结果" }
                  ]
                }
              }],
              "usageMetadata": {
                "promptTokenCount": 42,
                "candidatesTokenCount": 18,
                "totalTokenCount": 60
              }
            }
        """.trimIndent()

        val (text, usage) = GeminiDirectClient.parseResponseJson(responseJson).getOrThrow()
        assertEquals("最终结果", text)
        assertEquals(42, usage.inputTokens)
        assertEquals(18, usage.outputTokens)
        assertEquals(60, usage.totalTokens)

        assertEquals(
            AiErrorKind.INVALID_KEY,
            GeminiDirectClient.mapHttpError(400, """{"error":{"message":"API key not valid"}}""").kind
        )
        assertEquals(AiErrorKind.INVALID_KEY, GeminiDirectClient.mapHttpError(401, "").kind)
        assertEquals(AiErrorKind.INVALID_KEY, GeminiDirectClient.mapHttpError(403, "").kind)
        assertEquals(AiErrorKind.INVALID_KEY, GeminiDirectClient.mapHttpError(404, "").kind)
        assertEquals(AiErrorKind.RATE_LIMITED, GeminiDirectClient.mapHttpError(429, "").kind)
        assertEquals(AiErrorKind.TIMEOUT_OR_UNREACHABLE, GeminiDirectClient.mapHttpError(503, "").kind)
        val timeoutMapped: GeminiApiException = GeminiDirectClient.mapThrowable(SocketTimeoutException("timeout"))
        assertEquals(AiErrorKind.TIMEOUT_OR_UNREACHABLE, timeoutMapped.kind)
    }

    @Test
    fun maskApiKey_obscuresMiddleCharacters() {
        assertEquals("", AiKeyCrypto.maskApiKey(""))
        assertEquals("••••••", AiKeyCrypto.maskApiKey("123456"))
        assertEquals("AI••••78", AiKeyCrypto.maskApiKey("AI123478"))
        assertEquals("AIza••••••9XYZ", AiKeyCrypto.maskApiKey("AIzaSyDummyKeyValueForTest9XYZ"))
    }
}
