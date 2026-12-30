package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.viewmodel.RangePillDirection

/**
 * WeChat-style floating range-select capsule ("↓ 选择到这里" / "↑ 选择到这里").
 */
@Composable
fun WeChatRangeSelectPill(
    direction: RangePillDirection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPillVisualBoundsChanged: ((topInRoot: Float, bottomInRoot: Float) -> Unit)? = null
) {
    val extColors = LocalYouxinColors.current
    val isDark = isSystemInDarkTheme()
    val pillBg = if (isDark) {
        Color(0xFF1F2A3C)
    } else {
        Color.White
    }
    val contentColor = if (isDark) {
        Color(0xFFBFD3F2)
    } else {
        Color(0xFF516684)
    }
    val testTag = if (direction == RangePillDirection.DOWN_TO_HERE) {
        "select_range_down_pill"
    } else {
        "select_range_up_pill"
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = pillBg,
            border = BorderStroke(
                width = 0.6.dp,
                color = if (isDark) Color.White.copy(alpha = 0.14f) else extColors.cardBorder
            ),
            shadowElevation = if (isDark) 8.dp else 5.dp,
            modifier = if (onPillVisualBoundsChanged != null) {
                Modifier.onGloballyPositioned { coords ->
                    val bounds = coords.boundsInRoot()
                    if (bounds.height > 0f) {
                        onPillVisualBoundsChanged(bounds.top, bounds.bottom)
                    }
                }
            } else {
                Modifier
            }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                VerticalShaftArrowIcon(
                    pointDown = direction == RangePillDirection.DOWN_TO_HERE,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "选择到这里",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.2.sp
                    ),
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Floating Liquid Glass circular quick-jump arrow shown on top-right ("↑") when scrolling up
 * toward newer orders, or bottom-right ("↓") when scrolling down toward older orders.
 */
@Composable
fun FloatingScrollJumpButton(
    pointUp: Boolean,
    backdrop: LiquidGlassBackdropState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val outerSpec = LiquidGlassDefaults.floatingTabBarSpec(isDark = isDark)
    val iconColor = if (isDark) {
        Color.White.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.primary
    }
    val testTag = if (pointUp) "scroll_jump_newest_button" else "scroll_jump_oldest_button"

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .liquidGlassSurface(
                    backdrop = backdrop,
                    spec = outerSpec
                ),
            contentAlignment = Alignment.Center
        ) {
            VerticalShaftArrowIcon(
                pointDown = !pointUp,
                tint = iconColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun VerticalShaftArrowIcon(
    pointDown: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val strokeWidth = (w * 0.145f).coerceAtLeast(1.8f)

        val topY = h * 0.14f
        val bottomY = h * 0.86f
        val tipY = if (pointDown) bottomY else topY
        val headBackY = if (pointDown) h * 0.56f else h * 0.44f
        val wingX = w * 0.26f

        drawLine(
            color = tint,
            start = Offset(cx, topY),
            end = Offset(cx, bottomY),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        val head = Path().apply {
            moveTo(cx - wingX, headBackY)
            lineTo(cx, tipY)
            lineTo(cx + wingX, headBackY)
        }
        drawPath(
            path = head,
            color = tint,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}

/**
 * Floating Liquid Glass bottom action bar shown while multi-selecting orders on 近两天已发货.
 * Shares the exact same Kyant0 glass material (`floatingTabBarSpec`) as [FloatingLiquidOrderTabBar].
 */
@Composable
fun BatchSelectionBottomBar(
    backdrop: LiquidGlassBackdropState?,
    selectedCount: Int,
    allSelected: Boolean,
    onCancel: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onConfirmBatchTrack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val outerSpec = LiquidGlassDefaults.floatingTabBarSpec(isDark = isDark)
    val subtleChipBg = if (isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.068f)
    }
    val subtleChipRim = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.26f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.14f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.86f),
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.64f)
            )
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .liquidGlassSurface(
                backdrop = backdrop,
                spec = outerSpec
            )
            .testTag("batch_selection_bottom_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("selection_cancel_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(subtleChipBg)
                            .border(0.8.dp, subtleChipRim, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "退出多选",
                            tint = if (isDark) Color.White.copy(alpha = 0.86f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(2.dp))

                Text(
                    text = "已选 $selectedCount 单",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isDark) Color.White.copy(alpha = 0.94f) else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleSelectAll)
                        .testTag("selection_toggle_all_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(subtleChipBg)
                            .border(0.8.dp, subtleChipRim, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (allSelected) "全不选" else "全选",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (isDark) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Button(
                onClick = onConfirmBatchTrack,
                enabled = selectedCount > 0,
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .height(44.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("selection_batch_track_button")
            ) {
                Icon(
                    imageVector = AppIcons.LocalShipping,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "批量查物流",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1
                )
            }
        }
    }
}
