package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AiBriefingState
import com.example.model.AnalyticsPartyRole
import com.example.model.AnalyticsQaUiState
import com.example.model.AnalyticsRankSortMetric
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsScanProgress
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTrendMetric
import com.example.model.AnalyticsUiState
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.ui.components.AnalyticsAiBriefingCard
import com.example.ui.components.AnalyticsKpiHeroCard
import com.example.ui.components.AnalyticsPartyRankCard
import com.example.ui.components.AnalyticsProvinceRankCard
import com.example.ui.components.AnalyticsStatusDonutCard
import com.example.ui.components.AnalyticsTrendChartCard
import com.example.ui.components.CustomTimeRangeSheet
import com.example.ui.components.ProvincePickerBottomSheet
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils
import kotlin.math.roundToInt

@Composable
fun DataAnalyticsScreen(
    state: AnalyticsUiState,
    aiReady: Boolean = false,
    aiBriefingState: AiBriefingState = AiBriefingState.Idle,
    aiQaState: AnalyticsQaUiState = AnalyticsQaUiState(),
    onGenerateAiBriefing: () -> Unit = {},
    onCancelAiBriefing: () -> Unit = {},
    onQaInputChange: (String) -> Unit = {},
    onQaSubmit: (String?) -> Unit = {},
    onQaCancel: () -> Unit = {},
    onQaClear: () -> Unit = {},
    onBack: () -> Unit,
    onEnsureLoaded: () -> Unit,
    onRefresh: () -> Unit,
    onSelectTimePreset: (AnalyticsTimePreset) -> Unit,
    onApplyCustomTimeRange: (startMs: Long?, endMs: Long?) -> Unit,
    onDismissCustomTimeSheet: () -> Unit,
    onSelectRegionFilter: (AnalyticsRegionFilter) -> Unit,
    onOpenProvincePicker: () -> Unit,
    onDismissProvincePicker: () -> Unit,
    onSelectTrendMetric: (AnalyticsTrendMetric) -> Unit,
    onSelectTrendBucket: (Int?) -> Unit,
    onSelectStatusSlice: (String?) -> Unit,
    onSelectProvinceSortMetric: (AnalyticsRankSortMetric) -> Unit,
    onDrillDownProvince: (String) -> Unit,
    onSelectPartyRole: (AnalyticsPartyRole) -> Unit,
    onSelectPartySortMetric: (AnalyticsRankSortMetric) -> Unit
) {
    val extColors = LocalYouxinColors.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        onEnsureLoaded()
    }

    // Ensure initial load (and cold entry) always lands cleanly at the top KPI hero card
    LaunchedEffect(state.hasLoadedOnce) {
        if (state.hasLoadedOnce) {
            listState.scrollToItem(0)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Branded Maritime/Indigo Top App Bar
            Surface(
                shadowElevation = 3.dp,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(extColors.headerStart, extColors.headerMid, extColors.headerEnd),
                                start = Offset(0f, 0f),
                                end = Offset(900f, 500f)
                            )
                        )
                        .padding(top = statusBarTop + 6.dp, bottom = 10.dp, start = 6.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("analytics_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.title_data_analytics),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp
                                ),
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = state.selectedRegion.shortTag(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val syncSuffix = state.lastFetchedAtMs?.let {
                            " · ${TimeFilterUtils.formatSyncTime(it)}"
                        }.orEmpty()
                        Text(
                            text = "${state.selectedTimeRange.spanDescription}$syncSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                        modifier = Modifier.testTag("analytics_refresh_button")
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.action_refresh),
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Concise 2-Row Filter Bar (Region + Time Range)
            AnalyticsFilterControlPanel(
                selectedRegion = state.selectedRegion,
                selectedPreset = state.selectedTimeRange.preset,
                onSelectRegion = onSelectRegionFilter,
                onOpenProvincePicker = onOpenProvincePicker,
                onSelectTimePreset = onSelectTimePreset,
                modifier = Modifier.widthIn(max = 720.dp)
            )

            // Pinned live loading progress strip (always visible below filters on every switch/refresh)
            AnimatedVisibility(
                visible = state.isLoading,
                enter = expandVertically(animationSpec = tween(180)) + fadeIn(animationSpec = tween(150)),
                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(150)),
                modifier = Modifier.widthIn(max = 720.dp)
            ) {
                AnalyticsLiveProgressStrip(
                    progress = state.scanProgress,
                    rangeLabel = state.selectedTimeRange.label
                )
            }

            // Main Dashboard Content
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .widthIn(max = 720.dp)
                    .navigationBarsPadding()
            ) {
                // Stable top anchor prevents Compose from anchoring on bottom_spacer during initial load
                item(key = "top_anchor") {
                    Spacer(modifier = Modifier.height(0.dp))
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    item(key = "error_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Text(
                                    text = state.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = onRefresh,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("analytics_retry_button")
                                ) {
                                    Text(text = stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }
                }

                if (state.hasLoadedOnce || !state.isLoading) {
                    item(key = "kpi_hero") {
                        AnalyticsKpiHeroCard(
                            summary = state.summary,
                            region = state.selectedRegion,
                            timeRange = state.selectedTimeRange
                        )
                    }

                    if (aiReady) {
                        item(key = "ai_briefing") {
                            AnalyticsAiBriefingCard(
                                briefingState = aiBriefingState,
                                qaState = aiQaState,
                                hasData = state.summary.orderCount > 0,
                                onGenerate = onGenerateAiBriefing,
                                onCancel = onCancelAiBriefing,
                                onQaInputChange = onQaInputChange,
                                onQaSubmit = onQaSubmit,
                                onQaCancel = onQaCancel,
                                onQaClear = onQaClear
                            )
                        }
                    }

                    item(key = "trend_chart") {
                        AnalyticsTrendChartCard(
                            buckets = state.trendBuckets,
                            granularity = state.trendGranularity,
                            metric = state.trendMetric,
                            selectedIndex = state.selectedTrendIndex,
                            onSelectMetric = onSelectTrendMetric,
                            onSelectBucket = onSelectTrendBucket
                        )
                    }

                    item(key = "status_donut") {
                        AnalyticsStatusDonutCard(
                            items = state.statusBreakdown,
                            totalOrderCount = state.summary.orderCount,
                            selectedStatusName = state.selectedStatusName,
                            onSelectStatus = onSelectStatusSlice
                        )
                    }

                    item(key = "province_rank") {
                        AnalyticsProvinceRankCard(
                            items = state.provinceBreakdown,
                            region = state.selectedRegion,
                            sortMetric = state.provinceSortMetric,
                            onSelectSortMetric = onSelectProvinceSortMetric,
                            onDrillDownProvince = onDrillDownProvince,
                            onResetRegionToAll = { onSelectRegionFilter(AnalyticsRegionFilter.All) }
                        )
                    }

                    item(key = "party_rank") {
                        AnalyticsPartyRankCard(
                            items = state.partyRanking,
                            totalDistinctCount = state.totalDistinctPartyCount,
                            role = state.partyRole,
                            sortMetric = state.partySortMetric,
                            onSelectRole = onSelectPartyRole,
                            onSelectSortMetric = onSelectPartySortMetric
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (state.showCustomTimeSheet) {
        CustomTimeRangeSheet(
            currentFilter = TimeFilterState(
                preset = TimePreset.CUSTOM,
                customStartMs = state.selectedTimeRange.startMs,
                customEndMs = state.selectedTimeRange.endMs
            ),
            onApply = onApplyCustomTimeRange,
            onReset = { onSelectTimePreset(AnalyticsTimePreset.LAST_7_DAYS) },
            onDismiss = onDismissCustomTimeSheet
        )
    }

    if (state.showProvincePicker) {
        ProvincePickerBottomSheet(
            currentRegion = state.selectedRegion,
            provinceCountsInPeriod = state.provinceCountsInPeriod,
            onApplyProvinces = { provinces ->
                onSelectRegionFilter(
                    if (provinces.isEmpty()) AnalyticsRegionFilter.All
                    else AnalyticsRegionFilter.SpecificProvinces(provinces)
                )
            },
            onDismiss = onDismissProvincePicker
        )
    }
}

@Composable
private fun AnalyticsFilterControlPanel(
    selectedRegion: AnalyticsRegionFilter,
    selectedPreset: AnalyticsTimePreset,
    onSelectRegion: (AnalyticsRegionFilter) -> Unit,
    onOpenProvincePicker: () -> Unit,
    onSelectTimePreset: (AnalyticsTimePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Region selector (全部 / 广东和广西 / 非广东和广西 / 选省份 ▾)
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                RegionSegmentChip(
                    label = "全部",
                    selected = selectedRegion is AnalyticsRegionFilter.All,
                    onClick = { onSelectRegion(AnalyticsRegionFilter.All) },
                    testTag = "analytics_region_all",
                    modifier = Modifier.weight(0.68f)
                )
                RegionSegmentChip(
                    label = "广东和广西",
                    selected = selectedRegion is AnalyticsRegionFilter.Guangdong,
                    onClick = { onSelectRegion(AnalyticsRegionFilter.Guangdong) },
                    testTag = "analytics_region_gd",
                    modifier = Modifier.weight(1.12f)
                )
                RegionSegmentChip(
                    label = "非广东和广西",
                    selected = selectedRegion is AnalyticsRegionFilter.NonGuangdong,
                    onClick = { onSelectRegion(AnalyticsRegionFilter.NonGuangdong) },
                    testTag = "analytics_region_non_gd",
                    modifier = Modifier.weight(1.30f)
                )
                RegionSegmentChip(
                    label = if (selectedRegion is AnalyticsRegionFilter.SpecificProvinces) {
                        selectedRegion.shortTag()
                    } else {
                        "选省份"
                    },
                    selected = selectedRegion is AnalyticsRegionFilter.SpecificProvinces,
                    showDropdown = true,
                    onClick = onOpenProvincePicker,
                    testTag = "analytics_region_provinces",
                    modifier = Modifier.weight(0.95f)
                )
            }

            // Row 2: Time presets strip (今天 / 昨天 / 近3天 / 近7天 / 近30天 / 本月 / 自定义)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(AnalyticsTimePreset.entries, key = { it.name }) { preset ->
                    val active = preset == selectedPreset
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSelectTimePreset(preset) }
                            .testTag("analytics_time_${preset.name.lowercase()}")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                extColors.routeSurface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else extColors.cardBorder
                            )
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegionSegmentChip(
    label: String,
    selected: Boolean,
    showDropdown: Boolean = false,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (selected) MaterialTheme.colorScheme.primary else extColors.routeSurface,
            border = BorderStroke(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary else extColors.cardBorder
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showDropdown) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyticsLiveProgressStrip(
    progress: AnalyticsScanProgress,
    rangeLabel: String
) {
    val extColors = LocalYouxinColors.current
    val targetFraction = progress.progressFraction?.coerceIn(0f, 1f)
    val animatedProgress = targetFraction?.let {
        animateFloatAsState(
            targetValue = it,
            animationSpec = tween(durationMillis = 220),
            label = "analytics_scan_progress"
        ).value
    }

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("analytics_live_progress_strip")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = progress.statusText.ifBlank { "正在采集${rangeLabel}全状态订单…" },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (targetFraction != null) {
                        "${(targetFraction * 100f).roundToInt().coerceIn(1, 100)}%"
                    } else {
                        "连接中"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoCodeFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (animatedProgress != null) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    strokeCap = StrokeCap.Round,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                )
            } else {
                LinearProgressIndicator(
                    strokeCap = StrokeCap.Round,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                )
            }
        }
    }
}
