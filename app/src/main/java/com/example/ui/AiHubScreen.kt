package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChangelogParser
import com.example.model.AiHubActionType
import com.example.model.AiHubAnalyticsRequest
import com.example.model.AiHubEntry
import com.example.model.AiHubTargetTab
import com.example.model.AiHubUiState
import com.example.model.AiSettingsState
import com.example.model.NlProvinceScopeIntent
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.ui.components.MarkdownBlocksView
import com.example.ui.components.WrappingChipRow
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.util.BeijingTime
import com.example.viewmodel.TimeFilterUtils

private val AI_HUB_QUICK_COMMANDS = listOf(
    "2点前广西的订单，大于5元",
    "查昨天广西钢笔单物流",
    "查广西物流 尾号1234",
    "近7天数据分析并生成简报"
)

/**
 * Dedicated center AI Hub workspace shown only when AI is enabled and the user taps the
 * center robot icon in the floating bottom bar. Horizontal pager swipes never pass through here.
 */
@Composable
fun AiHubScreen(
    hubState: AiHubUiState,
    aiSettingsState: AiSettingsState,
    defaultPhoneTail: String,
    pendingLoadedCount: Int,
    shippedLoadedCount: Int,
    onInputChange: (String) -> Unit,
    onSubmitCommand: (String?) -> Unit,
    onCancelCommand: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onApplyOrderFilter: (AiHubEntry, OrderTab) -> Unit,
    onLaunchBatchTracking: (List<OrderItem>, String?) -> Unit,
    onOpenAnalytics: (AiHubAnalyticsRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val floatingBarClearance = navBarBottom + 84.dp

    LaunchedEffect(hubState.entries.size) {
        if (hubState.entries.isNotEmpty()) {
            listState.animateScrollToItem(hubState.entries.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .testTag("ai_hub_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Branded Maritime/Indigo AI Hub Top Header
        Surface(
            shadowElevation = 3.dp,
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(extColors.headerStart, extColors.headerMid, extColors.headerEnd),
                            start = Offset(0f, 0f),
                            end = Offset(1100f, 420f)
                        )
                    )
                    .padding(top = statusBarTop + 12.dp, bottom = 14.dp, start = 16.dp, end = 12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = AppIcons.AiRobot,
                        contentDescription = "AI 智能中心",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI 智能中心",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = "待发货 ${pendingLoadedCount} 单 · 近两天 ${shippedLoadedCount} 单 · 默认尾号 $defaultPhoneTail",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.16f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenSettings)
                        .testTag("ai_hub_provider_pill")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = if (aiSettingsState.selectedProvider.name == "QINIU") "七牛云" else "Google",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }

                if (hubState.entries.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClearHistory()
                        },
                        modifier = Modifier.testTag("ai_hub_clear_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "清空对话",
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Scrollable Workspace Body
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 680.dp)
        ) {
            if (!aiSettingsState.isReadyForRequests) {
                item(key = "ai_hub_key_missing") {
                    AiHubKeySetupCard(
                        providerName = aiSettingsState.selectedProvider.displayName,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            if (hubState.entries.isEmpty()) {
                item(key = "ai_hub_welcome") {
                    AiHubWelcomeCard(
                        enabledAndReady = aiSettingsState.isReadyForRequests,
                        onQuickCommandClick = { cmd ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            focusManager.clearFocus()
                            onSubmitCommand(cmd)
                        }
                    )
                }
            } else {
                items(items = hubState.entries, key = { it.id }) { entry ->
                    AiHubEntryCard(
                        entry = entry,
                        defaultPhoneTail = defaultPhoneTail,
                        onCancel = onCancelCommand,
                        onRetry = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSubmitCommand(entry.originalQuery)
                        },
                        onApplyOrderFilter = onApplyOrderFilter,
                        onLaunchBatchTracking = onLaunchBatchTracking,
                        onOpenAnalytics = onOpenAnalytics
                    )
                }
            }
        }

        // Bottom Input Bar floating cleanly above the bottom tab capsule
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = floatingBarClearance)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = hubState.inputText,
                    onValueChange = onInputChange,
                    placeholder = {
                        Text(
                            text = "输入找单、查物流（可加尾号）或数据分析指令…",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    enabled = aiSettingsState.isReadyForRequests,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (hubState.inputText.isNotBlank() && !hubState.isBusy && aiSettingsState.isReadyForRequests) {
                                focusManager.clearFocus()
                                onSubmitCommand(null)
                            }
                        }
                    ),
                    trailingIcon = {
                        if (hubState.inputText.isNotEmpty()) {
                            IconButton(onClick = { onInputChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空输入",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_hub_input")
                )

                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        focusManager.clearFocus()
                        onSubmitCommand(null)
                    },
                    enabled = aiSettingsState.isReadyForRequests &&
                        hubState.inputText.isNotBlank() &&
                        !hubState.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_hub_send_button")
                ) {
                    if (hubState.isBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "发送指令",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiHubKeySetupCard(
    providerName: String,
    onOpenSettings: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_hub_setup_required_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "尚未配置 $providerName API Key",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "密钥仅加密保存在本机，订单隐私信息（姓名、电话、地址、单号、运单号）不会发送给 AI。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ai_hub_open_settings_button")
            ) {
                Text("前往设置填写密钥")
            }
        }
    }
}

@Composable
private fun AiHubWelcomeCard(
    enabledAndReady: Boolean,
    onQuickCommandClick: (String) -> Unit
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_hub_welcome_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = AppIcons.AiRobot,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "直接用自然语言指挥邮信订单",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "支持精细找单、批量查物流（可指定尾号）与发起数据分析",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            WrappingChipRow(
                horizontalSpacing = 8.dp,
                verticalSpacing = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                AI_HUB_QUICK_COMMANDS.forEach { cmd ->
                    Surface(
                        onClick = { if (enabledAndReady) onQuickCommandClick(cmd) },
                        enabled = enabledAndReady,
                        shape = RoundedCornerShape(999.dp),
                        color = extColors.routeSurface,
                        border = BorderStroke(0.8.dp, extColors.cardBorder)
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (enabledAndReady) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiHubEntryCard(
    entry: AiHubEntry,
    defaultPhoneTail: String,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onApplyOrderFilter: (AiHubEntry, OrderTab) -> Unit,
    onLaunchBatchTracking: (List<OrderItem>, String?) -> Unit,
    onOpenAnalytics: (AiHubAnalyticsRequest) -> Unit
) {
    val extColors = LocalYouxinColors.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // User query bubble aligned right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(max = 320.dp)
            ) {
                Text(
                    text = entry.originalQuery,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }

        when {
            entry.isLoading -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "正在本地脱敏解析并匹配订单…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("取消")
                        }
                    }
                }
            }

            !entry.errorMessage.isNullOrBlank() -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = entry.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        OutlinedButton(
                            onClick = onRetry,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("重试指令")
                        }
                    }
                }
            }

            else -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_hub_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Top metadata row: action badge + provider/tokens
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = entry.actionType.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = "${if (entry.provider.name == "QINIU") "七牛云" else "Google"} · ${entry.totalTokens} tokens",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoCodeFontFamily,
                                    fontSize = 10.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (entry.answerMarkdown.isNotBlank()) {
                            val blocks = remember(entry.answerMarkdown) {
                                ChangelogParser.parseMarkdownBlocks(entry.answerMarkdown)
                            }
                            MarkdownBlocksView(blocks = blocks)
                        }

                        if (entry.filterChips.isNotEmpty()) {
                            WrappingChipRow(
                                horizontalSpacing = 6.dp,
                                verticalSpacing = 6.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                entry.filterChips.forEach { chip ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = extColors.routeSurface,
                                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                                    ) {
                                        Text(
                                            text = chip,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        when (entry.actionType) {
                            AiHubActionType.SEARCH_ORDERS -> {
                                SearchOrdersActionBody(
                                    entry = entry,
                                    onApplyOrderFilter = onApplyOrderFilter
                                )
                            }

                            AiHubActionType.BATCH_TRACK_LOGISTICS -> {
                                BatchTrackActionBody(
                                    entry = entry,
                                    defaultPhoneTail = defaultPhoneTail,
                                    onLaunchBatchTracking = onLaunchBatchTracking
                                )
                            }

                            AiHubActionType.OPEN_ANALYTICS -> {
                                entry.analyticsRequest?.let { req ->
                                    AnalyticsActionBody(
                                        request = req,
                                        onOpenAnalytics = onOpenAnalytics
                                    )
                                }
                            }

                            AiHubActionType.STATS_QA -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchOrdersActionBody(
    entry: AiHubEntry,
    onApplyOrderFilter: (AiHubEntry, OrderTab) -> Unit
) {
    val extColors = LocalYouxinColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "本地精准命中 ${entry.matchedCount} 单 · 合计 ${TimeFilterUtils.formatMoney(entry.matchedTotalAmount)}" +
                if (entry.matchedPendingOrders.isNotEmpty() || entry.matchedShippedOrders.isNotEmpty()) {
                    "（待发 ${entry.matchedPendingOrders.size} / 已发 ${entry.matchedShippedOrders.size}）"
                } else "",
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = MonoCodeFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )

        // Privacy-safe preview of up to 3 matched orders (no name/phone/address/orderNo/trackingNo)
        val previewOrders = remember(entry.matchedOrders) { entry.matchedOrders.take(3) }
        if (previewOrders.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                previewOrders.forEach { order ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extColors.routeSurface,
                        border = BorderStroke(0.5.dp, extColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = order.province.ifBlank { "未知地区" },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                if (order.orderTypeLabel.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                    ) {
                                        Text(
                                            text = order.orderTypeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = order.createTimeMs?.let { BeijingTime.formatShortDateMinute(it) }.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = TimeFilterUtils.formatMoney(order.price),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = MonoCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        val pendingCount = entry.matchedPendingOrders.size
        val shippedCount = entry.matchedShippedOrders.size
        when {
            entry.targetTab == AiHubTargetTab.PENDING_SHIPMENT -> {
                Button(
                    onClick = { onApplyOrderFilter(entry, OrderTab.PENDING_SHIPMENT) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ai_hub_apply_pending_button")
                ) {
                    Text("应用筛选到待发货（${pendingCount} 单）")
                }
            }

            entry.targetTab == AiHubTargetTab.RECENT_SHIPPED -> {
                Button(
                    onClick = { onApplyOrderFilter(entry, OrderTab.RECENT_SHIPPED) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ai_hub_apply_shipped_button")
                ) {
                    Text("应用筛选到近两天已发货（${shippedCount} 单）")
                }
            }

            else -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { onApplyOrderFilter(entry, OrderTab.PENDING_SHIPMENT) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ai_hub_apply_pending_button")
                    ) {
                        Text("待发货（${pendingCount}）", maxLines = 1)
                    }
                    Button(
                        onClick = { onApplyOrderFilter(entry, OrderTab.RECENT_SHIPPED) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ai_hub_apply_shipped_button")
                    ) {
                        Text("已发货（${shippedCount}）", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchTrackActionBody(
    entry: AiHubEntry,
    defaultPhoneTail: String,
    onLaunchBatchTracking: (List<OrderItem>, String?) -> Unit
) {
    val tailText = entry.phoneTailOverride?.takeIf { it.length == 4 }?.let {
        "使用指定尾号 $it（不覆盖默认设置）"
    } ?: "使用默认尾号 $defaultPhoneTail"

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "待查订单 ${entry.matchedCount} 单 · $tailText",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }

        Button(
            onClick = { onLaunchBatchTracking(entry.matchedOrders, entry.phoneTailOverride) },
            enabled = entry.matchedOrders.isNotEmpty(),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("ai_hub_launch_batch_track_button")
        ) {
            Text("开始批量查物流（${entry.matchedCount} 单）")
        }
    }
}

@Composable
private fun AnalyticsActionBody(
    request: AiHubAnalyticsRequest,
    onOpenAnalytics: (AiHubAnalyticsRequest) -> Unit
) {
    val regionLabel = when (request.regionScope) {
        NlProvinceScopeIntent.ALL -> "全国"
        NlProvinceScopeIntent.GUANGDONG_GUANGXI -> "广东和广西"
        NlProvinceScopeIntent.NON_GUANGDONG_GUANGXI -> "非广东和广西"
        NlProvinceScopeIntent.SPECIFIC -> request.specificProvinces.joinToString("、").ifBlank { "指定省份" }
        NlProvinceScopeIntent.KEEP -> "保持当前地区"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WrappingChipRow(
            horizontalSpacing = 6.dp,
            verticalSpacing = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            ) {
                Text(
                    text = "周期：${request.preset.label}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            ) {
                Text(
                    text = "地区：$regionLabel",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            AnimatedVisibility(
                visible = request.autoGenerateBriefing,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "进入后自动生成简报",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Button(
            onClick = { onOpenAnalytics(request) },
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("ai_hub_open_analytics_button")
        ) {
            Text("打开数据分析")
        }
    }
}
