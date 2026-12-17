package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.OrderTab
import com.example.model.ProvinceScope
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors

@Composable
fun ProvinceSwitcherPill(
    selectedScope: ProvinceScope,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isGuangdong = selectedScope == ProvinceScope.GUANGDONG

    val pillBg by animateColorAsState(
        targetValue = if (isGuangdong) {
            Color.White.copy(alpha = 0.17f)
        } else {
            Color(0xFF7DD3FC).copy(alpha = 0.20f)
        },
        animationSpec = tween(280),
        label = "province_pill_bg"
    )
    val pillBorder by animateColorAsState(
        targetValue = if (isGuangdong) {
            Color.White.copy(alpha = 0.28f)
        } else {
            Color(0xFFBAE6FD).copy(alpha = 0.45f)
        },
        animationSpec = tween(280),
        label = "province_pill_border"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isGuangdong) Color(0xFFFDE68A) else Color(0xFF7DD3FC),
        animationSpec = tween(280),
        label = "province_icon_tint"
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "province_arrow_rotation"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .testTag("province_switcher_button"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = pillBg,
            border = BorderStroke(1.dp, pillBorder)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 9.dp, end = 6.dp, top = 4.5.dp, bottom = 4.5.dp)
            ) {
                AnimatedContent(
                    targetState = selectedScope,
                    transitionSpec = {
                        val goingDown = targetState == ProvinceScope.NON_GUANGDONG
                        val enterOffset = if (goingDown) { h: Int -> h / 2 } else { h: Int -> -h / 2 }
                        val exitOffset = if (goingDown) { h: Int -> -h / 2 } else { h: Int -> h / 2 }
                        (slideInVertically(animationSpec = tween(220), initialOffsetY = enterOffset) +
                            fadeIn(animationSpec = tween(200)))
                            .togetherWith(
                                slideOutVertically(animationSpec = tween(200), targetOffsetY = exitOffset) +
                                    fadeOut(animationSpec = tween(160))
                            )
                    },
                    label = "province_label_odometer"
                ) { scope ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (scope == ProvinceScope.GUANGDONG) {
                                Icons.Rounded.LocationOn
                            } else {
                                AppIcons.Public
                            },
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (scope == ProvinceScope.GUANGDONG) {
                                stringResource(R.string.province_guangdong)
                            } else {
                                stringResource(R.string.province_non_guangdong)
                            },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.action_switch_province),
                    tint = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier
                        .size(15.dp)
                        .rotate(arrowRotation)
                )
            }
        }
    }
}

@Composable
fun ProvinceSwitcherPopover(
    expanded: Boolean,
    selectedScope: ProvinceScope,
    selectedTab: OrderTab,
    provinceCounts: Map<ProvinceScope, Int>,
    onSelectScope: (ProvinceScope) -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val haptic = LocalHapticFeedback.current

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(x = 0.dp, y = 4.dp),
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 14.dp,
        border = BorderStroke(1.dp, extColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .width(268.dp)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.province_switcher_title),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extColors.routeSurface
                ) {
                    Text(
                        text = if (selectedTab == OrderTab.PENDING_SHIPMENT) {
                            stringResource(R.string.tab_pending_shipment)
                        } else {
                            stringResource(R.string.tab_recent_shipped)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            ProvinceOptionCard(
                title = stringResource(R.string.province_guangdong),
                subtitle = stringResource(R.string.province_guangdong_desc),
                icon = Icons.Rounded.LocationOn,
                count = provinceCounts[ProvinceScope.GUANGDONG],
                selected = selectedScope == ProvinceScope.GUANGDONG,
                accentColor = MaterialTheme.colorScheme.primary,
                accentBg = MaterialTheme.colorScheme.primaryContainer,
                testTag = "province_option_guangdong",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectScope(ProvinceScope.GUANGDONG)
                    onDismiss()
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            ProvinceOptionCard(
                title = stringResource(R.string.province_non_guangdong),
                subtitle = stringResource(R.string.province_non_guangdong_desc),
                icon = AppIcons.Public,
                count = provinceCounts[ProvinceScope.NON_GUANGDONG],
                selected = selectedScope == ProvinceScope.NON_GUANGDONG,
                accentColor = Color(0xFF0284C7),
                accentBg = Color(0xFFE0F2FE),
                testTag = "province_option_non_guangdong",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectScope(ProvinceScope.NON_GUANGDONG)
                    onDismiss()
                }
            )
        }
    }
}

@Composable
private fun ProvinceOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    count: Int?,
    selected: Boolean,
    accentColor: Color,
    accentBg: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val containerColor by animateColorAsState(
        targetValue = if (selected) accentBg.copy(alpha = 0.52f) else Color.Transparent,
        animationSpec = tween(220),
        label = "province_option_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.36f) else Color.Transparent,
        animationSpec = tween(220),
        label = "province_option_border"
    )

    // Exact concentric geometry: Popover R_outer (20dp) - inset (8dp) = R_inner (12dp)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (selected) accentColor else extColors.routeSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (count != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) {
                            accentColor.copy(alpha = 0.14f)
                        } else {
                            extColors.routeSurface
                        }
                    ) {
                        Text(
                            text = "${count}单",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
