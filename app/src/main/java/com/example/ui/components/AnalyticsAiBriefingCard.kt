package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ChangelogParser
import com.example.model.AiBriefingState
import com.example.model.AnalyticsQaMessage
import com.example.model.AnalyticsQaUiState
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.util.BeijingTime

private val ANALYTICS_QA_SUGGESTIONS = listOf(
    "钢笔单趋势如何",
    "两广和外省谁复购高",
    "哪天波动最大及原因",
    "按近况月底大概多少单"
)

@Composable
fun AnalyticsAiBriefingCard(
    briefingState: AiBriefingState,
    qaState: AnalyticsQaUiState = AnalyticsQaUiState(),
    hasData: Boolean,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onQaInputChange: (String) -> Unit = {},
    onQaSubmit: (String?) -> Unit = {},
    onQaCancel: () -> Unit = {},
    onQaClear: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(true) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (briefingState is AiBriefingState.Success || qaState.messages.isNotEmpty()) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                extColors.cardBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("analytics_ai_briefing_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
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
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.title_ai_briefing),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extColors.routeSurface,
                            border = BorderStroke(0.5.dp, extColors.cardBorder)
                        ) {
                            Text(
                                text = "已脱敏",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = when (briefingState) {
                            is AiBriefingState.Success -> {
                                "${briefingState.scopeLabel} · ${BeijingTime.formatHourMinute(briefingState.generatedAtMs)}"
                            }
                            is AiBriefingState.Loading -> "正在深度归因 ${briefingState.scopeLabel}…"
                            else -> "仅发送脱敏交叉指标 · Gemini 3.5 Flash-Lite"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (briefingState) {
                    is AiBriefingState.Idle -> {
                        Button(
                            onClick = onGenerate,
                            enabled = hasData,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("analytics_ai_generate_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_ai_generate_brief),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                    is AiBriefingState.Success -> {
                        TextButton(
                            onClick = { expanded = !expanded },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("analytics_ai_toggle_expand")
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (expanded) "收起" else "展开",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (expanded) "收起" else "展开",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    else -> Unit
                }
            }

            when (briefingState) {
                is AiBriefingState.Loading -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extColors.routeSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "正在本地计算交叉归因并直连 AI 生成简报…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onCancel,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("analytics_ai_cancel_button")
                            ) {
                                Text("取消")
                            }
                        }
                    }
                }

                is AiBriefingState.Error -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = briefingState.message,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onGenerate,
                                enabled = hasData,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("analytics_ai_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("重试生成")
                            }
                        }
                    }
                }

                is AiBriefingState.Success -> {
                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (briefingState.isStale) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = extColors.pendingBg.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "筛选条件已变化，点击下方「重新生成」更新简报",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = extColors.pendingText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = extColors.cardBorder, thickness = 0.5.dp)
                            Spacer(modifier = Modifier.height(10.dp))

                            val blocks = remember(briefingState.markdown) {
                                ChangelogParser.parseMarkdownBlocks(briefingState.markdown)
                            }
                            MarkdownBlocksView(blocks = blocks)

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = extColors.routeSurface,
                                        border = BorderStroke(0.5.dp, extColors.cardBorder)
                                    ) {
                                        Text(
                                            text = if (briefingState.hasExactMomComparison) "已含环比" else "内部趋势对比",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = "${briefingState.totalTokens} tokens",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MonoCodeFontFamily
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(
                                                ClipData.newPlainText("AI 归因简报", briefingState.markdown)
                                            )
                                            Toast.makeText(context, "已复制归因简报", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("analytics_ai_copy_button")
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("复制")
                                    }
                                    TextButton(
                                        onClick = onGenerate,
                                        enabled = hasData,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("analytics_ai_regenerate_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("重新生成")
                                    }
                                }
                            }
                        }
                    }
                }

                AiBriefingState.Idle -> Unit
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = extColors.cardBorder, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(10.dp))

            AnalyticsFollowUpQaSection(
                qaState = qaState,
                hasData = hasData,
                onInputChange = onQaInputChange,
                onSubmit = onQaSubmit,
                onCancel = onQaCancel,
                onClear = onQaClear
            )
        }
    }
}

@Composable
private fun AnalyticsFollowUpQaSection(
    qaState: AnalyticsQaUiState,
    hasData: Boolean,
    onInputChange: (String) -> Unit,
    onSubmit: (String?) -> Unit,
    onCancel: () -> Unit,
    onClear: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_qa_section")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.title_ai_followup_qa),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (qaState.messages.isNotEmpty()) {
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("analytics_qa_clear_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_ai_clear_qa),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (qaState.isStale && qaState.messages.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = extColors.pendingBg.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "筛选条件已变化，再次提问将基于当前筛选范围重新开始对话",
                    style = MaterialTheme.typography.labelSmall,
                    color = extColors.pendingText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Quick chips using version-independent custom Layout (no Compose FlowRow)
        WrappingChipRow(
            horizontalSpacing = 8.dp,
            verticalSpacing = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            ANALYTICS_QA_SUGGESTIONS.forEachIndexed { index, prompt ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extColors.routeSurface,
                    border = BorderStroke(0.5.dp, extColors.cardBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = hasData && !qaState.isAsking) { onSubmit(prompt) }
                        .testTag("analytics_qa_chip_$index")
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (hasData && !qaState.isAsking) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (qaState.messages.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                qaState.messages.forEach { msg ->
                    AnalyticsQaMessageItem(
                        message = msg,
                        hasData = hasData,
                        onCancel = onCancel,
                        onRetry = { onSubmit(msg.question) },
                        onCopy = { text ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("AI 追问分析", text))
                            Toast.makeText(context, "已复制分析结果", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = qaState.inputText,
                onValueChange = onInputChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.placeholder_ai_followup_qa),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (hasData && qaState.inputText.isNotBlank() && !qaState.isAsking) {
                            onSubmit(null)
                        }
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("analytics_qa_input")
            )

            Button(
                onClick = { onSubmit(null) },
                enabled = hasData && qaState.inputText.isNotBlank() && !qaState.isAsking,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("analytics_qa_send_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Send,
                    contentDescription = stringResource(R.string.action_ai_send_followup),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.action_ai_send_followup),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun AnalyticsQaMessageItem(
    message: AnalyticsQaMessage,
    hasData: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onCopy: (String) -> Unit
) {
    val extColors = LocalYouxinColors.current

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_qa_message_${message.id}")
    ) {
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp, 12.dp, 4.dp, 12.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth(0.88f)
            ) {
                Text(
                    text = message.question,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        when {
            message.isLoading -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extColors.routeSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "正在交叉计算并生成回答…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("analytics_qa_cancel_button")
                        ) {
                            Text("取消")
                        }
                    }
                }
            }

            !message.errorMessage.isNullOrBlank() -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = message.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRetry,
                            enabled = hasData,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("analytics_qa_retry_${message.id}")
                        ) {
                            Text("重试")
                        }
                    }
                }
            }

            !message.answerMarkdown.isNullOrBlank() -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extColors.routeSurface,
                    border = BorderStroke(0.5.dp, extColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        val blocks = remember(message.answerMarkdown) {
                            ChangelogParser.parseMarkdownBlocks(message.answerMarkdown)
                        }
                        MarkdownBlocksView(blocks = blocks)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${message.totalTokens} tokens",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoCodeFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { onCopy(message.answerMarkdown) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("analytics_qa_copy_${message.id}")
                            ) {
                                Icon(
                                    imageVector = AppIcons.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("复制", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
