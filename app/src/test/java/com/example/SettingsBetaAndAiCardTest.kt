package com.example

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.AppUpdateManager
import com.example.model.AiSettingsState
import com.example.model.AppUpdateState
import com.example.model.AuthStatus
import com.example.ui.SettingsScreen
import com.example.ui.components.AiAssistantSettingsCard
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
class SettingsBetaAndAiCardTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun aiCard_collapsesToSingleRowWhenOffAndExpandsWhenOn() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                AiAssistantSettingsCard(
                    state = AiSettingsState(enabled = false),
                    onToggleEnabled = {},
                    onSaveApiKey = {},
                    onClearApiKey = {},
                    onTestConnection = {},
                    onResetUsageStats = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_header_row").assertExists()
        composeRule.onNodeWithTag("settings_ai_enable_switch").assertIsOff()
        composeRule.onNodeWithTag("settings_ai_expanded_body").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_ai_api_key_input").assertDoesNotExist()
        controller.destroy()

        val controllerOn = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controllerOn.get().setContent {
            YouxinOrdersTheme {
                AiAssistantSettingsCard(
                    state = AiSettingsState(enabled = true),
                    onToggleEnabled = {},
                    onSaveApiKey = {},
                    onClearApiKey = {},
                    onTestConnection = {},
                    onResetUsageStats = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_expanded_body").assertExists()
        composeRule.onNodeWithTag("settings_ai_api_key_input").assertExists()
        composeRule.onNodeWithTag("settings_ai_usage_stats_panel").assertExists()
        controllerOn.destroy()
    }

    @Test
    fun settingsScreen_hasDefaultOffBetaSwitchAndCollapsedAiCard() {
        var betaToggled = false
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent {
            YouxinOrdersTheme {
                SettingsScreen(
                    account = "admin",
                    password = "secret",
                    authStatus = AuthStatus.AUTHENTICATED,
                    trackingPhoneTail = "3796",
                    appUpdateState = AppUpdateState.Idle,
                    preferUpdateMirror = true,
                    checkBetaUpdates = false,
                    aiSettingsState = AiSettingsState(enabled = false),
                    onBack = {},
                    onOpenAnalytics = {},
                    onOpenChangelog = {},
                    onSavePhoneTail = {},
                    onTogglePreferMirror = {},
                    onToggleCheckBetaUpdates = { betaToggled = it },
                    onCheckUpdate = {},
                    onDownloadUpdate = {},
                    onCancelDownload = {},
                    onInstallUpdate = { AppUpdateManager.InstallLaunchStatus.LAUNCHED },
                    onOpenUnknownSourcesSettings = {},
                    onToggleAiEnabled = {},
                    onSaveAiApiKey = {},
                    onClearAiApiKey = {},
                    onTestAiConnection = {},
                    onResetAiUsageStats = {},
                    onSaveAndRelogin = { _, _ -> },
                    onOpenWebLogin = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_beta_switch").assertIsOff()
        composeRule.onNodeWithTag("settings_beta_switch").performClick()
        assertTrue(betaToggled)
        composeRule.onNodeWithTag("settings_ai_card").assertExists()
        composeRule.onNodeWithTag("settings_ai_api_key_input").assertDoesNotExist()
        controller.destroy()
    }
}
