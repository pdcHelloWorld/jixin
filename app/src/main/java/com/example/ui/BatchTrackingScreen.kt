package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AnchorOrderCandidate
import com.example.model.BatchTimePreset
import com.example.model.BatchTrackingTab
import com.example.model.ProvinceScope
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.ui.components.AnchorOrderPickerSheet
import com.example.ui.components.BatchActionControlCard
import com.example.ui.components.BatchCategoryTabBar
import com.example.ui.components.BatchOrderTraceCard
import com.example.ui.components.BatchTimeRangeSelectorBar
import com.example.ui.components.CustomTimeRangeSheet
import com.example.ui.components.liquidGlassBackdrop
import com.example.ui.components.rememberLiquidGlassBackdrop
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.viewmodel.BatchTrackingUiState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun BatchTrackingScreen(
    state: BatchTrackingUiState,
    trackingPhoneTail: String,
    onBack: () -> Unit,
    onSelectTimePreset: (BatchTimePreset) -> Unit,
    onApplyCustomTimeRange: (startMs: Long?, endMs: Long?) -> Unit,
    onDismissCustomTimeSheet: () -> Unit,
    onOpenAnchorOrderSheet: () -> Unit,
    onDismissAnchorOrderSheet: () -> Unit,
    onUpdateAnchorSearchQuery: (String) -> Unit,
    onSearchAnchorOrders: (String) -> Unit,
    onSelectAnchorOrder: (AnchorOrderCandidate) -> Unit,
    onReloadCurrentRange: () -> Unit,
    onSelectTab: (BatchTrackingTab) -> Unit,
    onStartOrResumeBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryFailedAndNoTrace: () -> Unit,
    onQuerySingleItem: (String) -> Unit,
    onCopyTracking: (String) -> Unit,
    onOpenManualPage: (String) -> Unit
) {
    val extColors = LocalYouxinColors.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isGuangdong = state.activeProvinceScope == ProvinceScope.GUANGDONG
    val provinceLabel = if (isGuangdong) {
        stringResource(R.string.province_guangdong)
    } else {
        stringResource(R.string.province_non_guangdong)
    }

    BackHandler {
        onPauseBatch()
        onBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            onPauseBatch()
        }
    }

    val headerStart by animateColorAsState(
        targetValue = if (isGuangdong) extColors.headerStart else Color(0xFF102A4C),
        animationSpec = tween(320),
        label = "batch_header_start"
    )
    val headerMid by animateColorAsState(
        targetValue = if (isGuangdong) extColors.headerMid else Color(0xFF16436E),
        animationSpec = tween(320),
        label = "batch_header_mid"
    )
    val headerEnd by animateColorAsState(
        targetValue = if (isGuangdong) extColors.headerEnd else Color(0xFF1F637F),
        animationSpec = tween(320),
        label = "batch_header_end"
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Branded Indigo/Maritime App Bar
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
                                    colors = listOf(headerStart, headerMid, headerEnd),
                                    start = Offset(0f, 0f),
                                    end = Offset(900f, 500f)
                                )
                            )
                            .padding(top = statusBarTop + 6.dp, bottom = 10.dp, start = 6.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                onPauseBatch()
                                onBack()
                            },
                            modifier = Modifier.testTag("batch_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.title_batch_tracking),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color.White,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isGuangdong) Icons.Rounded.LocationOn else AppIcons.Public,
                                            contentDescription = null,
                                            tint = if (isGuangdong) Color(0xFFFDE68A) else Color(0xFF7DD3FC),
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = provinceLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.sp
                                            ),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "中国邮政静默批量核验 · 自动尾号 $trackingPhoneTail",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1
                            )
                        }

                        if (state.selectedRange != null) {
                            IconButton(
                                onClick = onReloadCurrentRange,
                                enabled = !state.isPreparingOrders,
                                modifier = Modifier.testTag("batch_reload_range_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                // Step 1: Time-Range Selector (Prompt card on first open, compact pinned bar after selection)
                if (state.selectedRange == null) {
                    InitialTimeRangePickerView(
                        provinceLabel = provinceLabel,
                        onSelectPreset = onSelectTimePreset,
                        onOpenAfterOrder = onOpenAnchorOrderSheet,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                    )
                } else {
                    BatchTimeRangeSelectorBar(
                        selectedRange = state.selectedRange,
                        totalShippedInRange = state.totalShippedInRange,
                        matchedItemCount = state.items.size,
                        filteredOutWithoutNumberCount = state.filteredOutWithoutNumberCount,
                        isPreparingOrders = state.isPreparingOrders,
                        onSelectPreset = onSelectTimePreset
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                    ) {
                        when {
                            state.isPreparingOrders -> {
                                BatchPreparingStateView(
                                    statusText = state.prepStatusText.ifBlank { "正在筛选已发货订单与物流单号…" },
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }

                            state.prepError != null -> {
                                BatchPrepErrorCard(
                                    message = state.prepError,
                                    onRetry = onReloadCurrentRange,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(20.dp)
                                )
                            }

                            state.items.isEmpty() -> {
                                BatchNoOrdersFoundCard(
                                    provinceLabel = provinceLabel,
                                    totalShippedInRange = state.totalShippedInRange,
                                    onPickCustomRange = { onSelectTimePreset(BatchTimePreset.CUSTOM) },
                                    onReload = onReloadCurrentRange,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(20.dp)
                                )
                            }

                            else -> {
                                val batchTabs = BatchTrackingTab.entries
                                val pagerScope = rememberCoroutineScope()
                                val batchPageBackdrop = rememberLiquidGlassBackdrop()
                                val hasTraceListState = rememberLazyListState()
                                val noTraceListState = rememberLazyListState()
                                val abnormalListState = rememberLazyListState()
                                val pagerState = rememberPagerState(
                                    initialPage = batchTabs.indexOf(state.selectedTab).coerceAtLeast(0),
                                    pageCount = { batchTabs.size }
                                )
                                val latestSelectedTab by rememberUpdatedState(state.selectedTab)

                                LaunchedEffect(state.selectedTab) {
                                    val targetPage = batchTabs.indexOf(state.selectedTab).coerceAtLeast(0)
                                    if (!pagerState.isScrollInProgress && pagerState.currentPage != targetPage) {
                                        pagerState.animateScrollToPage(
                                            page = targetPage,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                }

                                LaunchedEffect(pagerState) {
                                    snapshotFlow { pagerState.settledPage }
                                        .distinctUntilChanged()
                                        .collect { settled ->
                                            val targetTab = batchTabs.getOrNull(settled) ?: return@collect
                                            if (targetTab != latestSelectedTab) {
                                                onSelectTab(targetTab)
                                            }
                                        }
                                }

                                Box(modifier = Modifier.fillMaxSize()) {
                                    // Fixed-size live backdrop layer (never resizes or shifts when control card expands)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .liquidGlassBackdrop(batchPageBackdrop)
                                            .background(MaterialTheme.colorScheme.background)
                                    ) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        BatchActionControlCard(
                                            state = state,
                                            trackingPhoneTail = trackingPhoneTail,
                                            onStartOrResume = onStartOrResumeBatch,
                                            onPause = onPauseBatch,
                                            onRetryAll = onRetryAll,
                                            onRetryFailedAndNoTrace = onRetryFailedAndNoTrace,
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))

                                        HorizontalPager(
                                            state = pagerState,
                                            pageSpacing = 12.dp,
                                            beyondViewportPageCount = 1,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .testTag("batch_tab_pager")
                                        ) { pageIndex ->
                                            val pageTab = batchTabs[pageIndex]
                                            val pageItems = state.itemsForTab(pageTab)
                                            val pageListState = when (pageTab) {
                                                BatchTrackingTab.HAS_TRACE -> hasTraceListState
                                                BatchTrackingTab.NO_TRACE -> noTraceListState
                                                BatchTrackingTab.ABNORMAL -> abnormalListState
                                            }

                                            if (pageItems.isEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(horizontal = 16.dp)
                                                ) {
                                                    BatchEmptyTabCard(
                                                        tab = pageTab,
                                                        isBatchRunning = state.isBatchRunning,
                                                        completedCount = state.completedCount,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 24.dp)
                                                    )
                                                }
                                            } else {
                                                LazyColumn(
                                                    state = pageListState,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentPadding = PaddingValues(
                                                        start = 16.dp,
                                                        end = 16.dp,
                                                        top = 2.dp,
                                                        bottom = navBottom + 108.dp
                                                    ),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    items(
                                                        items = pageItems,
                                                        key = { it.itemId },
                                                        contentType = { "batch_card" }
                                                    ) { item ->
                                                        BatchOrderTraceCard(
                                                            item = item,
                                                            onCopyTracking = onCopyTracking,
                                                            onQuerySingle = onQuerySingleItem,
                                                            onOpenManualPage = onOpenManualPage
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Floating Liquid Glass Bottom Category Capsule hovering above batch cards
                                    BatchCategoryTabBar(
                                        backdrop = batchPageBackdrop,
                                        tabPositionProvider = {
                                            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                                .coerceIn(0f, (batchTabs.size - 1).toFloat())
                                        },
                                        hasTraceCount = state.countForTab(BatchTrackingTab.HAS_TRACE),
                                        noTraceCount = state.countForTab(BatchTrackingTab.NO_TRACE),
                                        abnormalCount = state.countForTab(BatchTrackingTab.ABNORMAL),
                                        onSelectTab = { tab ->
                                            onSelectTab(tab)
                                            val targetPage = batchTabs.indexOf(tab).coerceAtLeast(0)
                                            if (pagerState.currentPage != targetPage || pagerState.currentPageOffsetFraction != 0f) {
                                                pagerScope.launch {
                                                    pagerState.animateScrollToPage(
                                                        page = targetPage,
                                                        animationSpec = spring(
                                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                                            stiffness = Spring.StiffnessMedium
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .widthIn(max = 460.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showCustomTimeSheet) {
        val currentRange = state.selectedRange
        CustomTimeRangeSheet(
            currentFilter = TimeFilterState(
                preset = TimePreset.CUSTOM,
                customStartMs = currentRange?.startMs,
                customEndMs = currentRange?.endMs
            ),
            onApply = onApplyCustomTimeRange,
            onReset = onDismissCustomTimeSheet,
            onDismiss = onDismissCustomTimeSheet
        )
    }

    if (state.showAnchorOrderSheet) {
        AnchorOrderPickerSheet(
            provinceLabel = provinceLabel,
            activeProvinceScope = state.activeProvinceScope,
            currentAnchorOrder = state.selectedRange?.anchorOrder,
            query = state.anchorSearchQuery,
            isSearching = state.isSearchingAnchorOrders,
            statusText = state.anchorSearchStatusText,
            errorText = state.anchorSearchError,
            hasExecutedSearch = state.anchorSearchHasExecuted,
            candidates = state.anchorSearchCandidates,
            onQueryChange = onUpdateAnchorSearchQuery,
            onSearch = onSearchAnchorOrders,
            onSelectCandidate = onSelectAnchorOrder,
            onDismiss = onDismissAnchorOrderSheet
        )
    }
}

@Composable
private fun InitialTimeRangePickerView(
    provinceLabel: String,
    onSelectPreset: (BatchTimePreset) -> Unit,
    onOpenAfterOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val quickPresets = listOf(
        BatchTimePreset.TODAY,
        BatchTimePreset.LAST_6H,
        BatchTimePreset.LAST_12H,
        BatchTimePreset.LAST_24H,
        BatchTimePreset.LAST_48H,
        BatchTimePreset.LAST_3D
    )

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Exact concentric geometry: R_outer (24dp) - inset (14dp) = R_inner (10dp)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extColors.cardBorder),
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.batch_step1_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "将自动筛选「$provinceLabel」在所选时段内已发货且带有物流号的订单，随后可一键全自动静默查询中国邮政实时轨迹。",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                Spacer(modifier = Modifier.height(20.dp))

                // 2-row x 3-col clean quick preset grid
                quickPresets.chunked(3).forEachIndexed { rowIndex, rowPresets ->
                    if (rowIndex > 0) Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = extColors.routeSurface,
                                border = BorderStroke(1.dp, extColors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectPreset(preset) }
                                    .testTag("batch_initial_preset_${preset.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { onSelectPreset(BatchTimePreset.CUSTOM) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("batch_initial_custom_range_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DateRange,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_batch_custom_time),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onOpenAfterOrder,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("batch_initial_after_order_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_batch_after_order),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchPreparingStateView(
    statusText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "正在同步订单与缺失物流单号，请稍候…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BatchPrepErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = AppIcons.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("batch_prep_retry_button")
            ) {
                Text(text = stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun BatchNoOrdersFoundCard(
    provinceLabel: String,
    totalShippedInRange: Int,
    onPickCustomRange: () -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = AppIcons.Inbox,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "当前时段暂无可查物流订单",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (totalShippedInRange > 0) {
                    "该时段内「$provinceLabel」共有 $totalShippedInRange 单已发货订单，但均未检测到有效物流单号。"
                } else {
                    "该时段内未找到「$provinceLabel」已发货订单，可切换上方时间预设或自定义更宽时间范围。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onPickCustomRange,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(text = stringResource(R.string.action_batch_custom_time))
                }
                Button(
                    onClick = onReload,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(text = stringResource(R.string.action_refresh))
                }
            }
        }
    }
}

@Composable
private fun BatchEmptyTabCard(
    tab: BatchTrackingTab,
    isBatchRunning: Boolean,
    completedCount: Int,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val (icon, title, subtitle) = when (tab) {
        BatchTrackingTab.HAS_TRACE -> Triple(
            AppIcons.CheckCircleOutline,
            "暂无已有轨迹订单",
            if (isBatchRunning) "正在静默查询中，查到物流轨迹后将自动归类至此…"
            else if (completedCount == 0) "点击上方「一键批量查询」开始自动查询"
            else "当前筛选范围内暂未查到已有轨迹的订单"
        )

        BatchTrackingTab.NO_TRACE -> Triple(
            AppIcons.Inbox,
            "暂无未查到轨迹的订单",
            "所有订单均已查询到轨迹或归入异常分类"
        )

        BatchTrackingTab.ABNORMAL -> Triple(
            AppIcons.ErrorOutline,
            "当前无异常订单",
            "未检测到查询失败或退回/拒收/滞留等异常物流件"
        )
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = extColors.mutedText,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
