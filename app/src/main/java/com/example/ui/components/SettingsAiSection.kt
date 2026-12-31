package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.GeminiDirectClient
import com.example.model.AiConnectionTestState
import com.example.model.AiProvider
import com.example.model.AiSettingsState
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.util.BeijingTime
import java.util.Locale

/**
 * Collapsible AI settings card placed at the very bottom of SettingsScreen.
 * When disabled (default), shrinks to a single compact toggle row; when enabled, expands
 * smoothly to reveal API key management, connectivity test, and local usage statistics.
 */
@Composable
fun AiAssistantSettingsCard(
    state: AiSettingsState,
    onToggleEnabled: (Boolean) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTestConnection: () -> Unit,
    onResetUsageStats: () -> Unit,
    onSelectProvider: (AiProvider) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (state.enabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                extColors.cardBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_ai_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (state.enabled) 14.dp else 10.dp)
        ) {
            // Single compact header row with master switch (always visible)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_ai_header_row")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = AppIcons.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_section_ai),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.enabled,
                    onCheckedChange = { checked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleEnabled(checked)
                    },
                    modifier = Modifier.testTag("settings_ai_enable_switch")
                )
            }

            // Expand detailed AI configuration only when enabled
            AnimatedVisibility(
                visible = state.enabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_ai_expanded_body")
                ) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = extColors.cardBorder, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    AiAssistantSettingsExpandedBody(
                        state = state,
                        onSelectProvider = onSelectProvider,
                        onSaveApiKey = onSaveApiKey,
                        onClearApiKey = onClearApiKey,
                        onTestConnection = onTestConnection,
                        onResetUsageStats = onResetUsageStats
                    )
                }
            }
        }
    }
}

@Composable
private fun AiAssistantSettingsExpandedBody(
    state: AiSettingsState,
    onSelectProvider: (AiProvider) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTestConnection: () -> Unit,
    onResetUsageStats: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val haptic = LocalHapticFeedback.current
    val provider = state.selectedProvider
    val resetHourLabel = String.format(Locale.CHINA, "%02d:00", provider.resetHourBeijing)

    var apiKeyDraft by remember(provider) { mutableStateOf("") }
    var showApiKey by remember(provider) { mutableStateOf(false) }
    var showClearKeyDialog by remember { mutableStateOf(false) }
    var showResetStatsDialog by remember { mutableStateOf(false) }

    Text(
        text = "服务商",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        AiProvider.entries.forEach { item ->
            val selected = item == provider
            val tag = if (item == AiProvider.GOOGLE) "settings_ai_provider_google" else "settings_ai_provider_qiniu"
            Surface(
                onClick = {
                    if (!selected) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectProvider(item)
                    }
                },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    extColors.routeSurface
                },
                border = BorderStroke(
                    width = if (selected) 1.2.dp else 0.7.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                    } else {
                        extColors.cardBorder
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag(tag)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    Text(
        text = "${provider.endpointHint} · ${provider.modelId}",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoCodeFontFamily),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )

    Spacer(modifier = Modifier.height(10.dp))

    // Saved key status indicator
    if (state.hasApiKey && !state.keyNeedsReentry) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = extColors.shippedBg.copy(alpha = 0.55f),
            border = BorderStroke(0.5.dp, extColors.shippedText.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = extColors.shippedText,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "已加密保存：${state.maskedKeyPreview}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoCodeFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = extColors.shippedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { showClearKeyDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("settings_ai_clear_key_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_ai_clear_key),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    } else if (state.keyNeedsReentry) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "系统密钥状态已变更，请重新填写并保存 API Key。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    // API Key local input field
    OutlinedTextField(
        value = apiKeyDraft,
        onValueChange = { apiKeyDraft = it },
        label = {
            Text(
                if (state.hasApiKey) "更新本地 API Key（留空保持不变）"
                else stringResource(R.string.label_ai_api_key_input)
            )
        },
        placeholder = { Text(provider.keyPlaceholder) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoCodeFontFamily),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (apiKeyDraft.isNotEmpty()) {
                    IconButton(onClick = { apiKeyDraft = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空输入",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(onClick = { showApiKey = !showApiKey }) {
                    Icon(
                        imageVector = if (showApiKey) AppIcons.VisibilityOff else AppIcons.Visibility,
                        contentDescription = if (showApiKey) "隐藏密钥" else "显示密钥"
                    )
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_ai_api_key_input")
    )

    Spacer(modifier = Modifier.height(6.dp))

    Text(
        text = stringResource(R.string.settings_ai_privacy_hint),
        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Spacer(modifier = Modifier.height(10.dp))

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSaveApiKey(apiKeyDraft)
                if (apiKeyDraft.trim().length >= 10) {
                    apiKeyDraft = ""
                    showApiKey = false
                }
            },
            enabled = apiKeyDraft.trim().isNotEmpty() && !state.isSavingKey,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("settings_ai_save_key_button")
        ) {
            if (state.isSavingKey) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Text(text = stringResource(R.string.action_ai_save_key))
            }
        }

        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onTestConnection()
            },
            enabled = state.hasApiKey && !state.keyNeedsReentry && state.testState !is AiConnectionTestState.Testing,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, extColors.cardBorder),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("settings_ai_test_button")
        ) {
            if (state.testState is AiConnectionTestState.Testing) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "测试中…")
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(text = stringResource(R.string.action_ai_test_connection))
            }
        }
    }

    // Notice or Test Result Banner
    AnimatedVisibility(
        visible = !state.statusNotice.isNullOrBlank() ||
            state.testState is AiConnectionTestState.Success ||
            state.testState is AiConnectionTestState.Error,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Column(modifier = Modifier.padding(top = 8.dp)) {
            when (val t = state.testState) {
                is AiConnectionTestState.Success -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extColors.shippedBg.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "直连正常 · 耗时 ${t.latencyMs}ms · 消耗 ${t.totalTokens} tokens",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = MonoCodeFontFamily
                            ),
                            color = extColors.shippedText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                is AiConnectionTestState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = t.message,
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                else -> Unit
            }

            if (!state.statusNotice.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(if (state.testState is AiConnectionTestState.Idle) 0.dp else 6.dp))
                Text(
                    text = state.statusNotice,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Local Usage Statistics Panel
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = extColors.routeSurface,
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_ai_usage_stats_panel")
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.settings_ai_usage_title),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = { showResetStatsDialog = true },
                    enabled = state.usageStats.totalCalls > 0 || state.usageStats.totalTokens > 0L,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("settings_ai_reset_stats_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_ai_reset_stats),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                UsageStatCell(
                    label = "今日调用",
                    value = "${state.usageStats.todayCalls}",
                    unit = "次",
                    modifier = Modifier.weight(1f)
                )
                UsageStatCell(
                    label = "累计调用",
                    value = "${state.usageStats.totalCalls}",
                    unit = "次",
                    modifier = Modifier.weight(1f)
                )
                UsageStatCell(
                    label = "累计 Token",
                    value = formatCompactTokens(state.usageStats.totalTokens),
                    unit = "",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            val lastTimeText = state.usageStats.lastCallAtMs?.let { ts ->
                val resultTag = when (state.usageStats.lastCallSucceeded) {
                    true -> "成功"
                    false -> "失败"
                    null -> ""
                }
                "最近调用：${BeijingTime.formatShortDateMinute(ts)}" +
                    (if (resultTag.isNotEmpty()) "（$resultTag）" else "") +
                    " · 每日 $resetHourLabel 刷新"
            } ?: "尚无调用记录 · 按北京时间每日 $resetHourLabel 刷新"

            Text(
                text = lastTimeText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoCodeFontFamily,
                    fontSize = 11.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (showClearKeyDialog) {
        AlertDialog(
            onDismissRequest = { showClearKeyDialog = false },
            title = { Text("清除本地 API Key") },
            text = { Text("清除后将同时关闭正在展示的 AI 简报和筛选标签，本机加密密钥会被立即移除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearKeyDialog = false
                        onClearApiKey()
                    }
                ) {
                    Text("确认清除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearKeyDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (showResetStatsDialog) {
        AlertDialog(
            onDismissRequest = { showResetStatsDialog = false },
            title = { Text("重置本地调用统计") },
            text = { Text("将清零本机记录的今日调用、累计调用与 Token 汇总，不影响已保存的 API Key。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetStatsDialog = false
                        onResetUsageStats()
                    }
                ) {
                    Text("确认重置")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetStatsDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun UsageStatCell(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, LocalYouxinColors.current.cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoCodeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                if (unit.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
    }
}

private fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(Locale.CHINA, "%.2fM", tokens / 1_000_000.0)
    tokens >= 10_000L -> String.format(Locale.CHINA, "%.1fk", tokens / 1_000.0)
    else -> tokens.toString()
}
