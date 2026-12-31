package com.example

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.model.ActiveAiOrderFilter
import com.example.model.NlOrderQueryIntent
import com.example.model.NlOrderQueryResult
import com.example.model.NlOrderQueryUiState
import com.example.model.NlProvinceScopeIntent
import com.example.model.NlQueryPhase
import com.example.ui.components.ActiveAiFilterBanner
import com.example.ui.components.AiOrderQueryBottomSheet
import com.example.ui.theme.YouxinOrdersTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiOrderQuerySheetTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun aiOrderQueryBottomSheet_rendersIdleWithoutCrash() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                AiOrderQueryBottomSheet(
                    state = NlOrderQueryUiState(
                        isSheetOpen = true,
                        queryText = "",
                        phase = NlQueryPhase.Idle
                    ),
                    loadedOrderCount = 12,
                    currentTabLabel = "待发货",
                    onQueryTextChange = {},
                    onSubmitQuery = {},
                    onCancelQuery = {},
                    onApplyFilter = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_query_input").assertExists()
        composeRule.onNodeWithTag("ai_query_close_button").assertExists()
        controller.destroy()
    }

    @Test
    fun aiOrderQueryBottomSheet_rendersSuccessAndActiveBannerWithoutCrash() {
        var applied = false
        val intent = NlOrderQueryIntent(
            provinceScope = NlProvinceScopeIntent.GUANGDONG_GUANGXI,
            orderTypeKeywords = listOf("钢笔"),
            applyFilter = true
        )
        val result = NlOrderQueryResult(
            originalQuery = "广东钢笔单",
            answerMarkdown = "命中 **2** 单。",
            intent = intent,
            filterChips = listOf("地区: 广东和广西", "类型: 钢笔"),
            matchedCount = 2,
            matchedTotalAmount = 45.0,
            sourceOrderCount = 10,
            generatedAtMs = 1_767_200_000_000L,
            totalTokens = 120
        )
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                ActiveAiFilterBanner(
                    filter = ActiveAiOrderFilter("广东钢笔单", intent, result.filterChips),
                    onReopenSheet = {},
                    onClear = {}
                )
                AiOrderQueryBottomSheet(
                    state = NlOrderQueryUiState(
                        isSheetOpen = true,
                        queryText = "广东钢笔单",
                        phase = NlQueryPhase.Success(result)
                    ),
                    loadedOrderCount = 10,
                    currentTabLabel = "待发货",
                    onQueryTextChange = {},
                    onSubmitQuery = {},
                    onCancelQuery = {},
                    onApplyFilter = { applied = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_query_apply_filter_button").performClick()
        assertTrue(applied)
        controller.destroy()
    }
}
