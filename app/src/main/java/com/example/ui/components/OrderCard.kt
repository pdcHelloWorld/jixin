package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.OrderJsonParser
import com.example.model.ChinaProvinces
import com.example.model.OrderItem
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OrderCard(
    order: OrderItem,
    onViewDetailClick: (OrderItem) -> Unit,
    onViewLogisticsClick: (OrderItem) -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onToggleSelect: (() -> Unit)? = null
) {
    val extColors = LocalYouxinColors.current

    val (statusBg, statusText, statusDot) = when {
        order.isShipped -> Triple(extColors.shippedBg, extColors.shippedText, extColors.shippedDot)
        order.statusName.contains("准备") -> Triple(extColors.preparingBg, extColors.preparingText, extColors.preparingDot)
        else -> Triple(extColors.pendingBg, extColors.pendingText, extColors.pendingDot)
    }

    val priceIntegerPart = String.format(Locale.CHINA, "%.2f", order.price)
    val cardBorderColor by animateColorAsState(
        targetValue = if (selectionMode && isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
        } else {
            extColors.cardBorder
        },
        animationSpec = tween(160),
        label = "order_card_border"
    )
    val cardContainerColor by animateColorAsState(
        targetValue = if (selectionMode && isSelected) {
            lerpColor(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.primaryContainer,
                0.28f
            )
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(160),
        label = "order_card_container"
    )

    val cardInteractionModifier = when {
        selectionMode -> Modifier
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = { onToggleSelect?.invoke() },
                onLongClick = { onToggleSelect?.invoke() }
            )
        onLongClick != null -> Modifier
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = {},
                onLongClick = onLongClick
            )
        else -> Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("order_card_${order.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = selectionMode,
            enter = expandHorizontally(
                animationSpec = tween(180),
                expandFrom = Alignment.Start
            ) + fadeIn(animationSpec = tween(150)),
            exit = shrinkHorizontally(
                animationSpec = tween(160),
                shrinkTowards = Alignment.Start
            ) + fadeOut(animationSpec = tween(120))
        ) {
            val checkboxInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(24.dp)
                    .clickable(
                        interactionSource = checkboxInteraction,
                        indication = null,
                        onClick = { onToggleSelect?.invoke() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                val circleFill by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    animationSpec = tween(150),
                    label = "checkbox_fill"
                )
                val circleStroke by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else extColors.mutedText.copy(alpha = 0.58f),
                    animationSpec = tween(150),
                    label = "checkbox_stroke"
                )
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(circleFill)
                        .border(width = 1.6.dp, color = circleStroke, shape = CircleShape)
                        .testTag("order_checkbox_${order.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已选中",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Exact concentric geometry: R_outer (22dp) - inset (12dp) = R_inner (10dp)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardContainerColor,
            border = BorderStroke(if (selectionMode && isSelected) 1.3.dp else 1.dp, cardBorderColor),
            shadowElevation = if (selectionMode && isSelected) 2.dp else 1.dp,
            modifier = Modifier.weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(cardInteractionModifier)
                    .padding(12.dp)
            ) {
            // Row 1: Status badge + Province chip + Order type chip | Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = statusBg
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusDot)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = order.statusName,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = statusText,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extColors.routeSurface,
                        border = BorderStroke(0.5.dp, extColors.cardBorder)
                    ) {
                        Text(
                            text = if (order.province.isBlank()) {
                                stringResource(R.string.province_unknown)
                            } else {
                                ChinaProvinces.shortName(order.province)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    val orderTypeBadge = remember(order.orderTypeLabel, order.orderType) {
                        order.orderTypeLabel.ifBlank {
                            OrderJsonParser.resolveOrderTypeBadgeLabel(order.orderType, "")
                        }
                    }
                    if (orderTypeBadge.isNotBlank()) {
                        val isPenOrder = order.orderType.equals("pen", ignoreCase = true) ||
                            orderTypeBadge.contains("钢笔")
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPenOrder) extColors.preparingBg else extColors.routeSurface,
                            border = BorderStroke(
                                0.5.dp,
                                if (isPenOrder) extColors.preparingDot.copy(alpha = 0.4f) else extColors.cardBorder
                            ),
                            modifier = Modifier.testTag("order_type_badge_${order.id}")
                        ) {
                            Text(
                                text = orderTypeBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isPenOrder) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isPenOrder) extColors.preparingText else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Price with tabular figures
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "¥",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = extColors.priceAccent,
                        modifier = Modifier.padding(bottom = 2.dp, end = 1.dp)
                    )
                    Text(
                        text = priceIntegerPart,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = extColors.priceAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(11.dp))

            // Row 2: Signature Sender -> Receiver Route Strip
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = extColors.routeSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Sender
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(extColors.senderBadgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.label_sender_short),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = extColors.senderBadgeText
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = order.senderName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Directional Arrow
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = extColors.mutedText,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Receiver
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(extColors.receiverBadgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.label_receiver_short),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = extColors.receiverBadgeText
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = order.receiverName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Row 3: Smart width-aware Order Time (1 line if space fits, clean 2 lines otherwise) + Action pills
            val rawTimeText = order.createTimeText.trim().ifBlank { "—" }
            val splitTime = remember(rawTimeText) { splitOrderDateTime(rawTimeText) }
            val detailLabel = stringResource(R.string.action_order_detail)
            val logisticsLabel = stringResource(R.string.action_view_logistics)
            val timeTextStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoCodeFontFamily,
                fontSize = 12.sp,
                fontFeatureSettings = "tnum"
            )
            val actionLabelStyle = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold
            )
            val density = LocalDensity.current
            val textMeasurer = rememberTextMeasurer()

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val maxRowWidthPx = constraints.maxWidth
                val useTwoLineTime = remember(
                    maxRowWidthPx,
                    rawTimeText,
                    splitTime,
                    order.isShipped,
                    detailLabel,
                    logisticsLabel,
                    density.density,
                    density.fontScale,
                    timeTextStyle,
                    actionLabelStyle
                ) {
                    if (splitTime == null) {
                        false
                    } else {
                        val timeWidthPx = textMeasurer.measure(
                            text = rawTimeText,
                            style = timeTextStyle,
                            maxLines = 1,
                            softWrap = false
                        ).size.width
                        val detailWidthPx = textMeasurer.measure(
                            text = detailLabel,
                            style = actionLabelStyle,
                            maxLines = 1,
                            softWrap = false
                        ).size.width
                        val logisticsWidthPx = if (order.isShipped) {
                            textMeasurer.measure(
                                text = logisticsLabel,
                                style = actionLabelStyle,
                                maxLines = 1,
                                softWrap = false
                            ).size.width
                        } else {
                            0
                        }
                        val fixedChromePx = with(density) {
                            // Clock (14) + gap (5) + middle breathing gap (10)
                            // + Detail pill chrome (11+14+4+11+2 = 42)
                            // + optional Shipped gap (6) + Logistics pill chrome (42)
                            val clockAndGap = 29.dp.roundToPx()
                            val detailChrome = 42.dp.roundToPx()
                            val logisticsChrome = if (order.isShipped) 48.dp.roundToPx() else 0
                            // Small extra margin prevents edge clipping across OEM font metrics
                            val safetyMargin = 6.dp.roundToPx()
                            clockAndGap + detailChrome + logisticsChrome + safetyMargin
                        }
                        val totalRequiredPx = timeWidthPx + detailWidthPx + logisticsWidthPx + fixedChromePx
                        totalRequiredPx > maxRowWidthPx
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = AppIcons.Schedule,
                            contentDescription = stringResource(R.string.label_order_time),
                            tint = extColors.mutedText,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        if (useTwoLineTime && splitTime != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = splitTime.first,
                                    style = timeTextStyle.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = splitTime.second,
                                    style = timeTextStyle.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp
                                    ),
                                    color = extColors.mutedText,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = rawTimeText,
                                style = timeTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Always available "详情" pill button for every order
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    if (selectionMode) {
                                        onToggleSelect?.invoke()
                                    } else {
                                        onViewDetailClick(order)
                                    }
                                }
                                .testTag("view_detail_${order.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (order.isShipped) {
                                    extColors.routeSurface
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (order.isShipped) {
                                        extColors.cardBorder
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    }
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Description,
                                        contentDescription = null,
                                        tint = if (order.isShipped) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = detailLabel,
                                        style = actionLabelStyle,
                                        color = if (order.isShipped) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        if (order.isShipped) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        if (selectionMode) {
                                            onToggleSelect?.invoke()
                                        } else {
                                            onViewLogisticsClick(order)
                                        }
                                    }
                                    .testTag("view_logistics_${order.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    )
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.LocalShipping,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = logisticsLabel,
                                            style = actionLabelStyle,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * Splits a standard order timestamp ("yyyy-MM-dd HH:mm:ss" or ISO "yyyy-MM-ddTHH:mm:ss")
 * into its date and clock components for balanced two-line display on narrow screens.
 */
internal fun splitOrderDateTime(raw: String): Pair<String, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val sepIndex = trimmed.indexOfFirst { it == ' ' || it == 'T' }
    if (sepIndex <= 0 || sepIndex >= trimmed.lastIndex) return null
    val datePart = trimmed.substring(0, sepIndex).trim()
    val timePart = trimmed.substring(sepIndex + 1).trim()
    if (datePart.isEmpty() || timePart.isEmpty()) return null
    return datePart to timePart
}

@Composable
fun OrderCardSkeleton(modifier: Modifier = Modifier) {
    val extColors = LocalYouxinColors.current
    val pulse = rememberInfiniteTransition(label = "skeleton_pulse")
    val alpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .alpha(alpha)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .width(62.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(extColors.cardBorder)
                    )
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(extColors.routeSurface)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(extColors.cardBorder)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(extColors.routeSurface)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(extColors.cardBorder)
            )
        }
    }
}
