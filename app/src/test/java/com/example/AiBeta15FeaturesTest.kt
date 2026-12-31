package com.example

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.AiSanitizerAndQueryEngine
import com.example.data.AiUsageStatsCalculator
import com.example.data.QiniuChatClient
import com.example.model.AiErrorKind
import com.example.model.AiHubActionType
import com.example.model.AiHubAnalyticsRequest
import com.example.model.AiHubEntry
import com.example.model.AiHubTargetTab
import com.example.model.AiHubUiState
import com.example.model.AiProvider
import com.example.model.AiProviderKeyState
import com.example.model.AiSettingsState
import com.example.model.AiUsageStats
import com.example.model.AnalyticsTimePreset
import com.example.model.NlProvinceScopeIntent
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.ui.AiHubScreen
import com.example.ui.components.AiAssistantSettingsCard
import com.example.ui.components.FloatingLiquidOrderTabBar
import com.example.ui.theme.YouxinOrdersTheme
import com.example.util.BeijingTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class AiBeta15FeaturesTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun order(
        id: String,
        province: String,
        price: Double,
        time: String,
        statusName: String = "已支付",
        isPending: Boolean = true,
        isShipped: Boolean = false,
        orderType: String = "write",
        orderTypeLabel: String = "在线填写"
    ): OrderItem = OrderItem(
        id = id,
        orderNo = "YX$id",
        senderName = "测试寄件人",
        receiverName = "测试收件人",
        createTimeText = time,
        createTimeMs = BeijingTime.parseDateTimeMs(time),
        province = province,
        price = price,
        statusName = statusName,
        orderStatusCode = if (isShipped) "3" else "2",
        isShipped = isShipped,
        isPending = isPending,
        orderType = orderType,
        orderTypeLabel = orderTypeLabel
    )

    @Test
    fun nlQuery_before2pmGuangxiOver5_filtersExactClockAndStrictMinPrice() {
        val nowMs = BeijingTime.parseDateTimeMs("2026-12-31 17:47:00")!!
        val expected2pm = BeijingTime.parseDateTimeMs("2026-12-31 14:00:00")!!

        // Simulate LLM omitting exact clock & exclusive flag
        val rawJson = """
            {
              "answerMarkdown": "已为您解析筛选条件。",
              "provinceScope": "SPECIFIC",
              "specificProvinces": ["广西"],
              "minPrice": 5,
              "dateRange": "TODAY",
              "applyFilter": true
            }
        """.trimIndent()

        val parsed = AiSanitizerAndQueryEngine.parseNlQueryResponse(
            rawText = rawJson,
            rawUserQuery = "2点前广西的订单，大于5元",
            nowMs = nowMs
        ).getOrThrow()

        assertEquals(expected2pm, parsed.intent.endTimeMs)
        assertTrue(parsed.intent.minPriceExclusive)
        val chips = AiSanitizerAndQueryEngine.buildFilterChips(parsed.intent)
        assertTrue(chips.any { it.contains("> ¥5") })
        assertTrue(chips.any { it.contains("14:00") || it.contains("2点") })

        val sampleOrders = listOf(
            order("1", "广西壮族自治区", 12.0, "2026-12-31 11:30:00", isPending = false, isShipped = true),
            order("2", "广西壮族自治区", 5.0, "2026-12-31 10:00:00", isPending = false, isShipped = true),
            order("3", "广西壮族自治区", 20.0, "2026-12-31 15:10:00", isPending = false, isShipped = true),
            order("4", "广东省", 30.0, "2026-12-31 10:00:00", isPending = false, isShipped = true)
        )

        val matched = AiSanitizerAndQueryEngine.applyIntentLocally(sampleOrders, parsed.intent)
        assertEquals(listOf("1"), matched.map { it.id })
    }

    @Test
    fun nlQuery_pendingStatusAliasAndStrictOver20_matchesRealBackendOrders() {
        val nowMs = BeijingTime.parseDateTimeMs("2026-12-31 17:46:00")!!
        val rawJson = """
            {
              "answerMarkdown": "已按条件筛选。",
              "provinceScope": "SPECIFIC",
              "specificProvinces": ["广西"],
              "orderTypeKeywords": ["在线"],
              "statusKeywords": ["待发货"],
              "minPrice": 20,
              "applyFilter": true
            }
        """.trimIndent()

        val parsed = AiSanitizerAndQueryEngine.parseNlQueryResponse(
            rawText = rawJson,
            rawUserQuery = "广西超过20元在线订单",
            nowMs = nowMs
        ).getOrThrow()

        assertTrue(parsed.intent.minPriceExclusive)

        val sampleOrders = listOf(
            // Real backend pending order often says "已支付", NOT literally "待发货"
            order("p1", "广西壮族自治区", 28.5, "2026-12-31 12:00:00", statusName = "已支付", isPending = true, orderType = "write", orderTypeLabel = "在线填写"),
            order("p2", "广西壮族自治区", 20.0, "2026-12-31 12:00:00", statusName = "已支付", isPending = true, orderType = "write", orderTypeLabel = "在线填写"),
            order("s1", "广西壮族自治区", 35.0, "2026-12-31 12:00:00", statusName = "已发货", isPending = false, isShipped = true, orderType = "write", orderTypeLabel = "在线填写")
        )

        val matched = AiSanitizerAndQueryEngine.applyIntentLocally(sampleOrders, parsed.intent)
        assertEquals(listOf("p1"), matched.map { it.id })
    }

    @Test
    fun qiniuClient_buildsOpenAiCompatibleBodyAndParsesResponse() {
        val body = QiniuChatClient.buildRequestBodyJson(
            systemInstruction = "You are a helpful assistant.",
            userPrompt = "Hello!",
            maxOutputTokens = 512,
            jsonOutput = true
        )
        val json = JSONObject(body)
        assertEquals(false, json.getBoolean("stream"))
        assertEquals("qiniu/conatus-free", json.getString("model"))
        assertEquals("json_object", json.getJSONObject("response_format").getString("type"))
        assertEquals("system", json.getJSONArray("messages").getJSONObject(0).getString("role"))
        assertEquals("user", json.getJSONArray("messages").getJSONObject(1).getString("role"))

        val rawResponse = """
            {
              "choices": [
                { "message": { "role": "assistant", "content": "{\"ok\":true}" } }
              ],
              "usage": { "prompt_tokens": 12, "completion_tokens": 8, "total_tokens": 20 }
            }
        """.trimIndent()
        val parsed = QiniuChatClient.parseResponseJson(rawResponse).getOrThrow()
        assertEquals("{\"ok\":true}", parsed.first)
        assertEquals(12, parsed.second.inputTokens)
        assertEquals(8, parsed.second.outputTokens)
        assertEquals(20, parsed.second.totalTokens)

        val authErr = QiniuChatClient.mapHttpError(401, """{"error":{"message":"invalid api key"}}""")
        assertEquals(AiErrorKind.INVALID_KEY, authErr.kind)
    }

    @Test
    fun usageStats_respectsProviderSpecificDailyResetHours() {
        // Google resets at Beijing Time 16:00
        val beforeGoogleReset = BeijingTime.parseDateTimeMs("2026-12-31 15:59:00")!!
        val afterGoogleReset = BeijingTime.parseDateTimeMs("2026-12-31 16:01:00")!!
        assertFalse(
            AiUsageStatsCalculator.currentDayKey(beforeGoogleReset, AiProvider.GOOGLE.resetHourBeijing) ==
                AiUsageStatsCalculator.currentDayKey(afterGoogleReset, AiProvider.GOOGLE.resetHourBeijing)
        )

        // Qiniu resets at Beijing Time 00:00 (does NOT reset at 16:00)
        val beforeMidnight = BeijingTime.parseDateTimeMs("2026-12-31 23:59:00")!!
        val afterMidnight = BeijingTime.parseDateTimeMs("2027-01-01 00:01:00")!!
        assertEquals(
            AiUsageStatsCalculator.currentDayKey(beforeGoogleReset, AiProvider.QINIU.resetHourBeijing),
            AiUsageStatsCalculator.currentDayKey(afterGoogleReset, AiProvider.QINIU.resetHourBeijing)
        )
        assertFalse(
            AiUsageStatsCalculator.currentDayKey(beforeMidnight, AiProvider.QINIU.resetHourBeijing) ==
                AiUsageStatsCalculator.currentDayKey(afterMidnight, AiProvider.QINIU.resetHourBeijing)
        )
    }

    @Test
    fun aiHub_extractsPhoneTailAndParsesBatchAndAnalyticsCommands() {
        assertEquals("1234", AiSanitizerAndQueryEngine.extractPhoneTailOverride("查广西物流 尾号1234"))
        assertEquals("9876", AiSanitizerAndQueryEngine.extractPhoneTailOverride("用手机号后四位 9876 查昨天的单"))
        assertNull(AiSanitizerAndQueryEngine.extractPhoneTailOverride("查昨天广西钢笔单物流"))

        val nowMs = BeijingTime.parseDateTimeMs("2026-12-31 18:00:00")!!
        val batchJson = """
            {
              "actionType": "BATCH_TRACK_LOGISTICS",
              "targetTab": "RECENT_SHIPPED",
              "answerMarkdown": "已匹配待查物流订单。",
              "provinceScope": "SPECIFIC",
              "specificProvinces": ["广西"],
              "phoneTailOverride": "1234"
            }
        """.trimIndent()
        val parsedBatch = AiSanitizerAndQueryEngine.parseAiHubCommandResponse(
            rawText = batchJson,
            rawUserQuery = "查广西物流 尾号1234",
            nowMs = nowMs
        ).getOrThrow()
        assertEquals(AiHubActionType.BATCH_TRACK_LOGISTICS, parsedBatch.actionType)
        assertEquals(AiHubTargetTab.RECENT_SHIPPED, parsedBatch.targetTab)
        assertEquals("1234", parsedBatch.phoneTailOverride)

        val analyticsJson = """
            {
              "actionType": "OPEN_ANALYTICS",
              "answerMarkdown": "将打开近7天数据分析。",
              "analyticsPreset": "LAST_7_DAYS",
              "analyticsRegionScope": "GUANGDONG_GUANGXI",
              "autoGenerateBriefing": true
            }
        """.trimIndent()
        val parsedAnalytics = AiSanitizerAndQueryEngine.parseAiHubCommandResponse(
            rawText = analyticsJson,
            rawUserQuery = "近7天数据分析并生成简报",
            nowMs = nowMs
        ).getOrThrow()
        assertEquals(AiHubActionType.OPEN_ANALYTICS, parsedAnalytics.actionType)
        val req = parsedAnalytics.analyticsRequest!!
        assertEquals(AnalyticsTimePreset.LAST_7_DAYS, req.preset)
        assertEquals(NlProvinceScopeIntent.GUANGDONG_GUANGXI, req.regionScope)
        assertTrue(req.autoGenerateBriefing)
    }

    @Test
    fun settingsAiCard_switchesProviderAndShowsResetHour() {
        var selected: AiProvider? = null
        val qiniuState = AiSettingsState(
            enabled = true,
            selectedProvider = AiProvider.QINIU,
            providerKeys = mapOf(AiProvider.QINIU to AiProviderKeyState(hasApiKey = false)),
            providerUsageStats = mapOf(AiProvider.QINIU to AiUsageStats())
        )
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                AiAssistantSettingsCard(
                    state = qiniuState,
                    onToggleEnabled = {},
                    onSelectProvider = { selected = it },
                    onSaveApiKey = {},
                    onClearApiKey = {},
                    onTestConnection = {},
                    onResetUsageStats = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_provider_google").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_ai_provider_qiniu").assertIsDisplayed()
        composeRule.onNodeWithText("00:00", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settings_ai_provider_google").performClick()
        assertEquals(AiProvider.GOOGLE, selected)
        controller.destroy()
    }

    @Test
    fun floatingTabBar_showsCenterAiRobotOnlyWhenEnabled() {
        var aiTapped = false
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                FloatingLiquidOrderTabBar(
                    backdrop = null,
                    selectedTab = OrderTab.PENDING_SHIPMENT,
                    tabPositionProvider = { 0f },
                    tabCounts = mapOf(OrderTab.PENDING_SHIPMENT to 5, OrderTab.RECENT_SHIPPED to 12),
                    onSelectTab = {},
                    showAiHubTab = true,
                    isAiHubSelected = false,
                    onSelectAiHub = { aiTapped = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_ai_hub").assertIsDisplayed()
        controller.destroy()

        val controllerOff = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controllerOff.get().setContent {
            YouxinOrdersTheme {
                FloatingLiquidOrderTabBar(
                    backdrop = null,
                    selectedTab = OrderTab.PENDING_SHIPMENT,
                    tabPositionProvider = { 0f },
                    tabCounts = mapOf(OrderTab.PENDING_SHIPMENT to 5, OrderTab.RECENT_SHIPPED to 12),
                    onSelectTab = {},
                    showAiHubTab = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_ai_hub").assertDoesNotExist()
        assertFalse(aiTapped)
        controllerOff.destroy()
    }

    @Test
    fun aiHubScreen_rendersEntriesAndSetupCardSafely() {
        val sampleOrder = order("99", "广西壮族自治区", 28.0, "2026-12-31 11:00:00", isPending = false, isShipped = true)
        val entries = listOf(
            AiHubEntry(
                id = 1L,
                originalQuery = "查广西物流 尾号1234",
                actionType = AiHubActionType.BATCH_TRACK_LOGISTICS,
                targetTab = AiHubTargetTab.RECENT_SHIPPED,
                answerMarkdown = "已匹配 1 单。",
                filterChips = listOf("省份: 广西"),
                matchedShippedOrders = listOf(sampleOrder),
                matchedOrders = listOf(sampleOrder),
                matchedTotalAmount = 28.0,
                phoneTailOverride = "1234",
                provider = AiProvider.QINIU,
                totalTokens = 42
            ),
            AiHubEntry(
                id = 2L,
                originalQuery = "近7天数据分析并生成简报",
                actionType = AiHubActionType.OPEN_ANALYTICS,
                answerMarkdown = "即将打开数据分析。",
                analyticsRequest = AiHubAnalyticsRequest(
                    preset = AnalyticsTimePreset.LAST_7_DAYS,
                    regionScope = NlProvinceScopeIntent.GUANGDONG_GUANGXI,
                    autoGenerateBriefing = true
                ),
                provider = AiProvider.GOOGLE,
                totalTokens = 30
            )
        )

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                AiHubScreen(
                    hubState = AiHubUiState(entries = entries),
                    aiSettingsState = AiSettingsState(
                        enabled = true,
                        selectedProvider = AiProvider.QINIU,
                        providerKeys = mapOf(AiProvider.QINIU to AiProviderKeyState(hasApiKey = false))
                    ),
                    defaultPhoneTail = "3796",
                    pendingLoadedCount = 2,
                    shippedLoadedCount = 5,
                    onInputChange = {},
                    onSubmitCommand = {},
                    onCancelCommand = {},
                    onClearHistory = {},
                    onOpenSettings = {},
                    onApplyOrderFilter = { _, _ -> },
                    onLaunchBatchTracking = { _, _ -> },
                    onOpenAnalytics = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_hub_setup_required_card").assertExists()
        composeRule.onNodeWithTag("ai_hub_launch_batch_track_button").assertExists()
        composeRule.onNodeWithTag("ai_hub_open_analytics_button").assertExists()
        controller.destroy()
    }
}
