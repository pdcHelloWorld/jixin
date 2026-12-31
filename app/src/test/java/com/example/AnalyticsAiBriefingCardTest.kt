package com.example

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.model.AiBriefingState
import com.example.model.AnalyticsQaMessage
import com.example.model.AnalyticsQaUiState
import com.example.ui.components.AnalyticsAiBriefingCard
import com.example.ui.theme.YouxinOrdersTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnalyticsAiBriefingCardTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun briefingCard_rendersIdleAndQuickQaChipsWithoutCrash() {
        var clickedChip: String? = null
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                AnalyticsAiBriefingCard(
                    briefingState = AiBriefingState.Idle,
                    qaState = AnalyticsQaUiState(),
                    hasData = true,
                    onGenerate = {},
                    onCancel = {},
                    onQaSubmit = { clickedChip = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("analytics_ai_generate_button").assertExists()
        composeRule.onNodeWithTag("analytics_qa_chip_0").performClick()
        assertEquals("钢笔单趋势如何", clickedChip)
        controller.destroy()
    }

    @Test
    fun briefingCard_rendersSuccessWithMomBadgeAndQaThread() {
        var cleared = false
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                AnalyticsAiBriefingCard(
                    briefingState = AiBriefingState.Success(
                        markdown = "### 变化归因\n- 钢笔代写占比提升拉动均价上涨。",
                        scopeSignature = "sig",
                        scopeLabel = "全部地区 · 近7天",
                        generatedAtMs = 1_767_200_000_000L,
                        totalTokens = 210,
                        isStale = false,
                        hasExactMomComparison = true
                    ),
                    qaState = AnalyticsQaUiState(
                        inputText = "周末规律如何",
                        messages = listOf(
                            AnalyticsQaMessage(
                                id = 1L,
                                question = "两广和外省谁复购高",
                                answerMarkdown = "**广东和广西** 寄件复购占比更高。",
                                totalTokens = 95
                            )
                        ),
                        scopeSignature = "sig",
                        isStale = false
                    ),
                    hasData = true,
                    onGenerate = {},
                    onCancel = {},
                    onQaClear = { cleared = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("已含环比").assertExists()
        composeRule.onNodeWithTag("analytics_qa_message_1").assertExists()
        composeRule.onNodeWithTag("analytics_qa_clear_button").performClick()
        assertTrue(cleared)
        controller.destroy()
    }
}
