package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BatchItemStatus
import com.example.model.BatchTimePreset
import com.example.model.BatchTimeRange
import com.example.model.ChinaProvinces
import com.example.model.BatchTrackingItem
import com.example.model.BatchTrackingTab
import com.example.model.TrackingResult
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.BatchTrackingUiState
import com.example.viewmodel.TimeFilterUtils
import kotlin.math.abs

@Composable
fun BatchTimeRangeSelectorBar(
    selectedRange: BatchTimeRange?,
    totalShippedInRange: Int,
    matchedItemCount: Int,
    filteredOutWithoutNumberCount: Int,
    isPreparingOrders: Boolean,
    onSelectPreset: (BatchTimePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val presets = if (selectedRange?.preset == BatchTimePreset.SELECTED_ORDERS) {
        listOf(BatchTimePreset.SELECTED_ORDERS) +
            BatchTimePreset.entries.filter { it != BatchTimePreset.SELECTED_ORDERS }
    } else {
        BatchTimePreset.entries.filter { it != BatchTimePreset.SELECTED_ORDERS }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 10.dp)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(presets, key = { it.name }) { preset ->
                    val active = selectedRange?.preset == preset
                    val bg by animateColorAsState(
                        targetValue = if (active) MaterialTheme.colorScheme.primary else extColors.routeSurface,
                        animationSpec = tween(180),
                        label = "batch_preset_bg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "batch_preset_fg"
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectPreset(preset) }
                            .testTag("batch_time_preset_${preset.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = bg,
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else extColors.cardBorder
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                            ) {
                                if (preset == BatchTimePreset.CUSTOM || preset == BatchTimePreset.AFTER_ORDER) {
                                    Icon(
                                        imageVector = if (preset == BatchTimePreset.CUSTOM) {
                                            Icons.Rounded.DateRange
                                        } else {
                                            Icons.Rounded.Search
                                        },
                                        contentDescription = null,
                                        tint = fg,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (selectedRange != null && !isPreparingOrders) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = AppIcons.Schedule,
                            contentDescription = null,
                            tint = extColors.mutedText,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = selectedRange.displayLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoCodeFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val summaryText = if (filteredOutWithoutNumberCount > 0) {
                        "有单号 $matchedItemCount · 无单号 $filteredOutWithoutNumberCount"
                    } else {
                        "已发货 $totalShippedInRange · 单号 $matchedItemCount"
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun BatchActionControlCard(
    state: BatchTrackingUiState,
    trackingPhoneTail: String,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryFailedAndNoTrace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val total = state.items.size
    val completed = state.completedCount
    val progress = if (total > 0) completed.toFloat() / total.toFloat() else 0f

    // Exact concentric geometry: R_outer (22dp) - inset (12dp) = R_inner (10dp)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.isBatchRunning) {
                    Button(
                        onClick = onPause,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("batch_pause_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.PauseCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_batch_pause),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else {
                    val primaryText = when {
                        completed == 0 -> "一键批量查询 ($total 单)"
                        state.pendingCount > 0 -> "继续批量查询 (剩 ${state.pendingCount} 单)"
                        else -> "重新批量查询全部 ($total 单)"
                    }
                    Button(
                        onClick = {
                            if (completed >= total && state.pendingCount == 0) {
                                onRetryAll()
                            } else {
                                onStartOrResume()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("batch_start_query_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.TravelExplore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = primaryText,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (state.retryableCount > 0 && completed > 0) {
                        OutlinedButton(
                            onClick = onRetryFailedAndNoTrace,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, extColors.cardBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("batch_retry_failed_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "补查 ${state.retryableCount}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }

            if (state.isBatchRunning || completed > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (state.isBatchRunning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        val liveText = if (state.isBatchRunning) {
                            val curNo = state.activeQueryTrackingNumber.orEmpty()
                            val step = state.activeLiveStepText.ifBlank { "正在静默查询中国邮政…" }
                            if (curNo.isNotBlank()) "$curNo · $step" else step
                        } else if (completed >= total) {
                            "批量查询已完成 · 尾号 $trackingPhoneTail 自动核验"
                        } else {
                            "已暂停 · 剩余 ${state.pendingCount} 单待查"
                        }
                        Text(
                            text = liveText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "$completed/$total",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoCodeFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    strokeCap = StrokeCap.Round,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

@Composable
fun BatchCategoryTabBar(
    backdrop: LiquidGlassBackdropState?,
    tabPositionProvider: () -> Float,
    hasTraceCount: Int,
    noTraceCount: Int,
    abnormalCount: Int,
    onSelectTab: (BatchTrackingTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val isDark = isSystemInDarkTheme()
    val tabs = BatchTrackingTab.entries

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isCompactWidth = maxWidth < 360.dp
        val labelFontSize = if (isCompactWidth) 11.5.sp else 12.5.sp
        val badgeFontSize = if (isCompactWidth) 10.5.sp else 11.sp
        val itemHorizontalPad = if (isCompactWidth) 4.dp else 6.dp
        val badgeHorizontalPad = if (isCompactWidth) 4.5.dp else 6.dp

        LiquidGlassBottomTabBar(
            tabCount = tabs.size,
            backdrop = backdrop,
            tabPositionProvider = tabPositionProvider,
            onSelectIndex = { index ->
                tabs.getOrNull(index)?.let(onSelectTab)
            }
        ) { livePosition ->
            val inactiveLabelColor = if (isDark) {
                Color.White.copy(alpha = 0.84f)
            } else {
                Color(0xFF0F172A).copy(alpha = 0.86f)
            }
            tabs.forEachIndexed { index, tab ->
                val focus = (1f - abs(livePosition - index)).coerceIn(0f, 1f)
                val count = when (tab) {
                    BatchTrackingTab.HAS_TRACE -> hasTraceCount
                    BatchTrackingTab.NO_TRACE -> noTraceCount
                    BatchTrackingTab.ABNORMAL -> abnormalCount
                }
                val accentColor = when (tab) {
                    BatchTrackingTab.HAS_TRACE -> if (isDark) Color(0xFF34D399) else extColors.shippedText
                    BatchTrackingTab.NO_TRACE -> if (isDark) Color(0xFF7DD3FC) else MaterialTheme.colorScheme.primary
                    BatchTrackingTab.ABNORMAL -> MaterialTheme.colorScheme.error
                }
                val inactiveBadgeBg = if (tab == BatchTrackingTab.ABNORMAL && count > 0) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                } else if (isDark) {
                    Color.White.copy(alpha = 0.12f)
                } else {
                    Color.Black.copy(alpha = 0.08f)
                }
                val inactiveBadgeText = if (tab == BatchTrackingTab.ABNORMAL && count > 0) {
                    MaterialTheme.colorScheme.error
                } else {
                    inactiveLabelColor
                }
                val labelColor = lerpColor(inactiveLabelColor, accentColor, focus)
                val badgeBg = lerpColor(
                    inactiveBadgeBg,
                    accentColor.copy(alpha = if (isDark) 0.22f else 0.14f),
                    focus
                )
                val badgeText = lerpColor(inactiveBadgeText, accentColor, focus)

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            onClick {
                                onSelectTab(tab)
                                true
                            }
                        }
                        .testTag("batch_tab_${tab.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = itemHorizontalPad),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (focus >= 0.5f) FontWeight.Bold else FontWeight.Medium,
                                fontSize = labelFontSize
                            ),
                            color = labelColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(if (isCompactWidth) 3.dp else 4.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoCodeFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = badgeFontSize
                                ),
                                color = badgeText,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = badgeHorizontalPad, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BatchOrderTraceCard(
    item: BatchTrackingItem,
    onCopyTracking: (String) -> Unit,
    onQuerySingle: (String) -> Unit,
    onOpenManualPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    var timelineExpanded by rememberSaveable(item.itemId) { mutableStateOf(false) }

    val borderColor = when (item.status) {
        BatchItemStatus.ABNORMAL -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
        BatchItemStatus.QUERYING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> extColors.cardBorder
    }

    // Exact concentric geometry: R_outer (22dp) - inset (12dp) = R_inner (10dp)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (item.status == BatchItemStatus.ABNORMAL || item.status == BatchItemStatus.QUERYING) 1.2.dp else 1.dp,
            color = borderColor
        ),
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("batch_order_card_${item.trackingNumber}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Top Row: Sender -> Receiver + Amount
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = item.order.senderName.ifBlank { "未知寄件人" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = extColors.mutedText,
                        modifier = Modifier
                            .padding(horizontal = 5.dp)
                            .size(13.dp)
                    )
                    Text(
                        text = item.order.receiverName.ifBlank { "未知收件人" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = TimeFilterUtils.formatMoney(item.order.price),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = extColors.priceAccent
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Subtitle Row: Province + Order Create Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = listOfNotNull(
                        item.order.province.takeIf { it.isNotBlank() }?.let(ChinaProvinces::shortName),
                        item.order.createTimeText.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = extColors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (item.updatedAtMs > 0L) {
                    Text(
                        text = "查于 ${TimeFilterUtils.formatClockTime(item.updatedAtMs)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoCodeFontFamily,
                            fontSize = 10.5.sp
                        ),
                        color = extColors.mutedText
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Tracking Number Strip + Copy + Single Query + Open China Post Page
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = extColors.routeSurface,
                border = BorderStroke(0.5.dp, extColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.LocalShipping,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = item.trackingNumber,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = MonoCodeFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onCopyTracking(item.trackingNumber) },
                        modifier = Modifier.testTag("batch_copy_${item.trackingNumber}")
                    ) {
                        Icon(
                            imageVector = AppIcons.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy_logistics),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { onQuerySingle(item.itemId) },
                        enabled = item.status != BatchItemStatus.QUERYING,
                        modifier = Modifier.testTag("batch_requery_${item.trackingNumber}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_batch_single_query),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { onOpenManualPage(item.trackingNumber) },
                        modifier = Modifier.testTag("batch_open_page_${item.trackingNumber}")
                    ) {
                        Icon(
                            imageVector = AppIcons.OpenInNew,
                            contentDescription = stringResource(R.string.action_open_tracking_page),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Inline Trajectory / Status / Exception Box directly underneath the order!
            when (item.status) {
                BatchItemStatus.QUERYING -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = item.statusDetail.ifBlank { "正在静默查询中国邮政实时轨迹…" },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                BatchItemStatus.PENDING -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extColors.routeSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.HourglassEmpty,
                                contentDescription = null,
                                tint = extColors.mutedText,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item.statusDetail.ifBlank { "等待批量查询，点击上方「一键批量查询」开始" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                BatchItemStatus.NO_TRACE -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extColors.pendingBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Schedule,
                                contentDescription = null,
                                tint = extColors.pendingText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item.statusDetail.ifBlank { "暂未查询到物流轨迹（可能刚发货尚未上网）" },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = extColors.pendingText
                            )
                        }
                    }
                }

                BatchItemStatus.HAS_TRACE -> {
                    item.trackingResult?.let { result ->
                        InlineBatchTraceBlock(
                            result = result,
                            isAnomaly = false,
                            anomalyNotice = null,
                            expanded = timelineExpanded,
                            onToggleExpand = { timelineExpanded = !timelineExpanded }
                        )
                    }
                }

                BatchItemStatus.ABNORMAL -> {
                    if (item.trackingResult != null && item.isPostalAnomaly) {
                        InlineBatchTraceBlock(
                            result = item.trackingResult,
                            isAnomaly = true,
                            anomalyNotice = item.statusDetail,
                            expanded = timelineExpanded,
                            onToggleExpand = { timelineExpanded = !timelineExpanded }
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.22f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.statusDetail.ifBlank { "自动查询异常，请点击重试或跳转查件页" },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.error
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
private fun InlineBatchTraceBlock(
    result: TrackingResult,
    isAnomaly: Boolean,
    anomalyNotice: String?,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val latest = result.traces.firstOrNull() ?: return
    val hasMore = result.traces.size > 1

    val (pillBg, pillText) = when {
        isAnomaly -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f) to MaterialTheme.colorScheme.error
        result.statusLabel == "已签收" -> extColors.shippedBg to extColors.shippedText
        result.statusLabel == "派送中" -> extColors.preparingBg to extColors.preparingText
        else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    }

    val containerBg = if (isAnomaly) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.06f)
    } else {
        extColors.shippedBg.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerBg,
        border = BorderStroke(
            1.dp,
            if (isAnomaly) MaterialTheme.colorScheme.error.copy(alpha = 0.25f) else extColors.shippedDot.copy(alpha = 0.22f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillBg
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            imageVector = if (isAnomaly) AppIcons.WarningAmber else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = pillText,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isAnomaly && !anomalyNotice.isNullOrBlank()) anomalyNotice else result.statusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = pillText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (latest.time.isNotBlank()) {
                    Text(
                        text = latest.time,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoCodeFontFamily,
                            fontSize = 11.sp
                        ),
                        color = extColors.mutedText
                    )
                }
            }

            Spacer(modifier = Modifier.height(7.dp))

            Text(
                text = latest.description,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            AnimatedVisibility(
                visible = expanded && hasMore,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    val remaining = result.traces.drop(1)
                    remaining.forEachIndexed { idx, node ->
                        val isLast = idx == remaining.lastIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(16.dp)
                            ) {
                                Spacer(modifier = Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(extColors.mutedText.copy(alpha = 0.55f))
                                )
                                if (!isLast) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.5.dp)
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .padding(vertical = 2.dp)
                                            .background(extColors.cardBorder)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = if (isLast) 2.dp else 8.dp)
                            ) {
                                Text(
                                    text = node.description,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (node.time.isNotBlank()) {
                                    Text(
                                        text = node.time,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MonoCodeFontFamily,
                                            fontSize = 10.5.sp
                                        ),
                                        color = extColors.mutedText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (hasMore) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleExpand),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = if (expanded) "收起历史轨迹" else "展开全部 ${result.traces.size} 条轨迹",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
