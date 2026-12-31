package com.example.ui.components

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ChangelogParser
import com.example.model.ActiveAiOrderFilter
import com.example.model.NlOrderQueryResult
import com.example.model.NlOrderQueryUiState
import com.example.model.NlQueryPhase
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils

private val QUICK_QUERY_SUGGESTIONS = listOf(
    "广东钢笔高价单",
    "今天广西的订单",
    "广东和广西占比",
    "在线填写按金额排"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiOrderQueryBottomSheet(
    state: NlOrderQueryUiState,
    loadedOrderCount: Int,
    currentTabLabel: String,
    onQueryTextChange: (String) -> Unit,
    onSubmitQuery: (String?) -> Unit,
    onCancelQuery: () -> Unit,
    onApplyFilter: (NlOrderQueryResult) -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp)
        ) {
            // Sheet Title Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = AppIcons.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.title_ai_order_query),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "当前「$currentTabLabel」已加载 $loadedOrderCount 单 · 自动脱敏本地筛选",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("ai_query_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Input Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = state.queryText,
                    onValueChange = onQueryTextChange,
                    placeholder = {
                        Text(
                            text = "如：最近广西超过20元的钢笔单",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (state.queryText.isNotBlank() && state.phase !is NlQueryPhase.Loading) {
                                onSubmitQuery(null)
                            }
                        }
                    ),
                    trailingIcon = {
                        if (state.queryText.isNotEmpty()) {
                            IconButton(onClick = { onQueryTextChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_query_input")
                )
                Button(
                    onClick = { onSubmitQuery(null) },
                    enabled = state.queryText.isNotBlank() && state.phase !is NlQueryPhase.Loading,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("ai_query_send_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "查询",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Suggestion Chips
            WrappingChipRow(
                horizontalSpacing = 8.dp,
                verticalSpacing = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                QUICK_QUERY_SUGGESTIONS.forEach { sample ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = state.phase !is NlQueryPhase.Loading) {
                                onSubmitQuery(sample)
                            }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extColors.routeSurface,
                            border = BorderStroke(0.5.dp, extColors.cardBorder)
                        ) {
                            Text(
                                text = sample,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (val phase = state.phase) {
                NlQueryPhase.Idle -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extColors.routeSurface,
                        border = BorderStroke(0.5.dp, extColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "不会发送寄/收件人姓名、手机号、详细地址或单号；AI 仅解析筛选条件与脱敏统计，实际筛选在手机本地完成。",
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 17.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                NlQueryPhase.Loading -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = extColors.routeSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "正在解析查询意图…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onCancelQuery) {
                                Text("取消")
                            }
                        }
                    }
                }

                is NlQueryPhase.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = phase.message,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = { onSubmitQuery(null) },
                                modifier = Modifier.testTag("ai_query_retry_button")
                            ) {
                                Text("重试")
                            }
                        }
                    }
                }

                is NlQueryPhase.Success -> {
                    val result = phase.result
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            val blocks = remember(result.answerMarkdown) {
                                ChangelogParser.parseMarkdownBlocks(result.answerMarkdown)
                            }
                            MarkdownBlocksView(blocks = blocks)

                            if (result.filterChips.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                WrappingChipRow(
                                    horizontalSpacing = 6.dp,
                                    verticalSpacing = 6.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    result.filterChips.forEach { chip ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                        ) {
                                            Text(
                                                text = chip,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "本地精准命中 ${result.matchedCount} 单 · 合计 ${TimeFilterUtils.formatMoney(result.matchedTotalAmount)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { onApplyFilter(result) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("ai_query_apply_filter_button")
                                ) {
                                    Text("应用筛选到当前订单列表（${result.matchedCount} 单）")
                                }
                            } else {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${result.totalTokens} tokens",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveAiFilterBanner(
    filter: ActiveAiOrderFilter,
    onReopenSheet: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_ai_filter_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Icon(
                imageVector = AppIcons.AutoFixHigh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            WrappingChipRow(
                horizontalSpacing = 5.dp,
                verticalSpacing = 4.dp,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onReopenSheet)
            ) {
                Text(
                    text = "AI 筛选",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                filter.chips.take(4).forEach { chip ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.testTag("clear_ai_filter_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清除 AI 筛选",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun WrappingChipRow(
    horizontalSpacing: Dp,
    verticalSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val rows = ArrayList<MutableList<Placeable>>()
        val rowHeights = ArrayList<Int>()
        var currentRow = ArrayList<Placeable>()
        var currentRowWidth = 0
        var currentRowHeight = 0
        var maxMeasuredWidth = 0

        for (measurable in measurables) {
            val placeable = measurable.measure(childConstraints)
            val neededWidth = if (currentRow.isEmpty()) placeable.width else currentRowWidth + hGap + placeable.width
            if (currentRow.isNotEmpty() && neededWidth > maxWidth) {
                rows.add(currentRow)
                rowHeights.add(currentRowHeight)
                maxMeasuredWidth = maxOf(maxMeasuredWidth, currentRowWidth)
                currentRow = ArrayList()
                currentRowWidth = placeable.width
                currentRowHeight = placeable.height
            } else {
                currentRowWidth = neededWidth
                currentRowHeight = maxOf(currentRowHeight, placeable.height)
            }
            currentRow.add(placeable)
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
            rowHeights.add(currentRowHeight)
            maxMeasuredWidth = maxOf(maxMeasuredWidth, currentRowWidth)
        }

        val totalHeight = rowHeights.sum() + (rowHeights.size - 1).coerceAtLeast(0) * vGap
        val layoutWidth = if (constraints.hasBoundedWidth) {
            maxMeasuredWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
        } else {
            maxMeasuredWidth.coerceAtLeast(constraints.minWidth)
        }
        val layoutHeight = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(layoutWidth, layoutHeight) {
            var y = 0
            rows.forEachIndexed { rowIndex, row ->
                var x = 0
                val rowHeight = rowHeights[rowIndex]
                row.forEach { placeable ->
                    val yOffset = (rowHeight - placeable.height) / 2
                    placeable.placeRelative(x, y + yOffset)
                    x += placeable.width + hGap
                }
                y += rowHeight + vGap
            }
        }
    }
}
