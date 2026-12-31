package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AuthStatus
import com.example.model.OrderTab
import com.example.model.ProvinceScope
import com.example.model.ScanProgress
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Collapses vertical space continuously from 1f (expanded) down to 0f (collapsed)
 * in lockstep with nested scroll without triggering layout jitter.
 */
private fun Modifier.collapsibleHeight(collapseFraction: Float): Modifier =
    this
        .clipToBounds()
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val expandFactor = (1f - collapseFraction).coerceIn(0f, 1f)
            val targetHeight = (placeable.height * expandFactor).roundToInt()
            layout(placeable.width, targetHeight) {
                if (targetHeight > 0) {
                    placeable.placeRelative(0, 0)
                }
            }
        }

@Composable
fun CollapsibleOrdersHeader(
    collapseFraction: Float,
    selectedTab: OrderTab,
    selectedProvinceScope: ProvinceScope,
    provinceCounts: Map<ProvinceScope, Int>,
    filteredCount: Int,
    totalAmount: Double,
    averageOrderPrice: Double,
    authStatus: AuthStatus,
    hasAvailableUpdate: Boolean,
    isLoadingOrRefreshing: Boolean,
    scanProgress: ScanProgress,
    lastSyncMs: Long?,
    searchQuery: String,
    isSearchingLogistics: Boolean,
    logisticsSearchStatus: String,
    filterState: TimeFilterState,
    searchFocusRequester: FocusRequester,
    onSelectProvinceScope: (ProvinceScope) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onCompactSearchClick: () -> Unit,
    onSelectPreset: (TimePreset) -> Unit,
    onResetTimeFilter: () -> Unit,
    onBatchTrackingClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
    refreshEnabled: Boolean = true
) {
    val extColors = LocalYouxinColors.current
    val haptic = LocalHapticFeedback.current
    val headerBackdrop = rememberLiquidGlassBackdrop()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val clampedCollapse = collapseFraction.coerceIn(0f, 1f)
    val expandedAlpha = (1f - clampedCollapse * 1.65f).coerceIn(0f, 1f)
    val compactAlpha = ((clampedCollapse - 0.32f) / 0.68f).coerceIn(0f, 1f)
    val headerBottomPad = lerp(14.dp, 8.dp, clampedCollapse)
    var provinceMenuExpanded by remember { mutableStateOf(false) }

    val isGuangdong = selectedProvinceScope == ProvinceScope.GUANGDONG
    val animatedHeaderStart by animateColorAsState(
        targetValue = if (isGuangdong) extColors.headerStart else Color(0xFF102A4C),
        animationSpec = tween(durationMillis = 380),
        label = "header_start"
    )
    val animatedHeaderMid by animateColorAsState(
        targetValue = if (isGuangdong) extColors.headerMid else Color(0xFF16436E),
        animationSpec = tween(durationMillis = 380),
        label = "header_mid"
    )
    val animatedHeaderEnd by animateColorAsState(
        targetValue = if (isGuangdong) extColors.headerEnd else Color(0xFF1F637F),
        animationSpec = tween(durationMillis = 380),
        label = "header_end"
    )
    val accentHighlight by animateColorAsState(
        targetValue = if (isGuangdong) Color(0xFFFDE68A) else Color(0xFF7DD3FC),
        animationSpec = tween(durationMillis = 340),
        label = "header_accent_highlight"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        // Sticky Indigo/Maritime Dock (always keeps KPI summary + Avg Price + Scope Switcher pinned at top)
        Surface(
            shadowElevation = lerp(2.dp, 8.dp, clampedCollapse),
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                // Dedicated luminous gradient backdrop layer sampled by KPI Liquid Glass cards
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .liquidGlassBackdrop(headerBackdrop)
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    animatedHeaderStart,
                                    animatedHeaderMid,
                                    animatedHeaderEnd
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(1000f, 700f)
                            )
                        )
                        .drawWithCache {
                            val topRightCenter = Offset(size.width * 0.88f, size.height * 0.22f)
                            val topRightRadius = (size.width * 0.48f).coerceAtLeast(1f)
                            val topRightBrush = Brush.radialGradient(
                                colors = listOf(accentHighlight, Color.Transparent),
                                center = topRightCenter,
                                radius = topRightRadius
                            )
                            val bottomLeftCenter = Offset(size.width * 0.16f, size.height * 0.86f)
                            val bottomLeftRadius = (size.width * 0.46f).coerceAtLeast(1f)
                            val bottomLeftBrush = Brush.radialGradient(
                                colors = listOf(Color.White, Color.Transparent),
                                center = bottomLeftCenter,
                                radius = bottomLeftRadius
                            )
                            val topMidCenter = Offset(size.width * 0.56f, size.height * 0.10f)
                            val topMidRadius = size.height * 0.62f

                            onDrawBehind {
                                val fade = 1f - clampedCollapse * 0.35f
                                drawCircle(
                                    brush = topRightBrush,
                                    radius = topRightRadius,
                                    center = topRightCenter,
                                    alpha = 0.22f * fade
                                )
                                drawCircle(
                                    brush = bottomLeftBrush,
                                    radius = bottomLeftRadius,
                                    center = bottomLeftCenter,
                                    alpha = 0.16f * fade
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = topMidRadius,
                                    center = topMidCenter,
                                    alpha = 0.06f * (1f - clampedCollapse * 0.4f)
                                )
                            }
                        }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = statusBarTop + lerp(8.dp, 4.dp, clampedCollapse),
                            bottom = headerBottomPad
                        )
                ) {
                    // Row 1: Morphs seamlessly between Brand + Province Switcher (expanded) and Compact 2-Line KPI Pill (collapsed)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            // Expanded Brand + Interactive Province Switcher Pill
                            if (expandedAlpha > 0.01f) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = expandedAlpha
                                        translationY = -8.dp.toPx() * clampedCollapse
                                    }
                                ) {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    ProvinceSwitcherPill(
                                        selectedScope = selectedProvinceScope,
                                        expanded = provinceMenuExpanded,
                                        onClick = { provinceMenuExpanded = !provinceMenuExpanded }
                                    )
                                }
                            }

                            // Collapsed Sticky 2-Line Compact KPI Pill (Crystal Liquid Glass over header backdrop)
                            if (compactAlpha > 0.01f) {
                                val compactSpec = LiquidGlassDefaults.compactKpiPillSpec()
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .graphicsLayer {
                                            alpha = compactAlpha
                                            translationY = 8.dp.toPx() * (1f - compactAlpha)
                                        }
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            provinceMenuExpanded = !provinceMenuExpanded
                                        }
                                        .testTag("compact_kpi_pill"),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Box(
                                        modifier = Modifier.liquidGlassSurface(
                                            backdrop = headerBackdrop,
                                            spec = compactSpec
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "$filteredCount 单",
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = Color.White,
                                                    maxLines = 1
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .padding(horizontal = 7.dp)
                                                        .width(1.dp)
                                                        .height(11.dp)
                                                        .background(Color.White.copy(alpha = 0.35f))
                                                )
                                                Text(
                                                    text = TimeFilterUtils.formatMoney(totalAmount),
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = accentHighlight,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(1.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isGuangdong) {
                                                        Icons.Rounded.LocationOn
                                                    } else {
                                                        AppIcons.Public
                                                    },
                                                    contentDescription = null,
                                                    tint = accentHighlight,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(
                                                    text = if (isGuangdong) {
                                                        stringResource(R.string.province_guangdong)
                                                    } else {
                                                        stringResource(R.string.province_non_guangdong)
                                                    },
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = Color.White.copy(alpha = 0.92f),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = stringResource(R.string.action_switch_province),
                                                    tint = Color.White.copy(alpha = 0.78f),
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = "·",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                    color = Color.White.copy(alpha = 0.55f),
                                                    modifier = Modifier.padding(horizontal = 4.dp)
                                                )
                                                Text(
                                                    text = "${stringResource(R.string.kpi_avg_price_short)} ${TimeFilterUtils.formatMoney(averageOrderPrice)}",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = Color.White.copy(alpha = 0.90f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Shared Anchored Floating Province Switcher Popover
                            ProvinceSwitcherPopover(
                                expanded = provinceMenuExpanded,
                                selectedScope = selectedProvinceScope,
                                selectedTab = selectedTab,
                                provinceCounts = provinceCounts,
                                onSelectScope = onSelectProvinceScope,
                                onDismiss = { provinceMenuExpanded = false }
                            )
                        }

                        // Compact Search quick-trigger button (visible once collapsed)
                        if (compactAlpha > 0.05f) {
                            Box(
                                contentAlignment = Alignment.TopEnd,
                                modifier = Modifier.graphicsLayer {
                                    alpha = compactAlpha
                                    scaleX = 0.85f + 0.15f * compactAlpha
                                    scaleY = 0.85f + 0.15f * compactAlpha
                                }
                            ) {
                                IconButton(
                                    onClick = onCompactSearchClick,
                                    modifier = Modifier.testTag("compact_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.action_open_search),
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                if (searchQuery.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 11.dp, end = 11.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(accentHighlight)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onBatchTrackingClick,
                            modifier = Modifier.testTag("batch_tracking_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.FactCheck,
                                contentDescription = stringResource(R.string.action_batch_tracking),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        IconButton(
                            onClick = onRefreshClick,
                            enabled = refreshEnabled,
                            modifier = Modifier
                                .alpha(if (refreshEnabled) 1f else 0.38f)
                                .testTag("refresh_orders_button")
                        ) {
                            SpinningRefreshIcon(
                                isSpinning = isLoadingOrRefreshing,
                                contentDescription = stringResource(R.string.action_refresh)
                            )
                        }

                        Box(contentAlignment = Alignment.TopEnd) {
                            IconButton(
                                onClick = onAccountClick,
                                modifier = Modifier.testTag("account_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.title_app_settings),
                                    tint = Color.White,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            val statusDotColor = when {
                                hasAvailableUpdate -> Color(0xFFFF6B6B)
                                authStatus == AuthStatus.AUTHENTICATED -> Color(0xFF34D399)
                                authStatus == AuthStatus.LOGGING_IN || authStatus == AuthStatus.CHECKING -> Color(0xFFFBBF24)
                                else -> Color(0xFFF87171)
                            }
                            Box(
                                modifier = Modifier
                                    .padding(top = 11.dp, end = 11.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor)
                            )
                        }
                    }

                    // Collapsible Full Hero KPI Card (folds cleanly away on scroll down)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .collapsibleHeight(clampedCollapse)
                            .graphicsLayer {
                                alpha = expandedAlpha
                                translationY = -10.dp.toPx() * clampedCollapse
                            }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, start = 16.dp, end = 16.dp)
                        ) {
                            ExpandedKpiCard(
                                headerBackdrop = headerBackdrop,
                                filteredCount = filteredCount,
                                totalAmount = totalAmount,
                                averageOrderPrice = averageOrderPrice,
                                accentHighlight = accentHighlight,
                                authStatus = authStatus,
                                isLoadingOrRefreshing = isLoadingOrRefreshing,
                                scanProgress = scanProgress,
                                lastSyncMs = lastSyncMs
                            )
                        }
                    }
                }
            }
        }

        // Thin loading line under collapsed sticky dock when refreshing while scrolled
        if (isLoadingOrRefreshing && compactAlpha > 0.3f) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer
            )
        }

        // Collapsible Search Bar + Time Filter Chips Shelf
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .collapsibleHeight(clampedCollapse)
                .graphicsLayer {
                    alpha = (1f - clampedCollapse * 1.45f).coerceIn(0f, 1f)
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp)
            ) {
                OrderSearchBar(
                    query = searchQuery,
                    isSearchingLogistics = isSearchingLogistics,
                    logisticsSearchStatus = logisticsSearchStatus,
                    focusRequester = searchFocusRequester,
                    onQueryChange = onSearchQueryChange,
                    onClear = onClearSearch,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                TimeFilterBar(
                    selectedTab = selectedTab,
                    filterState = filterState,
                    onSelectPreset = onSelectPreset,
                    onResetTimeFilter = onResetTimeFilter
                )
            }
        }
    }
}

@Composable
private fun SpinningRefreshIcon(
    isSpinning: Boolean,
    contentDescription: String
) {
    if (isSpinning) {
        val spinTransition = rememberInfiniteTransition(label = "refresh_spin")
        val refreshAngle = spinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "refresh_angle"
        )
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { rotationZ = refreshAngle.value }
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun ExpandedKpiCard(
    headerBackdrop: LiquidGlassBackdropState,
    filteredCount: Int,
    totalAmount: Double,
    averageOrderPrice: Double,
    accentHighlight: Color,
    authStatus: AuthStatus,
    isLoadingOrRefreshing: Boolean,
    scanProgress: ScanProgress,
    lastSyncMs: Long?
) {
    val kpiGlassSpec = LiquidGlassDefaults.headerKpiCardSpec()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                backdrop = headerBackdrop,
                spec = kpiGlassSpec
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.kpi_order_count),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = filteredCount.toString(),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "单",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(48.dp)
                        .background(Color.White.copy(alpha = 0.2f))
                )

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.kpi_total_amount),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = TimeFilterUtils.formatMoney(totalAmount),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                        modifier = Modifier.testTag("expanded_avg_price_badge")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.kpi_avg_price),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.82f)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${TimeFilterUtils.formatMoney(averageOrderPrice)}/单",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = accentHighlight
                            )
                        }
                    }
                }
            }

            val subtitleText = when {
                isLoadingOrRefreshing && scanProgress.statusText.isNotBlank() -> scanProgress.statusText
                authStatus == AuthStatus.LOGGING_IN -> stringResource(R.string.status_auto_logging_in)
                lastSyncMs != null -> TimeFilterUtils.formatSyncTime(lastSyncMs)
                else -> ""
            }

            if (subtitleText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.86f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isLoadingOrRefreshing) {
                Spacer(modifier = Modifier.height(6.dp))
                if (scanProgress.totalPages > 0 && scanProgress.currentPage > 0) {
                    val fraction = (scanProgress.currentPage.toFloat() / scanProgress.totalPages.toFloat())
                        .coerceIn(0.08f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accentHighlight,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        strokeCap = StrokeCap.Round
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accentHighlight,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        strokeCap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

/**
 * Floating Liquid Glass bottom tab capsule ("待发货" | [optional AI Robot] | "近两天已发货")
 * with responsive sizing so tab labels and order counts display cleanly on all screens.
 * When [showAiHubTab] is true, the center slot houses the AI Hub robot icon; swiping on the
 * 2-page orders pager never passes through the AI Hub.
 */
@Composable
fun FloatingLiquidOrderTabBar(
    backdrop: LiquidGlassBackdropState?,
    selectedTab: OrderTab,
    tabPositionProvider: () -> Float,
    tabCounts: Map<OrderTab, Int>,
    onSelectTab: (OrderTab) -> Unit,
    onDoubleTapActiveTab: (OrderTab) -> Unit = {},
    showAiHubTab: Boolean = false,
    isAiHubSelected: Boolean = false,
    onSelectAiHub: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val tabCount = if (showAiHubTab) 3 else 2
    val activeIndex = when {
        showAiHubTab && isAiHubSelected -> 1
        showAiHubTab && selectedTab == OrderTab.RECENT_SHIPPED -> 2
        showAiHubTab -> 0
        selectedTab == OrderTab.RECENT_SHIPPED -> 1
        else -> 0
    }
    val shippedTabIndex = if (showAiHubTab) 2 else 1

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isCompactWidth = maxWidth < 360.dp
        val isUltraCompactWidth = maxWidth < 312.dp

        LiquidGlassBottomTabBar(
            tabCount = tabCount,
            activeIndex = activeIndex,
            backdrop = backdrop,
            tabPositionProvider = tabPositionProvider,
            onSelectIndex = { index ->
                when {
                    index == 0 -> onSelectTab(OrderTab.PENDING_SHIPMENT)
                    showAiHubTab && index == 1 -> onSelectAiHub()
                    index == shippedTabIndex -> onSelectTab(OrderTab.RECENT_SHIPPED)
                }
            },
            onDoubleTapActiveIndex = { index ->
                when {
                    index == 0 -> onDoubleTapActiveTab(OrderTab.PENDING_SHIPMENT)
                    index == shippedTabIndex -> onDoubleTapActiveTab(OrderTab.RECENT_SHIPPED)
                }
            }
        ) { livePosition ->
            FloatingOrderTabItem(
                title = stringResource(R.string.tab_pending_shipment),
                count = tabCounts[OrderTab.PENDING_SHIPMENT],
                icon = AppIcons.Inventory2,
                tabIndex = 0,
                livePosition = livePosition,
                isDark = isDark,
                isCompactWidth = isCompactWidth || showAiHubTab,
                isUltraCompactWidth = isUltraCompactWidth || (showAiHubTab && isCompactWidth),
                testTag = "tab_pending_shipment",
                onSelect = { onSelectTab(OrderTab.PENDING_SHIPMENT) },
                modifier = Modifier.weight(1f)
            )
            if (showAiHubTab) {
                FloatingAiHubTabItem(
                    tabIndex = 1,
                    livePosition = livePosition,
                    isDark = isDark,
                    onSelect = onSelectAiHub,
                    modifier = Modifier.weight(1f)
                )
            }
            FloatingOrderTabItem(
                title = stringResource(R.string.tab_recent_shipped),
                count = tabCounts[OrderTab.RECENT_SHIPPED],
                icon = AppIcons.LocalShipping,
                tabIndex = shippedTabIndex,
                livePosition = livePosition,
                isDark = isDark,
                isCompactWidth = isCompactWidth || showAiHubTab,
                isUltraCompactWidth = isUltraCompactWidth || (showAiHubTab && isCompactWidth),
                testTag = "tab_recent_shipped",
                onSelect = { onSelectTab(OrderTab.RECENT_SHIPPED) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FloatingAiHubTabItem(
    tabIndex: Int,
    livePosition: Float,
    isDark: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = (1f - abs(livePosition - tabIndex)).coerceIn(0f, 1f)
    val activeContentColor = if (isDark) Color(0xFF7DD3FC) else MaterialTheme.colorScheme.primary
    val inactiveContentColor = if (isDark) {
        Color.White.copy(alpha = 0.84f)
    } else {
        Color(0xFF0F172A).copy(alpha = 0.82f)
    }
    val tint = lerpColor(inactiveContentColor, activeContentColor, focus)
    val haloColor = if (isDark) {
        Color(0xFF7DD3FC).copy(alpha = 0.16f + 0.10f * focus)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f + 0.08f * focus)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .testTag("tab_ai_hub")
            .semantics {
                selected = focus > 0.5f
                contentDescription = "AI 智能中心"
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(CircleShape)
                .background(haloColor)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = AppIcons.AiRobot,
                contentDescription = "AI 智能中心",
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
            Text(
                text = "AI",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (focus > 0.5f) FontWeight.Bold else FontWeight.SemiBold,
                    letterSpacing = 0.4.sp
                ),
                color = tint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FloatingOrderTabItem(
    title: String,
    count: Int?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tabIndex: Int,
    livePosition: Float,
    isDark: Boolean,
    isCompactWidth: Boolean,
    isUltraCompactWidth: Boolean,
    testTag: String,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = (1f - abs(livePosition - tabIndex)).coerceIn(0f, 1f)
    val activeContentColor = if (isDark) Color(0xFF7DD3FC) else MaterialTheme.colorScheme.primary
    val inactiveContentColor = if (isDark) {
        Color.White.copy(alpha = 0.84f)
    } else {
        Color(0xFF0F172A).copy(alpha = 0.86f)
    }
    val contentColor = lerpColor(inactiveContentColor, activeContentColor, focus)

    val activeBadgeBg = if (isDark) {
        Color(0xFF7DD3FC).copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    }
    val inactiveBadgeBg = if (isDark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val badgeBgColor = lerpColor(inactiveBadgeBg, activeBadgeBg, focus)

    val horizontalPad = if (isCompactWidth) 6.dp else 10.dp
    val itemGap = if (isCompactWidth) 4.dp else 6.dp
    val iconSize = if (isCompactWidth) 15.dp else 18.dp
    val titleFontSize = when {
        isUltraCompactWidth -> 12.sp
        isCompactWidth -> 12.5.sp
        else -> 14.sp
    }
    val badgeFontSize = if (isCompactWidth) 11.sp else 11.5.sp
    val badgeHorizontalPad = if (isCompactWidth) 5.dp else 6.dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                onClick {
                    onSelect()
                    true
                }
            }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (!isUltraCompactWidth) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
                Spacer(modifier = Modifier.width(itemGap))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = titleFontSize,
                    fontWeight = if (focus >= 0.5f) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (count != null) {
                Spacer(modifier = Modifier.width(itemGap))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBgColor
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = badgeFontSize,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = badgeHorizontalPad, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderSearchBar(
    query: String,
    isSearchingLogistics: Boolean,
    logisticsSearchStatus: String,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val focusManager = LocalFocusManager.current

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (query.isNotBlank()) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    extColors.cardBorder
                }
            ),
            shadowElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (query.isNotBlank()) MaterialTheme.colorScheme.primary else extColors.mutedText,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_orders_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = extColors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { focusManager.clearFocus() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("order_search_input")
                    )
                }

                if (isSearchingLogistics) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(16.dp)
                    )
                }

                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onClear()
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.testTag("clear_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_clear_search),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isSearchingLogistics && logisticsSearchStatus.isNotBlank(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Text(
                text = logisticsSearchStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp)
            )
        }
    }
}

@Composable
fun TimeFilterBar(
    selectedTab: OrderTab,
    filterState: TimeFilterState,
    onSelectPreset: (TimePreset) -> Unit,
    onResetTimeFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val presets = listOf(
        TimePreset.ALL,
        TimePreset.TODAY,
        TimePreset.LAST_6H,
        TimePreset.LAST_12H,
        TimePreset.LAST_24H,
        TimePreset.CUSTOM
    )

    Column(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(presets, key = { it.name }) { preset ->
                val isSelected = filterState.preset == preset
                val bgColor = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                }
                val textColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val borderColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    extColors.cardBorder
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelectPreset(preset) }
                        .testTag("time_chip_${preset.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            if (preset == TimePreset.CUSTOM) {
                                Icon(
                                    imageVector = Icons.Rounded.DateRange,
                                    contentDescription = null,
                                    tint = textColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = TimeFilterUtils.presetLabel(preset, selectedTab),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = textColor
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = filterState.preset == TimePreset.CUSTOM,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val startText = TimeFilterUtils.formatShortDateTimeHour(filterState.customStartMs)
                    val endText = TimeFilterUtils.formatShortDateTimeHour(filterState.customEndMs)
                    Text(
                        text = "$startText 至 $endText",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoCodeFontFamily,
                            fontSize = 12.sp
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectPreset(TimePreset.CUSTOM) }
                    )
                    IconButton(
                        onClick = onResetTimeFilter,
                        modifier = Modifier.testTag("reset_custom_time_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_reset_time),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
