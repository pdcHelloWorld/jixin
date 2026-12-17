package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.InlineTrackingState
import com.example.model.TrackingTraceNode
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily

@Composable
fun InlineTrackingTimelineCard(
    state: InlineTrackingState,
    onRetrySilentQuery: (String) -> Unit,
    onOpenManualPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is InlineTrackingState.Idle) return

    val extColors = LocalYouxinColors.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = when (state) {
                is InlineTrackingState.Loading -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                is InlineTrackingState.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                else -> extColors.cardBorder
            }
        ),
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("inline_tracking_timeline_card")
    ) {
        AnimatedContent(
            targetState = state,
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "inline_tracking_state_transition"
        ) { current ->
            when (current) {
                is InlineTrackingState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(extColors.routeSurface.copy(alpha = 0.55f))
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = current.statusText,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "单号 ${current.trackingNumber} · ${current.channel.shortLabel}查询中",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            strokeCap = StrokeCap.Round
                        )
                    }
                }

                is InlineTrackingState.Success -> {
                    val result = current.result
                    var expandedAll by remember(result.trackingNumber, result.fetchedAtMs) {
                        mutableStateOf(false)
                    }
                    val previewCount = 4
                    val displayedTraces = if (expandedAll || result.traces.size <= previewCount) {
                        result.traces
                    } else {
                        result.traces.take(previewCount)
                    }

                    val (badgeBg, badgeText) = when (result.statusLabel) {
                        "已签收" -> extColors.shippedBg to extColors.shippedText
                        "派送中" -> extColors.pendingBg to extColors.pendingText
                        else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Header bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(extColors.routeSurface.copy(alpha = 0.72f))
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = badgeBg
                            ) {
                                Text(
                                    text = result.statusLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = badgeText,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = result.carrierName.ifBlank {
                                            stringResource(R.string.label_realtime_tracking)
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(0.5.dp, extColors.cardBorder)
                                    ) {
                                        Text(
                                            text = result.channel.shortLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${result.trackingNumber} · 共 ${result.traces.size} 条轨迹",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRetrySilentQuery(result.trackingNumber) },
                                modifier = Modifier.testTag("refresh_inline_tracking_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = extColors.cardBorder, thickness = 0.5.dp)

                        // Vertical Timeline
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            displayedTraces.forEachIndexed { index, node ->
                                TimelineTraceRow(
                                    node = node,
                                    isLatest = index == 0,
                                    isLast = index == displayedTraces.lastIndex
                                )
                            }
                        }

                        if (result.traces.size > previewCount) {
                            HorizontalDivider(color = extColors.cardBorder, thickness = 0.5.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable { expandedAll = !expandedAll }
                                    .padding(vertical = 10.dp)
                                    .testTag("toggle_all_traces_button"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (expandedAll) {
                                        "收起历史轨迹"
                                    } else {
                                        "展开全部 ${result.traces.size} 条轨迹"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (expandedAll) {
                                        Icons.Rounded.KeyboardArrowUp
                                    } else {
                                        Icons.Rounded.KeyboardArrowDown
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                is InlineTrackingState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.05f))
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = AppIcons.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { onRetrySilentQuery(current.trackingNumber) },
                                modifier = Modifier.testTag("inline_tracking_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(text = stringResource(R.string.action_retry))
                            }
                            if (current.suggestManualPage) {
                                OutlinedButton(
                                    onClick = { onOpenManualPage(current.trackingNumber) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("inline_tracking_fallback_page_button")
                                ) {
                                    Icon(
                                        imageVector = AppIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "查件页",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }

                InlineTrackingState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun TimelineTraceRow(
    node: TrackingTraceNode,
    isLatest: Boolean,
    isLast: Boolean
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Left timeline indicator rail
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(20.dp)
        ) {
            Spacer(modifier = Modifier.height(3.dp))
            if (isLatest) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(primaryColor.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(primaryColor)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(extColors.mutedText.copy(alpha = 0.5f))
                )
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(1.5.dp)
                        .weight(1f)
                        .fillMaxHeight()
                        .background(extColors.cardBorder)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        // Right content
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 2.dp else 14.dp)
        ) {
            Text(
                text = node.description,
                style = if (isLatest) {
                    MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp
                    )
                } else {
                    MaterialTheme.typography.bodySmall.copy(
                        lineHeight = 18.sp
                    )
                },
                color = if (isLatest) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            if (node.time.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = node.time,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoCodeFontFamily,
                        fontSize = 11.sp
                    ),
                    color = if (isLatest) primaryColor else extColors.mutedText
                )
            }
        }
    }
}
