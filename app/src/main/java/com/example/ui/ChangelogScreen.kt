package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppUpdateManager
import com.example.data.ChangelogParser
import com.example.model.ChangelogRelease
import com.example.model.ChangelogSyncSource
import com.example.model.ChangelogUiState
import com.example.ui.components.MarkdownBlocksView
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Minimalist Markdown-rendered Changelog Timeline screen synced with GitHub releases.
 * Features a slim left vertical timeline connector and an interactive right-side
 * dynamic scrubber rail with haptic snapping and floating version pill preview.
 */
@Composable
fun ChangelogScreen(
    state: ChangelogUiState,
    onBack: () -> Unit,
    onEnsureLoaded: () -> Unit,
    onRefresh: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        onEnsureLoaded()
    }

    BackHandler(onBack = onBack)

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPreviewVisible by remember { mutableStateOf(false) }
    var scrubTargetIndex by remember { mutableIntStateOf(0) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val activeScrollIndex by remember(state.releases.size) {
        derivedStateOf {
            if (state.releases.isEmpty()) return@derivedStateOf 0
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) return@derivedStateOf 0
            val firstVisible = listState.firstVisibleItemIndex
            val firstOffset = listState.firstVisibleItemScrollOffset
            // Offset header item index (item 0 is the subtle metadata strip)
            val releaseIndex = when {
                firstVisible == 0 && firstOffset < 40 -> 0
                firstVisible == 0 -> 0
                else -> (firstVisible - 1).coerceIn(0, state.releases.lastIndex)
            }
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
            val atBottom = lastVisibleItem != null &&
                lastVisibleItem.index == totalItems - 1 &&
                lastVisibleItem.offset + lastVisibleItem.size <= layoutInfo.viewportEndOffset + 4
            if (atBottom) state.releases.lastIndex else releaseIndex
        }
    }

    val displayedActiveIndex = if (isScrubbing) {
        scrubTargetIndex.coerceIn(0, (state.releases.size - 1).coerceAtLeast(0))
    } else {
        activeScrollIndex.coerceIn(0, (state.releases.size - 1).coerceAtLeast(0))
    }

    // Hide floating preview pill shortly after scrubbing/tapping stops
    LaunchedEffect(isScrubbing, scrubTargetIndex, scrubPreviewVisible) {
        if (!isScrubbing && scrubPreviewVisible) {
            delay(950L)
            scrubPreviewVisible = false
        }
    }

    val spinTransition = rememberInfiniteTransition(label = "changelog_sync_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "changelog_refresh_rotation"
    )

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
            // Minimalist Branded Header matching SettingsScreen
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
                        modifier = Modifier.testTag("changelog_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                    Text(
                        text = stringResource(R.string.title_changelog),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        ),
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing,
                        modifier = Modifier.testTag("changelog_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = Color.White,
                            modifier = Modifier
                                .size(22.dp)
                                .rotate(if (state.isRefreshing) spinAngle else 0f)
                        )
                    }
                }
            }

            // Content Area with Right-Side Dynamic Timeline Scrubber
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .widthIn(max = 720.dp)
            ) {
                when {
                    state.isLoading && state.releases.isEmpty() -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    state.releases.isEmpty() -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp)
                        ) {
                            Text(
                                text = state.errorMessage ?: "暂无更新日志",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 42.dp,
                                top = 12.dp,
                                bottom = 28.dp
                            ),
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .testTag("changelog_timeline_list")
                        ) {
                            item(key = "changelog_meta_strip") {
                                ChangelogMetaStrip(
                                    count = state.releases.size,
                                    syncSource = state.syncSource,
                                    isRefreshing = state.isRefreshing,
                                    errorMessage = state.errorMessage
                                )
                            }

                            itemsIndexed(
                                items = state.releases,
                                key = { _, release -> release.tagName }
                            ) { index, release ->
                                val isCurrent = ChangelogParser.normalizeVersion(release.versionName) ==
                                    ChangelogParser.normalizeVersion(BuildConfig.VERSION_NAME)
                                val isNewerThanCurrent = index == 0 &&
                                    AppUpdateManager.compareVersions(release.versionName, BuildConfig.VERSION_NAME) > 0
                                val isActive = index == displayedActiveIndex
                                val isFirst = index == 0
                                val isLast = index == state.releases.lastIndex

                                ChangelogTimelineRow(
                                    release = release,
                                    isFirst = isFirst,
                                    isLast = isLast,
                                    isActive = isActive,
                                    isCurrentVersion = isCurrent,
                                    isLatestNewerVersion = isNewerThanCurrent,
                                    onOpenRelease = { url ->
                                        if (url.isNotBlank()) {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                context.startActivity(intent)
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        // Right-Side Dynamic Timeline Scrubber Rail
                        if (state.releases.size > 1) {
                            DynamicTimelineScrubber(
                                releases = state.releases,
                                activeIndex = displayedActiveIndex,
                                isScrubbing = isScrubbing,
                                previewVisible = scrubPreviewVisible,
                                scrubFraction = scrubFraction,
                                onScrubStart = { idx, fraction ->
                                    isScrubbing = true
                                    scrubPreviewVisible = true
                                    scrubTargetIndex = idx
                                    scrubFraction = fraction
                                    scope.launch {
                                        listState.scrollToItem(idx + 1, 0)
                                    }
                                },
                                onScrubMove = { idx, fraction ->
                                    scrubFraction = fraction
                                    if (idx != scrubTargetIndex) {
                                        scrubTargetIndex = idx
                                        scope.launch {
                                            listState.scrollToItem(idx + 1, 0)
                                        }
                                    }
                                },
                                onScrubEnd = { isTap, targetIdx ->
                                    isScrubbing = false
                                    if (isTap) {
                                        scrubTargetIndex = targetIdx
                                        scrubPreviewVisible = true
                                        scope.launch {
                                            listState.animateScrollToItem(targetIdx + 1, 0)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .navigationBarsPadding()
                                    .padding(top = 18.dp, bottom = 18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangelogMetaStrip(
    count: Int,
    syncSource: ChangelogSyncSource,
    isRefreshing: Boolean,
    errorMessage: String?
) {
    val extColors = LocalYouxinColors.current
    val statusText = when {
        isRefreshing -> "正在同步 GitHub 时间线…"
        !errorMessage.isNullOrBlank() -> "离线记录 · 点击右上角重试"
        syncSource == ChangelogSyncSource.GITHUB -> "已同步 GitHub"
        syncSource == ChangelogSyncSource.CACHE -> "已缓存"
        else -> "内置记录"
    }
    val dotColor = when {
        isRefreshing -> MaterialTheme.colorScheme.primary
        !errorMessage.isNullOrBlank() -> extColors.pendingText
        syncSource == ChangelogSyncSource.GITHUB -> extColors.shippedText
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, bottom = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = "共 $count 个版本 · $statusText",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChangelogTimelineRow(
    release: ChangelogRelease,
    isFirst: Boolean,
    isLast: Boolean,
    isActive: Boolean,
    isCurrentVersion: Boolean,
    isLatestNewerVersion: Boolean,
    onOpenRelease: (String) -> Unit
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val railColor = extColors.cardBorder.copy(alpha = 0.85f)

    val dotSize by animateDpAsState(
        targetValue = if (isActive) 11.dp else 7.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "timeline_dot_size"
    )
    val dotColor by animateColorAsState(
        targetValue = when {
            isActive -> primaryColor
            isCurrentVersion -> primaryColor.copy(alpha = 0.72f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "timeline_dot_color"
    )
    val cardBorderColor by animateColorAsState(
        targetValue = if (isActive) {
            primaryColor.copy(alpha = 0.30f)
        } else {
            extColors.cardBorder
        },
        animationSpec = tween(durationMillis = 220),
        label = "timeline_card_border"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Minimalist Left Vertical Timeline Track + Node
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .width(22.dp)
                .fillMaxHeight()
        ) {
            if (!isFirst) {
                Box(
                    modifier = Modifier
                        .width(1.2.dp)
                        .height(14.dp)
                        .align(Alignment.TopCenter)
                        .background(railColor)
                )
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .width(1.2.dp)
                        .fillMaxHeight()
                        .align(Alignment.TopCenter)
                        .background(railColor)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(18.dp)
            ) {
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(17.dp)
                            .clip(CircleShape)
                            .background(primaryColor.copy(alpha = 0.16f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        // Version Header + Minimalist Markdown Card
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 8.dp else 18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(
                    text = release.tagName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoCodeFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isActive) primaryColor else MaterialTheme.colorScheme.onSurface
                )

                if (isCurrentVersion) {
                    Spacer(modifier = Modifier.width(7.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = primaryColor.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "当前",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp
                            ),
                            color = primaryColor,
                            modifier = Modifier.padding(horizontal = 6.5.dp, vertical = 2.dp)
                        )
                    }
                } else if (isLatestNewerVersion) {
                    Spacer(modifier = Modifier.width(7.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extColors.shippedBg
                    ) {
                        Text(
                            text = "最新",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp
                            ),
                            color = extColors.shippedText,
                            modifier = Modifier.padding(horizontal = 6.5.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (release.dateLabel.isNotBlank()) {
                    Text(
                        text = release.dateLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoCodeFontFamily,
                            fontFeatureSettings = "tnum",
                            fontSize = 11.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }

                if (release.htmlUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { onOpenRelease(release.htmlUrl) }
                    ) {
                        Icon(
                            imageVector = AppIcons.OpenInNew,
                            contentDescription = "在 GitHub 查看 ${release.tagName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.60f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(if (isActive) 1.dp else 0.75.dp, cardBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (release.blocks.isNotEmpty()) {
                    MarkdownBlocksView(
                        blocks = release.blocks,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)
                    )
                } else {
                    Text(
                        text = release.markdownBody.ifBlank { "无详细说明" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)
                    )
                }
            }
        }
    }
}

/**
 * Slim interactive right-side timeline scrubber rail synced with scrolling.
 * Supports tap-to-jump and smooth vertical drag with haptic ticks and a floating
 * version + date bubble that tracks the active thumb.
 */
@Composable
private fun DynamicTimelineScrubber(
    releases: List<ChangelogRelease>,
    activeIndex: Int,
    isScrubbing: Boolean,
    previewVisible: Boolean,
    scrubFraction: Float,
    onScrubStart: (index: Int, fraction: Float) -> Unit,
    onScrubMove: (index: Int, fraction: Float) -> Unit,
    onScrubEnd: (isTap: Boolean, targetIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val count = releases.size
    val targetFraction = if (isScrubbing) {
        scrubFraction.coerceIn(0f, 1f)
    } else {
        if (count > 1) activeIndex.toFloat() / (count - 1).toFloat() else 0f
    }

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (isScrubbing) {
            spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)
        } else {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f)
        },
        label = "scrubber_thumb_fraction"
    )

    val railWidth by animateDpAsState(
        targetValue = if (isScrubbing) 3.dp else 2.dp,
        animationSpec = tween(durationMillis = 150),
        label = "scrubber_rail_width"
    )

    val activeRelease = releases.getOrNull(activeIndex.coerceIn(0, count - 1))

    BoxWithConstraints(
        modifier = modifier
            .width(48.dp)
            .testTag("changelog_timeline_scrubber")
            .pointerInput(count) {
                if (count <= 1) return@pointerInput
                val verticalPaddingPx = with(density) { 16.dp.toPx() }
                val usableHeight = (size.height - verticalPaddingPx * 2f).coerceAtLeast(1f)

                fun fractionForY(y: Float): Float {
                    return ((y - verticalPaddingPx) / usableHeight).coerceIn(0f, 1f)
                }

                fun indexForFraction(fraction: Float): Int {
                    return (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startFraction = fractionForY(down.position.y)
                    var lastIdx = indexForFraction(startFraction)
                    var moved = false
                    var startY = down.position.y

                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onScrubStart(lastIdx, startFraction)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            change.consume()
                            onScrubEnd(!moved, lastIdx)
                            break
                        }
                        if (kotlin.math.abs(change.position.y - startY) > 6f) {
                            moved = true
                        }
                        change.consume()
                        val f = fractionForY(change.position.y)
                        val idx = indexForFraction(f)
                        if (idx != lastIdx) {
                            lastIdx = idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onScrubMove(idx, f)
                    }
                }
            }
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }
        val innerPadPx = with(density) { 16.dp.toPx() }
        val usablePx = (totalHeightPx - innerPadPx * 2f).coerceAtLeast(1f)
        val thumbCenterYPx = innerPadPx + animatedFraction * usablePx

        // Slim vertical track centered near the right edge
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp - railWidth / 2, top = 16.dp, bottom = 16.dp)
                .width(railWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .background(extColors.cardBorder.copy(alpha = if (isScrubbing) 0.9f else 0.55f))
        )

        // Subtle version ticks along the track
        for (i in 0 until count) {
            val f = if (count > 1) i.toFloat() / (count - 1).toFloat() else 0f
            val yPx = innerPadPx + f * usablePx
            val isNodeActive = i == activeIndex
            val isMajor = i == 0 || i == count - 1 || i % 3 == 0
            val tickWidth = when {
                isNodeActive -> 10.dp
                isMajor -> 7.dp
                else -> 4.dp
            }
            val tickHeight = if (isNodeActive) 3.dp else 1.8.dp
            val tickAlpha = when {
                isNodeActive -> 0f // Covered by animated pill thumb
                isMajor -> 0.55f
                else -> 0.28f
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp - (tickWidth - 2.dp) / 2)
                    .offset {
                        IntOffset(
                            x = 0,
                            y = (yPx - with(density) { tickHeight.toPx() } / 2f).roundToInt()
                        )
                    }
                    .width(tickWidth)
                    .height(tickHeight)
                    .alpha(tickAlpha)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }

        // Active spring-animated pill thumb
        val thumbSize by animateDpAsState(
            targetValue = if (isScrubbing) 14.dp else 9.dp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "scrubber_thumb_size"
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 14.dp - (thumbSize - 2.dp) / 2)
                .offset {
                    IntOffset(
                        x = 0,
                        y = (thumbCenterYPx - with(density) { thumbSize.toPx() } / 2f).roundToInt()
                    )
                }
        ) {
            if (isScrubbing) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(primaryColor.copy(alpha = 0.18f))
                )
            }
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(primaryColor)
            )
        }

        // Floating version + date preview pill popping left of the active thumb
        val bubbleHalfHeightPx = with(density) { 18.dp.toPx() }
        val bubbleTopPx = (thumbCenterYPx - bubbleHalfHeightPx)
            .coerceIn(with(density) { 4.dp.toPx() }, (totalHeightPx - bubbleHalfHeightPx * 2f).coerceAtLeast(4f))

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    IntOffset(
                        x = -with(density) { 40.dp.toPx() }.roundToInt(),
                        y = bubbleTopPx.roundToInt()
                    )
                }
                .wrapContentWidth(
                    align = Alignment.End,
                    unbounded = true
                )
        ) {
            AnimatedVisibility(
                visible = previewVisible && activeRelease != null,
                enter = fadeIn(tween(130)) + scaleIn(
                    initialScale = 0.85f,
                    transformOrigin = TransformOrigin(1f, 0.5f),
                    animationSpec = tween(160)
                ),
                exit = fadeOut(tween(180)) + scaleOut(
                    targetScale = 0.88f,
                    transformOrigin = TransformOrigin(1f, 0.5f),
                    animationSpec = tween(180)
                )
            ) {
                activeRelease?.let { release ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp,
                        border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.32f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = release.tagName,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = MonoCodeFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = primaryColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (release.dateLabel.isNotBlank()) {
                                Text(
                                    text = release.dateLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontSize = 10.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
