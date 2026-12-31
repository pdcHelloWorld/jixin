package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.InteractiveWebLoginDialog
import com.example.data.SilentWebViewAutoLogin
import com.example.data.UnifiedSilentChinaPostEngine
import com.example.model.AuthStatus
import com.example.model.OrderDetailUiState
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.ProvinceScope
import com.example.model.TimeFilterState
import com.example.ui.components.ActiveAiFilterBanner
import com.example.ui.components.AiOrderQueryBottomSheet
import com.example.ui.components.BatchSelectionBottomBar
import com.example.ui.components.CollapsibleOrdersHeader
import com.example.ui.components.CustomTimeRangeSheet
import com.example.ui.components.FloatingLiquidOrderTabBar
import com.example.ui.components.FloatingScrollJumpButton
import com.example.ui.components.LogisticsBottomSheet
import com.example.ui.components.OrderCard
import com.example.ui.components.OrderCardSkeleton
import com.example.ui.components.WaybillTrackingDialog
import com.example.ui.components.WeChatRangeSelectPill
import com.example.ui.components.liquidGlassBackdrop
import com.example.ui.components.rememberLiquidGlassBackdrop
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.viewmodel.OrderViewModel
import com.example.viewmodel.RangePillDirection
import com.example.viewmodel.VisibleOrderCheckboxBound
import com.example.viewmodel.orderSelectionKey
import com.example.viewmodel.resolveRangeSelectPillForBounds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    viewModel: OrderViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val batchUiState by viewModel.batchUiState.collectAsStateWithLifecycle()
    val analyticsUiState by viewModel.analyticsUiState.collectAsStateWithLifecycle()
    val changelogUiState by viewModel.changelogUiState.collectAsStateWithLifecycle()
    val aiSettingsState by viewModel.aiSettingsState.collectAsStateWithLifecycle()
    val aiBriefingState by viewModel.aiBriefingState.collectAsStateWithLifecycle()
    val analyticsQaState by viewModel.analyticsQaState.collectAsStateWithLifecycle()
    val nlQueryState by viewModel.nlQueryState.collectAsStateWithLifecycle()
    val activeAiOrderFilter by viewModel.activeAiOrderFilter.collectAsStateWithLifecycle()
    val aiHubState by viewModel.aiHubState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }
    var isAiHubActive by remember { mutableStateOf(false) }
    var showBatchTrackingScreen by remember { mutableStateOf(false) }
    var showAnalyticsScreen by remember { mutableStateOf(false) }
    var showAnalyticsFromAiHub by remember { mutableStateOf(false) }
    var pendingAutoBriefingFromAiHub by remember { mutableStateOf(false) }
    var showChangelogScreen by remember { mutableStateOf(false) }
    var activeManualTrackingQuery by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(aiSettingsState.enabled) {
        if (!aiSettingsState.enabled) {
            isAiHubActive = false
        }
    }

    LaunchedEffect(
        pendingAutoBriefingFromAiHub,
        analyticsUiState.isLoading,
        analyticsUiState.summary.orderCount,
        showAnalyticsFromAiHub
    ) {
        if (pendingAutoBriefingFromAiHub &&
            showAnalyticsFromAiHub &&
            !analyticsUiState.isLoading &&
            analyticsUiState.summary.orderCount > 0 &&
            aiSettingsState.isReadyForRequests
        ) {
            pendingAutoBriefingFromAiHub = false
            viewModel.generateAnalyticsAiBriefing()
        }
    }

    BackHandler(
        enabled = isAiHubActive && !showBatchTrackingScreen && !showAnalyticsFromAiHub &&
            uiState.orderDetailState is OrderDetailUiState.Closed && !uiState.showAccountSheet
    ) {
        isAiHubActive = false
    }

    BackHandler(enabled = uiState.isShippedSelectionMode && !showBatchTrackingScreen &&
        uiState.orderDetailState is OrderDetailUiState.Closed && !uiState.showAccountSheet) {
        viewModel.exitShippedSelection()
    }

    // Silently refresh active tab when returning to foreground after >= 3 minutes
    DisposableEffect(lifecycleOwner) {
        var seenFirstResume = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onReturnedFromInstallPermissionSettings()
                if (seenFirstResume) {
                    viewModel.onAppForegrounded()
                } else {
                    seenFirstResume = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Continuous 0f (expanded) .. 1f (collapsed) header progress driven 1:1 by finger scroll
    var collapseFraction by remember { mutableFloatStateOf(0f) }
    var snapJob by remember { mutableStateOf<Job?>(null) }
    var snapToken by remember { mutableIntStateOf(0) }
    var isProgrammaticTopExpandActive by remember { mutableStateOf(false) }
    var activeScrollJumpJob by remember { mutableStateOf<Job?>(null) }
    val maxCollapsePx = with(density) { 196.dp.toPx() }
    val contentTransition = remember { Animatable(1f) }
    var lastAnimatedProvince by remember { mutableStateOf(uiState.selectedProvinceScope) }
    val ordersPageBackdrop = rememberLiquidGlassBackdrop()

    val orderTabs = OrderTab.entries
    val pagerState = rememberPagerState(
        initialPage = orderTabs.indexOf(uiState.selectedTab).coerceAtLeast(0),
        pageCount = { orderTabs.size }
    )
    val latestSelectedTab by rememberUpdatedState(uiState.selectedTab)
    val latestIsShippedSelectionMode by rememberUpdatedState(uiState.isShippedSelectionMode)

    val pendingListState = rememberLazyListState()
    val shippedListState = rememberLazyListState()
    val pendingGridState = rememberLazyGridState()
    val shippedGridState = rememberLazyGridState()
    var listViewportTopPx by remember { mutableFloatStateOf(0f) }
    var activeIsWideScreen by remember { mutableStateOf(false) }
    var scrollJumpDirection by remember { mutableStateOf(ScrollJumpDirection.NONE) }
    var scrollJumpHideJob by remember { mutableStateOf<Job?>(null) }

    fun animateCollapseTo(
        target: Float,
        protectFromFling: Boolean = false,
        onFinished: (() -> Unit)? = null
    ) {
        snapJob?.cancel()
        val myToken = ++snapToken
        val start = collapseFraction
        if (kotlin.math.abs(start - target) < 0.005f) {
            collapseFraction = target
            isProgrammaticTopExpandActive = false
            onFinished?.invoke()
            return
        }
        isProgrammaticTopExpandActive = protectFromFling && target <= 0.01f
        snapJob = scope.launch {
            try {
                animate(
                    initialValue = start,
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { value, _ ->
                    collapseFraction = value.coerceIn(0f, 1f)
                }
                collapseFraction = target.coerceIn(0f, 1f)
                onFinished?.invoke()
            } finally {
                if (snapToken == myToken) {
                    isProgrammaticTopExpandActive = false
                }
            }
        }
    }

    // Two-way sync between top tab switcher and HorizontalPager (non-intrusive during active drags)
    LaunchedEffect(uiState.selectedTab) {
        val targetPage = orderTabs.indexOf(uiState.selectedTab).coerceAtLeast(0)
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
                val targetTab = orderTabs.getOrNull(settled) ?: return@collect
                if (targetTab != latestSelectedTab) {
                    viewModel.selectTab(targetTab)
                }
            }
    }

    fun showScrollJumpArrow(direction: ScrollJumpDirection) {
        if (scrollJumpDirection != direction) {
            scrollJumpDirection = direction
        }
        scrollJumpHideJob?.cancel()
        scrollJumpHideJob = scope.launch {
            delay(2600L)
            scrollJumpDirection = ScrollJumpDirection.NONE
        }
    }

    fun hideScrollJumpArrow() {
        scrollJumpHideJob?.cancel()
        scrollJumpHideJob = null
        if (scrollJumpDirection != ScrollJumpDirection.NONE) {
            scrollJumpDirection = ScrollJumpDirection.NONE
        }
    }

    suspend fun scrollTabToTop(tab: OrderTab, smooth: Boolean) {
        val listState = if (tab == OrderTab.PENDING_SHIPMENT) pendingListState else shippedListState
        val gridState = if (tab == OrderTab.PENDING_SHIPMENT) pendingGridState else shippedGridState
        val isActiveTab = latestSelectedTab == tab
        val useGrid = activeIsWideScreen
        if (isActiveTab) {
            hideScrollJumpArrow()
            // Immediately expand the full header (brand bar, KPI summary card, search & filters) alongside scrolling
            if (smooth) {
                animateCollapseTo(0f, protectFromFling = true)
            } else {
                snapJob?.cancel()
                snapToken++
                isProgrammaticTopExpandActive = false
                collapseFraction = 0f
            }
        }
        if (useGrid) {
            if (smooth && gridState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                if (gridState.firstVisibleItemIndex > 12) {
                    gridState.scrollToItem(12, 0)
                }
                gridState.animateScrollToItem(0, 0)
            }
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
                gridState.scrollToItem(0, 0)
            }
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.scrollToItem(0, 0)
            }
        } else {
            if (smooth && listState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                if (listState.firstVisibleItemIndex > 12) {
                    listState.scrollToItem(12, 0)
                }
                listState.animateScrollToItem(0, 0)
            }
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.scrollToItem(0, 0)
            }
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
                gridState.scrollToItem(0, 0)
            }
        }
        if (latestSelectedTab == tab && collapseFraction > 0.005f && !isProgrammaticTopExpandActive) {
            animateCollapseTo(0f, protectFromFling = true)
        }
    }

    suspend fun scrollTabToBottom(tab: OrderTab, lastIndex: Int) {
        if (lastIndex <= 0) return
        val listState = if (tab == OrderTab.PENDING_SHIPMENT) pendingListState else shippedListState
        val gridState = if (tab == OrderTab.PENDING_SHIPMENT) pendingGridState else shippedGridState
        val isActiveTab = latestSelectedTab == tab
        val useGrid = activeIsWideScreen
        if (isActiveTab) {
            hideScrollJumpArrow()
        }
        if (useGrid) {
            if (gridState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                if (lastIndex - gridState.firstVisibleItemIndex > 14) {
                    gridState.scrollToItem((lastIndex - 10).coerceAtLeast(0), 0)
                }
                gridState.animateScrollToItem(lastIndex, 0)
            } else {
                gridState.scrollToItem(lastIndex, 0)
            }
            if (listState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                listState.scrollToItem(lastIndex, 0)
            }
        } else {
            if (listState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                if (lastIndex - listState.firstVisibleItemIndex > 14) {
                    listState.scrollToItem((lastIndex - 10).coerceAtLeast(0), 0)
                }
                listState.animateScrollToItem(lastIndex, 0)
            } else {
                listState.scrollToItem(lastIndex, 0)
            }
            if (gridState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                gridState.scrollToItem(lastIndex, 0)
            }
        }
    }

    fun launchScrollTabToTop(tab: OrderTab) {
        activeScrollJumpJob?.cancel()
        hideScrollJumpArrow()
        activeScrollJumpJob = scope.launch {
            scrollTabToTop(tab, smooth = true)
        }
    }

    fun launchScrollTabToBottom(tab: OrderTab, lastIndex: Int) {
        activeScrollJumpJob?.cancel()
        hideScrollJumpArrow()
        activeScrollJumpJob = scope.launch {
            scrollTabToBottom(tab, lastIndex)
        }
    }

    // Keep jump arrows synced with list boundaries & idle timeout; real direction comes directly from NestedScrollConnection.onPostScroll
    LaunchedEffect(uiState.selectedTab, activeIsWideScreen) {
        hideScrollJumpArrow()
        val tab = uiState.selectedTab
        val listState = if (tab == OrderTab.PENDING_SHIPMENT) pendingListState else shippedListState
        val gridState = if (tab == OrderTab.PENDING_SHIPMENT) pendingGridState else shippedGridState

        snapshotFlow {
            if (activeIsWideScreen) {
                Triple(gridState.canScrollBackward, gridState.canScrollForward, gridState.isScrollInProgress)
            } else {
                Triple(listState.canScrollBackward, listState.canScrollForward, listState.isScrollInProgress)
            }
        }.distinctUntilChanged().collect { (canBack, canForward, isScrolling) ->
            when {
                !canBack && scrollJumpDirection == ScrollJumpDirection.UP_TO_NEWEST -> {
                    hideScrollJumpArrow()
                }
                !canForward && scrollJumpDirection == ScrollJumpDirection.DOWN_TO_OLDEST -> {
                    hideScrollJumpArrow()
                }
                !isScrolling && scrollJumpDirection != ScrollJumpDirection.NONE -> {
                    scrollJumpHideJob?.cancel()
                    scrollJumpHideJob = scope.launch {
                        delay(2600L)
                        scrollJumpDirection = ScrollJumpDirection.NONE
                    }
                }
            }
        }
    }

    // Automatically restore header if the active filtered list becomes empty or is already at top
    LaunchedEffect(uiState.filteredOrders.isEmpty(), uiState.selectedTab) {
        val activeList = if (uiState.selectedTab == OrderTab.PENDING_SHIPMENT) pendingListState else shippedListState
        val activeGrid = if (uiState.selectedTab == OrderTab.PENDING_SHIPMENT) pendingGridState else shippedGridState
        val isAtTop = activeList.firstVisibleItemIndex == 0 &&
            activeList.firstVisibleItemScrollOffset == 0 &&
            activeGrid.firstVisibleItemIndex == 0 &&
            activeGrid.firstVisibleItemScrollOffset == 0
        if ((uiState.filteredOrders.isEmpty() || isAtTop) && collapseFraction > 0f) {
            animateCollapseTo(0f)
        }
    }

    // Jump to newest order whenever 待发货 finishes any auto/manual/background refresh
    val pendingScrollEpoch = uiState.scrollToTopEpochByTab[OrderTab.PENDING_SHIPMENT] ?: 0L
    LaunchedEffect(pendingScrollEpoch) {
        if (pendingScrollEpoch > 0L) {
            scrollTabToTop(OrderTab.PENDING_SHIPMENT, smooth = false)
        }
    }

    // Jump to newest order whenever 近两天已发货 finishes any auto/manual/background refresh
    val shippedScrollEpoch = uiState.scrollToTopEpochByTab[OrderTab.RECENT_SHIPPED] ?: 0L
    LaunchedEffect(shippedScrollEpoch) {
        if (shippedScrollEpoch > 0L) {
            scrollTabToTop(OrderTab.RECENT_SHIPPED, smooth = false)
        }
    }

    // Scroll back to top cleanly when switching province scope
    LaunchedEffect(uiState.selectedProvinceScope) {
        pendingListState.scrollToItem(0)
        shippedListState.scrollToItem(0)
        pendingGridState.scrollToItem(0)
        shippedGridState.scrollToItem(0)
    }

    // Subtle crisp entrance transition when switching between 广东省 and 非广东省
    LaunchedEffect(uiState.selectedProvinceScope) {
        if (lastAnimatedProvince != uiState.selectedProvinceScope) {
            lastAnimatedProvince = uiState.selectedProvinceScope
            contentTransition.snapTo(0f)
            contentTransition.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
    }

    val nestedScrollConnection = remember(
        maxCollapsePx,
        pendingListState,
        shippedListState,
        pendingGridState,
        shippedGridState
    ) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val deltaY = available.y
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(deltaY) > 1f) {
                    activeScrollJumpJob?.cancel()
                }
                val activeList = if (latestSelectedTab == OrderTab.PENDING_SHIPMENT) pendingListState else shippedListState
                val activeGrid = if (latestSelectedTab == OrderTab.PENDING_SHIPMENT) pendingGridState else shippedGridState
                val canCollapse = activeList.canScrollForward ||
                    activeGrid.canScrollForward ||
                    collapseFraction > 0.01f
                // Dragging finger upward (scrolling down through orders): collapse header smoothly first
                if (deltaY < 0f && collapseFraction < 1f && canCollapse) {
                    isProgrammaticTopExpandActive = false
                    snapJob?.cancel()
                    snapToken++
                    val currentPx = collapseFraction * maxCollapsePx
                    val nextPx = (currentPx - deltaY).coerceIn(0f, maxCollapsePx)
                    val consumed = currentPx - nextPx // negative value
                    collapseFraction = (nextPx / maxCollapsePx).coerceIn(0f, 1f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val deltaY = available.y
                // Detect real user drag/fling vertical list movement directly so jump arrows never miss or get stuck
                val consumedY = consumed.y
                if (kotlin.math.abs(consumedY) > 1.5f &&
                    kotlin.math.abs(consumedY) > kotlin.math.abs(consumed.x) &&
                    (source == NestedScrollSource.UserInput || activeScrollJumpJob?.isActive != true)
                ) {
                    val activeList = if (latestSelectedTab == OrderTab.PENDING_SHIPMENT) pendingListState else shippedListState
                    val activeGrid = if (latestSelectedTab == OrderTab.PENDING_SHIPMENT) pendingGridState else shippedGridState
                    val canBack = if (activeIsWideScreen) activeGrid.canScrollBackward else activeList.canScrollBackward
                    val canForward = if (activeIsWideScreen) activeGrid.canScrollForward else activeList.canScrollForward
                    if (consumedY < 0f && canForward) {
                        showScrollJumpArrow(ScrollJumpDirection.DOWN_TO_OLDEST)
                    } else if (consumedY > 0f && canBack) {
                        showScrollJumpArrow(ScrollJumpDirection.UP_TO_NEWEST)
                    }
                }
                // Dragging finger downward after reaching top of order list: expand header smoothly before pull-to-refresh
                if (deltaY > 0f && collapseFraction > 0f) {
                    if (source == NestedScrollSource.UserInput) {
                        isProgrammaticTopExpandActive = false
                    }
                    snapJob?.cancel()
                    snapToken++
                    val currentPx = collapseFraction * maxCollapsePx
                    val nextPx = (currentPx - deltaY).coerceIn(0f, maxCollapsePx)
                    val consumedBack = currentPx - nextPx // positive value
                    collapseFraction = (nextPx / maxCollapsePx).coerceIn(0f, 1f)
                    return Offset(0f, consumedBack)
                }
                // While in multi-select mode, consume remaining downward overscroll so PullToRefreshBox never pulls or triggers refresh
                if (latestIsShippedSelectionMode && deltaY > 0f) {
                    return Offset(0f, deltaY)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!isProgrammaticTopExpandActive && collapseFraction in 0.02f..0.98f) {
                    val target = if (collapseFraction >= 0.42f) 1f else 0f
                    animateCollapseTo(target)
                }
                return Velocity.Zero
            }
        }
    }

    fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(context.getString(R.string.label_clipboard_logistics), text)
        )
        Toast.makeText(
            context,
            context.getString(R.string.toast_logistics_copied),
            Toast.LENGTH_SHORT
        ).show()
    }

    fun copyDetailText(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(
            context,
            "已复制$label",
            Toast.LENGTH_SHORT
        ).show()
    }

    var lastVisibleDetailState by remember { mutableStateOf<OrderDetailUiState>(OrderDetailUiState.Closed) }
    if (uiState.orderDetailState !is OrderDetailUiState.Closed) {
        lastVisibleDetailState = uiState.orderDetailState
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Fixed-size live backdrop container (never resizes or shifts when header collapses/expands)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdrop(ordersPageBackdrop)
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(bottom = 86.dp)
                    )
                }
            ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isAiHubActive && aiSettingsState.enabled) {
                AiHubScreen(
                    hubState = aiHubState,
                    aiSettingsState = aiSettingsState,
                    defaultPhoneTail = uiState.trackingPhoneTail,
                    pendingLoadedCount = uiState.rawOrdersByTab[OrderTab.PENDING_SHIPMENT]?.size ?: 0,
                    shippedLoadedCount = uiState.rawOrdersByTab[OrderTab.RECENT_SHIPPED]?.size ?: 0,
                    onInputChange = viewModel::updateAiHubInput,
                    onSubmitCommand = viewModel::submitAiHubCommand,
                    onCancelCommand = viewModel::cancelAiHubCommand,
                    onClearHistory = viewModel::clearAiHubHistory,
                    onOpenSettings = viewModel::openAccountSheet,
                    onApplyOrderFilter = { entry, targetTab ->
                        viewModel.applyAiHubOrderFilter(entry, targetTab)
                        isAiHubActive = false
                        val targetPage = orderTabs.indexOf(targetTab).coerceAtLeast(0)
                        scope.launch {
                            pagerState.animateScrollToPage(targetPage)
                        }
                    },
                    onLaunchBatchTracking = { orders, phoneTailOverride ->
                        if (viewModel.launchBatchTrackingFromAiHub(orders, phoneTailOverride)) {
                            showBatchTrackingScreen = true
                        }
                    },
                    onOpenAnalytics = { request ->
                        viewModel.prepareAnalyticsFromAiHub(request)
                        pendingAutoBriefingFromAiHub = request.autoGenerateBriefing
                        showAnalyticsFromAiHub = true
                        viewModel.ensureAnalyticsLoaded()
                    }
                )
            } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CollapsibleOrdersHeader(
                    collapseFraction = collapseFraction,
                    selectedTab = uiState.selectedTab,
                    selectedProvinceScope = uiState.selectedProvinceScope,
                    provinceCounts = uiState.provinceCountsForCurrentTab,
                    filteredCount = uiState.filteredOrders.size,
                    totalAmount = uiState.totalFilteredAmount,
                    averageOrderPrice = uiState.averageOrderPrice,
                    authStatus = uiState.authStatus,
                    hasAvailableUpdate = uiState.hasAvailableUpdate,
                    isLoadingOrRefreshing = uiState.isLoading || uiState.isRefreshing,
                    scanProgress = uiState.scanProgress,
                    lastSyncMs = uiState.lastSyncMs,
                    searchQuery = uiState.searchQuery,
                    isSearchingLogistics = uiState.isSearchingLogistics,
                    logisticsSearchStatus = uiState.logisticsSearchStatus,
                    filterState = uiState.activeTimeFilter,
                    searchFocusRequester = searchFocusRequester,
                    onSelectProvinceScope = viewModel::selectProvinceScope,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onClearSearch = viewModel::clearSearchQuery,
                    onCompactSearchClick = {
                        animateCollapseTo(0f) {
                            scope.launch {
                                delay(60L)
                                runCatching { searchFocusRequester.requestFocus() }
                            }
                        }
                    },
                    onSelectPreset = viewModel::selectTimePreset,
                    onResetTimeFilter = viewModel::resetTimeFilter,
                    onBatchTrackingClick = {
                        viewModel.clearBatchPhoneTailOverride()
                        viewModel.prepareBatchTrackingScreen()
                        showBatchTrackingScreen = true
                    },
                    onRefreshClick = {
                        if (!uiState.isShippedSelectionMode) {
                            viewModel.refreshCurrentTab()
                        }
                    },
                    onAccountClick = viewModel::openAccountSheet,
                    refreshEnabled = !uiState.isShippedSelectionMode
                )

                activeAiOrderFilter?.let { filter ->
                    ActiveAiFilterBanner(
                        filter = filter,
                        onReopenSheet = {
                            if (aiSettingsState.enabled) {
                                isAiHubActive = true
                            }
                        },
                        onClear = viewModel::clearActiveAiOrderFilter,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                if (uiState.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN &&
                    uiState.filteredOrders.isNotEmpty() &&
                    !uiState.errorMessage.isNullOrBlank()
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("auth_expired_inline_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uiState.errorMessage ?: "登录状态已失效，当前展示为本地缓存订单",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::retryAfterError,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("banner_retry_login_button")
                                ) {
                                    Text(text = stringResource(R.string.action_retry))
                                }
                                Button(
                                    onClick = viewModel::openInteractiveWebLogin,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("banner_web_login_button")
                                ) {
                                    Text(text = stringResource(R.string.action_web_login))
                                }
                            }
                        }
                    }
                }

                // Adaptive Content Body
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            listViewportTopPx = coords.boundsInRoot().top
                        }
                ) {
                    val isWideScreen = maxWidth >= 600.dp
                    LaunchedEffect(isWideScreen) {
                        activeIsWideScreen = isWideScreen
                    }
                    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val listBottomPadding = navBarBottom + 104.dp

                    PullToRefreshBox(
                        isRefreshing = if (uiState.isShippedSelectionMode) false else uiState.isRefreshing,
                        onRefresh = {
                            if (!uiState.isShippedSelectionMode) {
                                viewModel.refreshCurrentTab()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(nestedScrollConnection)
                                .graphicsLayer {
                                    val t = contentTransition.value
                                    alpha = 0.25f + 0.75f * t
                                    translationY = (1f - t) * 14.dp.toPx()
                                }
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                userScrollEnabled = !uiState.isShippedSelectionMode,
                                pageSpacing = 12.dp,
                                beyondViewportPageCount = 1,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("orders_tab_pager")
                            ) { pageIndex ->
                                val pageTab = orderTabs[pageIndex]
                                val pageFilter = uiState.timeFiltersByTab[pageTab] ?: TimeFilterState()
                                val pageRaw = uiState.rawOrdersByTab[pageTab]
                                val pageOrders = if (pageTab == uiState.selectedTab) {
                                    uiState.filteredOrders
                                } else {
                                    remember(
                                        pageRaw,
                                        uiState.selectedProvinceScope,
                                        pageFilter,
                                        uiState.searchQuery,
                                        uiState.resolvedLogisticsByOrderId,
                                        activeAiOrderFilter
                                    ) {
                                        OrderViewModel.filterOrders(
                                            orders = pageRaw.orEmpty(),
                                            provinceScope = uiState.selectedProvinceScope,
                                            timeFilter = pageFilter,
                                            searchQuery = uiState.searchQuery,
                                            resolvedLogistics = uiState.resolvedLogisticsByOrderId,
                                            aiOrderFilter = activeAiOrderFilter
                                        )
                                    }
                                }
                                val pageIsLoading = (pageTab == uiState.selectedTab && uiState.isLoading) ||
                                    (pageRaw == null && uiState.errorMessage == null)
                                val pageError = if (pageTab == uiState.selectedTab) uiState.errorMessage else null
                                val pageListState = if (pageTab == OrderTab.PENDING_SHIPMENT) {
                                    pendingListState
                                } else {
                                    shippedListState
                                }
                                val pageGridState = if (pageTab == OrderTab.PENDING_SHIPMENT) {
                                    pendingGridState
                                } else {
                                    shippedGridState
                                }

                                Box(modifier = Modifier.fillMaxSize()) {
                                    when {
                                        pageIsLoading && pageOrders.isEmpty() -> {
                                            LazyColumn(
                                                contentPadding = PaddingValues(
                                                    start = 16.dp,
                                                    end = 16.dp,
                                                    top = 6.dp,
                                                    bottom = listBottomPadding
                                                ),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .widthIn(max = 720.dp)
                                                    .align(Alignment.TopCenter)
                                            ) {
                                                items(5) {
                                                    OrderCardSkeleton()
                                                }
                                            }
                                        }

                                        pageError != null && pageOrders.isEmpty() -> {
                                            ErrorStateCard(
                                                message = pageError,
                                                showWebLoginButton = uiState.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN,
                                                onRetry = viewModel::retryAfterError,
                                                onOpenWebLogin = viewModel::openInteractiveWebLogin,
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .padding(horizontal = 20.dp, vertical = 28.dp)
                                            )
                                        }

                                        pageOrders.isEmpty() -> {
                                            EmptyStateCard(
                                                tab = pageTab,
                                                provinceScope = uiState.selectedProvinceScope,
                                                searchQuery = uiState.searchQuery,
                                                isSearchingLogistics = pageTab == uiState.selectedTab && uiState.isSearchingLogistics,
                                                logisticsSearchStatus = uiState.logisticsSearchStatus,
                                                isTimeFiltered = pageFilter.isActive,
                                                onClearSearch = viewModel::clearSearchQuery,
                                                onResetTimeFilter = viewModel::resetTimeFilter,
                                                onRefresh = viewModel::refreshCurrentTab,
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .padding(horizontal = 20.dp, vertical = 28.dp)
                                            )
                                        }

                                        isWideScreen -> {
                                            LazyVerticalGrid(
                                                state = pageGridState,
                                                columns = GridCells.Fixed(2),
                                                contentPadding = PaddingValues(
                                                    start = 20.dp,
                                                    end = 20.dp,
                                                    top = 6.dp,
                                                    bottom = listBottomPadding
                                                ),
                                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .widthIn(max = 1040.dp)
                                                    .align(Alignment.TopCenter)
                                            ) {
                                                items(
                                                    items = pageOrders,
                                                    key = { itemKey(it) },
                                                    contentType = { "order_card" }
                                                ) { order ->
                                                    val isShippedPage = pageTab == OrderTab.RECENT_SHIPPED
                                                    val orderKey = itemKey(order)
                                                    OrderCard(
                                                        order = order,
                                                        onViewDetailClick = viewModel::openOrderDetail,
                                                        onViewLogisticsClick = viewModel::viewLogistics,
                                                        selectionMode = isShippedPage && uiState.isShippedSelectionMode,
                                                        isSelected = isShippedPage && orderKey in uiState.selectedShippedOrderKeys,
                                                        onLongClick = if (isShippedPage) {
                                                            {
                                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                viewModel.enterShippedSelection(order)
                                                            }
                                                        } else {
                                                            null
                                                        },
                                                        onToggleSelect = if (isShippedPage) {
                                                            {
                                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                viewModel.toggleShippedOrderSelection(order)
                                                            }
                                                        } else {
                                                            null
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        else -> {
                                            LazyColumn(
                                                state = pageListState,
                                                contentPadding = PaddingValues(
                                                    start = 16.dp,
                                                    end = 16.dp,
                                                    top = 6.dp,
                                                    bottom = listBottomPadding
                                                ),
                                                verticalArrangement = Arrangement.spacedBy(11.dp),
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                items(
                                                    items = pageOrders,
                                                    key = { itemKey(it) },
                                                    contentType = { "order_card" }
                                                ) { order ->
                                                    val isShippedPage = pageTab == OrderTab.RECENT_SHIPPED
                                                    val orderKey = itemKey(order)
                                                    OrderCard(
                                                        order = order,
                                                        onViewDetailClick = viewModel::openOrderDetail,
                                                        onViewLogisticsClick = viewModel::viewLogistics,
                                                        selectionMode = isShippedPage && uiState.isShippedSelectionMode,
                                                        isSelected = isShippedPage && orderKey in uiState.selectedShippedOrderKeys,
                                                        onLongClick = if (isShippedPage) {
                                                            {
                                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                viewModel.enterShippedSelection(order)
                                                            }
                                                        } else {
                                                            null
                                                        },
                                                        onToggleSelect = if (isShippedPage) {
                                                            {
                                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                viewModel.toggleShippedOrderSelection(order)
                                                            }
                                                        } else {
                                                            null
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // WeChat-style floating "↓ 选择到这里" / "↑ 选择到这里" capsule on 近两天已发货
                                    if (pageTab == OrderTab.RECENT_SHIPPED && uiState.isShippedSelectionMode && pageOrders.isNotEmpty()) {
                                        val orderedShippedKeys = remember(pageOrders) {
                                            pageOrders.map(::itemKey)
                                        }
                                        var viewportTopInRoot by remember { mutableFloatStateOf(0f) }
                                        var viewportHeightPx by remember { mutableFloatStateOf(0f) }
                                        var measuredDownPillBottomOffsetPx by remember { mutableFloatStateOf(-1f) }
                                        var measuredUpPillTopFromBottomPx by remember { mutableFloatStateOf(-1f) }

                                        val checkboxRadiusPx = with(density) { 11.dp.toPx() }
                                        val defaultDownPillBottomPx = with(density) { (8.dp + 42.dp).toPx() }
                                        val defaultUpPillTopFromBottomPx = with(density) { (navBarBottom + 78.dp + 42.dp).toPx() }
                                        val bottomBarTopFromBottomPx = with(density) { (navBarBottom + 66.dp).toPx() }

                                        // Invisible full-size anchor measuring exact viewport box bounds in root space
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .onGloballyPositioned { coords ->
                                                    val bounds = coords.boundsInRoot()
                                                    viewportTopInRoot = bounds.top
                                                    viewportHeightPx = bounds.height
                                                }
                                        )

                                        val rangePillState by remember(
                                            orderedShippedKeys,
                                            uiState.selectedShippedOrderKeys,
                                            uiState.shippedSelectionAnchorKey,
                                            isWideScreen,
                                            checkboxRadiusPx,
                                            defaultDownPillBottomPx,
                                            defaultUpPillTopFromBottomPx,
                                            bottomBarTopFromBottomPx
                                        ) {
                                            derivedStateOf {
                                                val vHeight = viewportHeightPx
                                                if (vHeight <= 0f) return@derivedStateOf null

                                                val downPillBottomPx = if (measuredDownPillBottomOffsetPx > 0f) {
                                                    measuredDownPillBottomOffsetPx
                                                } else {
                                                    defaultDownPillBottomPx
                                                }
                                                val upPillTopFromBottomPx = if (measuredUpPillTopFromBottomPx > 0f) {
                                                    measuredUpPillTopFromBottomPx
                                                } else {
                                                    defaultUpPillTopFromBottomPx
                                                }
                                                val upPillTopPx = (vHeight - upPillTopFromBottomPx).coerceAtLeast(0f)
                                                val bottomBarTopPx = (vHeight - bottomBarTopFromBottomPx).coerceAtLeast(0f)

                                                val visibleBounds = if (isWideScreen) {
                                                    val layoutInfo = shippedGridState.layoutInfo
                                                    val startOffset = layoutInfo.viewportStartOffset
                                                    layoutInfo.visibleItemsInfo.mapNotNull { info ->
                                                        val key = orderedShippedKeys.getOrNull(info.index) ?: return@mapNotNull null
                                                        val itemTop = (info.offset.y - startOffset).toFloat()
                                                        val centerY = itemTop + info.size.height / 2f
                                                        VisibleOrderCheckboxBound(
                                                            key = key,
                                                            index = info.index,
                                                            checkboxTopPx = centerY - checkboxRadiusPx,
                                                            checkboxBottomPx = centerY + checkboxRadiusPx
                                                        )
                                                    }
                                                } else {
                                                    val layoutInfo = shippedListState.layoutInfo
                                                    val startOffset = layoutInfo.viewportStartOffset
                                                    layoutInfo.visibleItemsInfo.mapNotNull { info ->
                                                        val key = orderedShippedKeys.getOrNull(info.index) ?: return@mapNotNull null
                                                        val itemTop = (info.offset - startOffset).toFloat()
                                                        val centerY = itemTop + info.size / 2f
                                                        VisibleOrderCheckboxBound(
                                                            key = key,
                                                            index = info.index,
                                                            checkboxTopPx = centerY - checkboxRadiusPx,
                                                            checkboxBottomPx = centerY + checkboxRadiusPx
                                                        )
                                                    }
                                                }

                                                resolveRangeSelectPillForBounds(
                                                    orderedKeys = orderedShippedKeys,
                                                    selectedKeys = uiState.selectedShippedOrderKeys,
                                                    anchorKey = uiState.shippedSelectionAnchorKey,
                                                    visibleBounds = visibleBounds,
                                                    downPillBottomPx = downPillBottomPx,
                                                    upPillTopPx = upPillTopPx,
                                                    bottomBarTopPx = bottomBarTopPx
                                                )
                                            }
                                        }

                                        val activePill = rangePillState
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = activePill?.direction == RangePillDirection.DOWN_TO_HERE,
                                            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = tween(150)),
                                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120)),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(start = 16.dp, top = 8.dp)
                                        ) {
                                            WeChatRangeSelectPill(
                                                direction = RangePillDirection.DOWN_TO_HERE,
                                                onPillVisualBoundsChanged = { _, bottomInRoot ->
                                                    val relBottom = bottomInRoot - viewportTopInRoot
                                                    if (relBottom > 0f && kotlin.math.abs(relBottom - measuredDownPillBottomOffsetPx) > 1f) {
                                                        measuredDownPillBottomOffsetPx = relBottom
                                                    }
                                                },
                                                onClick = {
                                                    val target = activePill?.targetKey ?: return@WeChatRangeSelectPill
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.selectShippedRangeTo(target)
                                                }
                                            )
                                        }

                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = activePill?.direction == RangePillDirection.UP_TO_HERE,
                                            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = tween(150)),
                                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120)),
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(start = 16.dp, bottom = navBarBottom + 78.dp)
                                        ) {
                                            WeChatRangeSelectPill(
                                                direction = RangePillDirection.UP_TO_HERE,
                                                onPillVisualBoundsChanged = { topInRoot, _ ->
                                                    val fromBottom = (viewportTopInRoot + viewportHeightPx) - topInRoot
                                                    if (fromBottom > 0f && kotlin.math.abs(fromBottom - measuredUpPillTopFromBottomPx) > 1f) {
                                                        measuredUpPillTopFromBottomPx = fromBottom
                                                    }
                                                },
                                                onClick = {
                                                    val target = activePill?.targetKey ?: return@WeChatRangeSelectPill
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.selectShippedRangeTo(target)
                                                }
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
        }

        // Silent offscreen WebView fallback for automatic portal login (kept outside backdrop layer)
        if (uiState.runSilentWebAuth) {
            key(uiState.silentWebAuthNonce) {
                SilentWebViewAutoLogin(
                    account = uiState.account,
                    password = uiState.password,
                    rejectedTokens = uiState.rejectedAuthTokens,
                    onTokenCaptured = viewModel::onWebViewTokenCaptured,
                    onRendererCrash = viewModel::onSilentWebViewCrash
                )
            }
        }

        // Unified, single-instance warm China Post engine shared by Home Sheet and Batch Tracking
        UnifiedSilentChinaPostEngine(
            activeTrackingNumber = uiState.activeSilentEngineRequest?.trackingNumber,
            phoneTail = uiState.effectiveBatchPhoneTail,
            requestNonce = uiState.activeSilentEngineRequest?.nonce ?: 0,
            forceFullReload = uiState.activeSilentEngineRequest?.forceFullReload ?: false,
            onProgress = viewModel::onSilentEngineProgress,
            onOutcome = viewModel::onSilentEngineOutcome
        )

        // Layer 2: Floating Liquid Glass Bottom Tab Bar (hidden smoothly during multi-select)
        AnimatedVisibility(
            visible = !uiState.isShippedSelectionMode,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(200)),
            exit = fadeOut(tween(140)) + slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .widthIn(max = 420.dp)
        ) {
            FloatingLiquidOrderTabBar(
                backdrop = ordersPageBackdrop,
                selectedTab = uiState.selectedTab,
                showAiHubTab = aiSettingsState.enabled,
                isAiHubSelected = isAiHubActive,
                tabPositionProvider = {
                    when {
                        aiSettingsState.enabled && isAiHubActive -> 1f
                        aiSettingsState.enabled -> {
                            val rawPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                            if (rawPos < 0.5f) 0f else 2f
                        }
                        else -> (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, (orderTabs.size - 1).toFloat())
                    }
                },
                tabCounts = uiState.tabCounts,
                onSelectAiHub = {
                    if (aiSettingsState.enabled) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isAiHubActive = true
                    }
                },
                onSelectTab = { tab ->
                    isAiHubActive = false
                    viewModel.selectTab(tab)
                    val targetPage = orderTabs.indexOf(tab).coerceAtLeast(0)
                    if (pagerState.currentPage != targetPage || pagerState.currentPageOffsetFraction != 0f) {
                        scope.launch {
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
                onDoubleTapActiveTab = { tab ->
                    if (!isAiHubActive && tab == latestSelectedTab) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        launchScrollTabToTop(tab)
                    }
                }
            )
        }

        // Layer 2b: Floating Batch Selection Bottom Bar sharing the exact Liquid Glass surface
        val allVisibleShippedSelected = remember(uiState.filteredOrders, uiState.selectedShippedOrderKeys, uiState.selectedTab) {
            uiState.selectedTab == OrderTab.RECENT_SHIPPED &&
                uiState.filteredOrders.isNotEmpty() &&
                uiState.filteredOrders.all { orderSelectionKey(it) in uiState.selectedShippedOrderKeys }
        }
        AnimatedVisibility(
            visible = uiState.isShippedSelectionMode,
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(220)),
            exit = fadeOut(tween(140)) + slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .widthIn(max = 460.dp)
        ) {
            BatchSelectionBottomBar(
                backdrop = ordersPageBackdrop,
                selectedCount = uiState.selectedShippedCount,
                allSelected = allVisibleShippedSelected,
                onCancel = viewModel::exitShippedSelection,
                onToggleSelectAll = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.toggleSelectAllVisibleShipped()
                },
                onConfirmBatchTrack = {
                    viewModel.clearBatchPhoneTailOverride()
                    if (viewModel.launchBatchTrackingForSelectedOrders()) {
                        showBatchTrackingScreen = true
                    }
                }
            )
        }

        // Layer 2c: Liquid Glass quick-jump scroll arrows (kept outside ordersPageBackdrop to prevent self-sampling)
        val topJumpPadding = with(density) { listViewportTopPx.toDp() } + 8.dp
        val overlayNavBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        AnimatedVisibility(
            visible = !isAiHubActive && scrollJumpDirection == ScrollJumpDirection.UP_TO_NEWEST && uiState.filteredOrders.size > 1,
            enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.88f, animationSpec = tween(160)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.88f, animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = topJumpPadding, end = 16.dp)
        ) {
            FloatingScrollJumpButton(
                pointUp = true,
                backdrop = ordersPageBackdrop,
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    launchScrollTabToTop(latestSelectedTab)
                }
            )
        }

        AnimatedVisibility(
            visible = !isAiHubActive && scrollJumpDirection == ScrollJumpDirection.DOWN_TO_OLDEST && uiState.filteredOrders.size > 1,
            enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.88f, animationSpec = tween(160)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.88f, animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = overlayNavBarBottom + 78.dp, end = 16.dp)
        ) {
            FloatingScrollJumpButton(
                pointUp = false,
                backdrop = ordersPageBackdrop,
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    launchScrollTabToBottom(latestSelectedTab, uiState.filteredOrders.lastIndex)
                }
            )
        }

    // Secondary Screen: Batch Logistics Tracking ("批量查物流")
    AnimatedVisibility(
        visible = showBatchTrackingScreen,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        BatchTrackingScreen(
            state = batchUiState,
            trackingPhoneTail = uiState.effectiveBatchPhoneTail,
            onBack = {
                showBatchTrackingScreen = false
                viewModel.clearBatchPhoneTailOverride()
            },
            onSelectTimePreset = viewModel::selectBatchTimePreset,
            onApplyCustomTimeRange = viewModel::applyBatchCustomTimeRange,
            onDismissCustomTimeSheet = viewModel::dismissBatchCustomTimeSheet,
            onOpenAnchorOrderSheet = viewModel::openBatchAnchorOrderSheet,
            onDismissAnchorOrderSheet = viewModel::dismissBatchAnchorOrderSheet,
            onUpdateAnchorSearchQuery = viewModel::updateBatchAnchorSearchQuery,
            onSearchAnchorOrders = viewModel::searchBatchAnchorOrders,
            onSelectAnchorOrder = viewModel::selectBatchAnchorOrder,
            onReloadCurrentRange = viewModel::reloadBatchCurrentRange,
            onSelectTab = viewModel::selectBatchTab,
            onStartOrResumeBatch = viewModel::startOrResumeBatchQuery,
            onPauseBatch = viewModel::pauseBatchQuery,
            onRetryAll = viewModel::retryAllBatchQuery,
            onRetryFailedAndNoTrace = viewModel::retryFailedAndNoTraceBatch,
            onQuerySingleItem = viewModel::querySingleBatchItem,
            onCopyTracking = ::copyToClipboard,
            onOpenManualPage = { trackingNo ->
                activeManualTrackingQuery = trackingNo
            }
        )
    }

    // Secondary Screen: Full Order Detail ("订单详情")
    AnimatedVisibility(
        visible = uiState.orderDetailState !is OrderDetailUiState.Closed,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        val displayState = if (uiState.orderDetailState !is OrderDetailUiState.Closed) {
            uiState.orderDetailState
        } else {
            lastVisibleDetailState
        }
        OrderDetailScreen(
            state = displayState,
            provinceScope = uiState.selectedProvinceScope,
            onBack = viewModel::dismissOrderDetail,
            onRefresh = viewModel::refreshOrderDetail,
            onCopyText = ::copyDetailText
        )
    }

    // Secondary Screen: Full-Screen Settings ("设置")
    AnimatedVisibility(
        visible = uiState.showAccountSheet,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        SettingsScreen(
            account = uiState.account,
            password = uiState.password,
            authStatus = uiState.authStatus,
            trackingPhoneTail = uiState.trackingPhoneTail,
            appUpdateState = uiState.appUpdateState,
            preferUpdateMirror = uiState.preferUpdateMirror,
            checkBetaUpdates = uiState.checkBetaUpdates,
            aiSettingsState = aiSettingsState,
            onBack = {
                showAnalyticsScreen = false
                showChangelogScreen = false
                viewModel.dismissAccountSheet()
            },
            onOpenAnalytics = {
                showAnalyticsScreen = true
            },
            onOpenChangelog = {
                showChangelogScreen = true
            },
            onSavePhoneTail = viewModel::updateTrackingPhoneTail,
            onTogglePreferMirror = viewModel::setPreferUpdateMirror,
            onToggleCheckBetaUpdates = viewModel::setCheckBetaUpdates,
            onCheckUpdate = { viewModel.checkForAppUpdate(manual = true) },
            onDownloadUpdate = viewModel::startAppUpdateDownload,
            onCancelDownload = viewModel::cancelAppUpdateDownload,
            onInstallUpdate = viewModel::installDownloadedUpdate,
            onOpenUnknownSourcesSettings = {
                runCatching {
                    context.startActivity(viewModel.appUpdateManager.buildUnknownSourcesSettingsIntent())
                }
            },
            onToggleAiEnabled = viewModel::setAiEnabled,
            onSelectAiProvider = viewModel::selectAiProvider,
            onSaveAiApiKey = viewModel::saveAiApiKey,
            onClearAiApiKey = viewModel::clearAiApiKey,
            onTestAiConnection = viewModel::testAiConnection,
            onResetAiUsageStats = viewModel::resetAiUsageStats,
            onSaveAndRelogin = { acc, pwd ->
                showAnalyticsScreen = false
                showChangelogScreen = false
                viewModel.updateCredentialsAndRelogin(acc, pwd)
            },
            onOpenWebLogin = {
                showAnalyticsScreen = false
                showChangelogScreen = false
                viewModel.openInteractiveWebLogin()
            }
        )
    }

    // Secondary Screen (nested from Settings or launched from AI Hub): Data Analytics ("数据分析")
    AnimatedVisibility(
        visible = (uiState.showAccountSheet && showAnalyticsScreen) || showAnalyticsFromAiHub,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        DataAnalyticsScreen(
            state = analyticsUiState,
            aiReady = aiSettingsState.isReadyForRequests,
            aiBriefingState = aiBriefingState,
            aiQaState = analyticsQaState,
            onGenerateAiBriefing = viewModel::generateAnalyticsAiBriefing,
            onCancelAiBriefing = viewModel::cancelAnalyticsAiBriefing,
            onQaInputChange = viewModel::updateAnalyticsQaInput,
            onQaSubmit = viewModel::submitAnalyticsQa,
            onQaCancel = viewModel::cancelAnalyticsQa,
            onQaClear = viewModel::clearAnalyticsQa,
            onBack = {
                showAnalyticsScreen = false
                showAnalyticsFromAiHub = false
                pendingAutoBriefingFromAiHub = false
            },
            onEnsureLoaded = viewModel::ensureAnalyticsLoaded,
            onRefresh = viewModel::reloadAnalytics,
            onSelectTimePreset = viewModel::selectAnalyticsTimePreset,
            onApplyCustomTimeRange = viewModel::applyAnalyticsCustomTimeRange,
            onDismissCustomTimeSheet = viewModel::dismissAnalyticsCustomTimeSheet,
            onSelectRegionFilter = viewModel::selectAnalyticsRegionFilter,
            onOpenProvincePicker = viewModel::openAnalyticsProvincePicker,
            onDismissProvincePicker = viewModel::dismissAnalyticsProvincePicker,
            onSelectTrendMetric = viewModel::selectAnalyticsTrendMetric,
            onSelectTrendBucket = viewModel::selectAnalyticsTrendBucket,
            onSelectStatusSlice = viewModel::selectAnalyticsStatusSlice,
            onSelectProvinceSortMetric = viewModel::selectAnalyticsProvinceSortMetric,
            onDrillDownProvince = viewModel::drillDownAnalyticsProvince,
            onSelectPartyRole = viewModel::selectAnalyticsPartyRole,
            onSelectPartySortMetric = viewModel::selectAnalyticsPartySortMetric
        )
    }

    // Secondary Screen (nested from Settings): Changelog Timeline ("更新日志")
    AnimatedVisibility(
        visible = uiState.showAccountSheet && showChangelogScreen,
        enter = slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 3 },
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        ChangelogScreen(
            state = changelogUiState,
            onBack = { showChangelogScreen = false },
            onEnsureLoaded = viewModel::ensureChangelogLoaded,
            onRefresh = viewModel::reloadChangelog
        )
    }
    }

    // Interactive WebView Login Modal (if manual captcha/verification needed)
    if (uiState.showInteractiveWebLogin) {
        InteractiveWebLoginDialog(
            account = uiState.account,
            password = uiState.password,
            rejectedTokens = uiState.rejectedAuthTokens,
            onTokenCaptured = viewModel::onWebViewTokenCaptured,
            onRendererCrash = viewModel::onInteractiveWebViewCrash,
            onDismiss = viewModel::dismissInteractiveWebLogin
        )
    }

    // Logistics Modal Sheet
    LogisticsBottomSheet(
        state = uiState.logisticsState,
        inlineTrackingState = uiState.inlineTrackingState,
        onCopyTracking = ::copyToClipboard,
        onSilentQueryTracking = { trackingNo, forceRefresh ->
            viewModel.startSingleSilentTracking(trackingNo, forceRefresh)
        },
        onOpenTrackingPage = { trackingNo ->
            viewModel.cancelSingleSilentTracking()
            activeManualTrackingQuery = trackingNo
        },
        onRetry = viewModel::viewLogistics,
        onDismiss = {
            viewModel.dismissLogisticsSheet()
        }
    )

    // China Post 11185 Manual Page ("跳转查询界面": auto-fills waybill only, no phone tail)
    activeManualTrackingQuery?.let { trackingNo ->
        WaybillTrackingDialog(
            trackingNumber = trackingNo,
            onDismiss = { activeManualTrackingQuery = null }
        )
    }

    // Custom Time Range Modal Sheet
    if (uiState.showCustomTimeSheet) {
        CustomTimeRangeSheet(
            currentFilter = uiState.activeTimeFilter,
            onApply = viewModel::applyCustomTimeRange,
            onReset = viewModel::resetTimeFilter,
            onDismiss = viewModel::dismissCustomTimeSheet
        )
    }

    // AI Natural-Language Order Query Modal Sheet
    if (nlQueryState.isSheetOpen && aiSettingsState.isReadyForRequests) {
        val loadedCount = uiState.rawOrdersByTab[uiState.selectedTab]?.size ?: 0
        val tabLabel = if (uiState.selectedTab == OrderTab.PENDING_SHIPMENT) {
            stringResource(R.string.tab_pending_shipment)
        } else {
            stringResource(R.string.tab_recent_shipped)
        }
        AiOrderQueryBottomSheet(
            state = nlQueryState,
            loadedOrderCount = loadedCount,
            currentTabLabel = tabLabel,
            onQueryTextChange = viewModel::updateAiOrderQueryText,
            onSubmitQuery = viewModel::submitAiOrderQuery,
            onCancelQuery = viewModel::cancelAiOrderQuery,
            onApplyFilter = viewModel::applyAiOrderFilterFromResult,
            onDismiss = viewModel::dismissAiOrderQuerySheet
        )
    }
}

private enum class ScrollJumpDirection {
    NONE,
    UP_TO_NEWEST,
    DOWN_TO_OLDEST
}

private fun itemKey(order: OrderItem): String = orderSelectionKey(order)

@Composable
private fun EmptyStateCard(
    tab: OrderTab,
    provinceScope: ProvinceScope,
    searchQuery: String,
    isSearchingLogistics: Boolean,
    logisticsSearchStatus: String,
    isTimeFiltered: Boolean,
    onClearSearch: () -> Unit,
    onResetTimeFilter: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val hasSearch = searchQuery.isNotBlank()

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (hasSearch) AppIcons.SearchOff else AppIcons.Inbox,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = when {
                    hasSearch && isSearchingLogistics -> logisticsSearchStatus.ifBlank { "正在检索物流号…" }
                    hasSearch -> stringResource(R.string.empty_search_title)
                    tab == OrderTab.PENDING_SHIPMENT && provinceScope == ProvinceScope.GUANGDONG ->
                        stringResource(R.string.empty_pending_title)
                    tab == OrderTab.PENDING_SHIPMENT ->
                        stringResource(R.string.empty_pending_non_gd_title)
                    provinceScope == ProvinceScope.GUANGDONG ->
                        stringResource(R.string.empty_shipped_title)
                    else ->
                        stringResource(R.string.empty_shipped_non_gd_title)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (hasSearch && isSearchingLogistics) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "正在核对物流单号…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasSearch) {
                    OutlinedButton(
                        onClick = onClearSearch,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("empty_clear_search_button")
                    ) {
                        Text(text = stringResource(R.string.action_clear_search))
                    }
                } else if (isTimeFiltered) {
                    OutlinedButton(
                        onClick = onResetTimeFilter,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("empty_reset_time_button")
                    ) {
                        Text(text = stringResource(R.string.action_reset_time))
                    }
                }
                Button(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("empty_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_refresh))
                }
            }
        }
    }
}

@Composable
private fun ErrorStateCard(
    message: String,
    showWebLoginButton: Boolean,
    onRetry: () -> Unit,
    onOpenWebLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "连接遇到问题",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("error_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_retry))
                }
                if (showWebLoginButton) {
                    OutlinedButton(
                        onClick = onOpenWebLogin,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("error_web_login_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Language,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.action_web_login))
                    }
                }
            }
        }
    }
}
