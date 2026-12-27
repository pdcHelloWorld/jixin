package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Thin state wrapper around Kyant0's official [LayerBackdrop] (`io.github.kyant0:backdrop`).
 */
@Stable
class LiquidGlassBackdropState(
    val layerBackdrop: LayerBackdrop
)

@Composable
fun rememberLiquidGlassBackdrop(): LiquidGlassBackdropState {
    val backdrop = rememberLayerBackdrop()
    return remember(backdrop) { LiquidGlassBackdropState(backdrop) }
}

/**
 * Marks a composable container as a live backdrop sampling source using Kyant0's `layerBackdrop`.
 */
fun Modifier.liquidGlassBackdrop(state: LiquidGlassBackdropState): Modifier =
    this.layerBackdrop(state.layerBackdrop)

@Immutable
data class LiquidGlassSpec(
    val cornerRadius: Dp,
    val blurRadius: Dp,
    val refractionHeight: Dp,
    val refractionAmount: Dp,
    val chromaticAberration: Boolean = false,
    val depthEffect: Boolean = false,
    val enableVibrancy: Boolean = true,
    val surfaceTintTop: Color,
    val surfaceTintBottom: Color,
    val highlightAlpha: Float = 1f,
    val shadowRadius: Dp = 0.dp,
    val shadowColor: Color = Color.Black.copy(alpha = 0.14f)
)

object LiquidGlassDefaults {

    /**
     * Outer floating bottom tab capsule configured with Kyant0's Liquid Glass effect.
     */
    @Composable
    fun floatingTabBarSpec(isDark: Boolean = isSystemInDarkTheme()): LiquidGlassSpec {
        return remember(isDark) {
            if (isDark) {
                LiquidGlassSpec(
                    cornerRadius = 999.dp,
                    blurRadius = 8.dp,
                    refractionHeight = 12.dp,
                    refractionAmount = 24.dp,
                    chromaticAberration = false,
                    depthEffect = false,
                    enableVibrancy = true,
                    surfaceTintTop = Color(0xFF141820).copy(alpha = 0.56f),
                    surfaceTintBottom = Color(0xFF0E121A).copy(alpha = 0.62f),
                    highlightAlpha = 0.85f,
                    shadowRadius = 16.dp,
                    shadowColor = Color.Black.copy(alpha = 0.28f)
                )
            } else {
                LiquidGlassSpec(
                    cornerRadius = 999.dp,
                    blurRadius = 8.dp,
                    refractionHeight = 12.dp,
                    refractionAmount = 24.dp,
                    chromaticAberration = false,
                    depthEffect = false,
                    enableVibrancy = true,
                    surfaceTintTop = Color.White.copy(alpha = 0.55f),
                    surfaceTintBottom = Color.White.copy(alpha = 0.45f),
                    highlightAlpha = 0.95f,
                    shadowRadius = 14.dp,
                    shadowColor = Color.Black.copy(alpha = 0.12f)
                )
            }
        }
    }

    /**
     * Expanded KPI Card ("单数和金额卡片") — Kyant0 Surface Liquid Glass over the header backdrop.
     */
    @Composable
    fun headerKpiCardSpec(): LiquidGlassSpec = remember {
        LiquidGlassSpec(
            cornerRadius = 22.dp,
            blurRadius = 4.dp,
            refractionHeight = 12.dp,
            refractionAmount = 24.dp,
            chromaticAberration = false,
            depthEffect = false,
            enableVibrancy = true,
            surfaceTintTop = Color.White.copy(alpha = 0.14f),
            surfaceTintBottom = Color.White.copy(alpha = 0.06f),
            highlightAlpha = 0.9f,
            shadowRadius = 0.dp
        )
    }

    /**
     * Collapsed Sticky KPI Pill ("收缩的顶部卡片") — Kyant0 crystal Liquid Glass lozenge.
     */
    @Composable
    fun compactKpiPillSpec(): LiquidGlassSpec = remember {
        LiquidGlassSpec(
            cornerRadius = 16.dp,
            blurRadius = 4.dp,
            refractionHeight = 10.dp,
            refractionAmount = 20.dp,
            chromaticAberration = false,
            depthEffect = false,
            enableVibrancy = true,
            surfaceTintTop = Color.White.copy(alpha = 0.16f),
            surfaceTintBottom = Color.White.copy(alpha = 0.08f),
            highlightAlpha = 0.9f,
            shadowRadius = 0.dp
        )
    }
}

/**
 * Applies Kyant0's genuine `Modifier.drawBackdrop` (`io.github.kyant0:backdrop`) with
 * `vibrancy()`, `blur()`, `lens()`, `Highlight.Default`, and `Shadow`.
 */
fun Modifier.liquidGlassSurface(
    backdrop: LiquidGlassBackdropState?,
    spec: LiquidGlassSpec
): Modifier = composed {
    val shape = remember(spec.cornerRadius) {
        if (spec.cornerRadius >= 900.dp) CircleShape else RoundedCornerShape(spec.cornerRadius)
    }
    val tintBrush = remember(spec.surfaceTintTop, spec.surfaceTintBottom) {
        Brush.verticalGradient(colors = listOf(spec.surfaceTintTop, spec.surfaceTintBottom))
    }
    val cachedHighlight = remember(spec.highlightAlpha) {
        if (spec.highlightAlpha > 0.01f) Highlight.Default.copy(alpha = spec.highlightAlpha) else null
    }
    val cachedShadow = remember(spec.shadowRadius, spec.shadowColor) {
        if (spec.shadowRadius > 0.dp) Shadow(radius = spec.shadowRadius, color = spec.shadowColor) else null
    }

    if (backdrop == null) {
        this
            .clip(shape)
            .background(tintBrush)
    } else {
        this.drawBackdrop(
            backdrop = backdrop.layerBackdrop,
            shape = { shape },
            effects = {
                if (spec.enableVibrancy) {
                    vibrancy()
                }
                if (spec.blurRadius > 0.dp) {
                    blur(spec.blurRadius.toPx())
                }
                if (spec.refractionHeight > 0.dp && spec.refractionAmount > 0.dp) {
                    lens(
                        refractionHeight = spec.refractionHeight.toPx(),
                        refractionAmount = spec.refractionAmount.toPx(),
                        depthEffect = spec.depthEffect,
                        chromaticAberration = spec.chromaticAberration
                    )
                }
            },
            highlight = { cachedHighlight },
            shadow = { cachedShadow },
            onDrawSurface = { drawRect(brush = tintBrush) }
        )
    }
}

/**
 * Tracks double-taps strictly on the currently active bottom tab.
 * Switching from another tab or scrubbing horizontally resets the tracker so a tab-switch tap
 * is never mistaken for the first tap of a double-tap.
 */
internal class ActiveTabDoubleTapTracker(
    private val doubleTapTimeoutMs: Long = 400L
) {
    private var lastTappedActiveIndex: Int = -1
    private var lastTapUptimeMs: Long = 0L

    fun onTap(tappedIndex: Int, activeIndex: Int, uptimeMs: Long): Boolean {
        if (tappedIndex != activeIndex) {
            reset()
            return false
        }
        val elapsed = uptimeMs - lastTapUptimeMs
        if (lastTappedActiveIndex == tappedIndex && elapsed in 0L..doubleTapTimeoutMs) {
            reset()
            return true
        }
        lastTappedActiveIndex = tappedIndex
        lastTapUptimeMs = uptimeMs
        return false
    }

    fun reset() {
        lastTappedActiveIndex = -1
        lastTapUptimeMs = 0L
    }
}

/**
 * Pure floating Liquid Glass bottom tab capsule with a crisp, 1:1 finger-tracking indicator pill.
 * Keeps Kyant0's translucent Liquid Glass outer shell without any water-droplet magnifying lens
 * or scale-up distortion.
 */
@Composable
fun LiquidGlassBottomTabBar(
    tabCount: Int,
    backdrop: LiquidGlassBackdropState?,
    tabPositionProvider: () -> Float,
    onSelectIndex: (Int) -> Unit,
    activeIndex: Int = -1,
    onDoubleTapActiveIndex: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable RowScope.(livePosition: Float) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val density = LocalDensity.current
    val maxIndex = (tabCount - 1).coerceAtLeast(1).toFloat()
    val outerSpec = LiquidGlassDefaults.floatingTabBarSpec(isDark = isDark)

    var barWidthPx by remember { mutableIntStateOf(0) }
    var isDraggingScrub by remember { mutableStateOf(false) }
    var scrubbedPosition by remember { mutableFloatStateOf(0f) }

    val latestActiveIndex by androidx.compose.runtime.rememberUpdatedState(activeIndex)
    val latestOnSelectIndex by androidx.compose.runtime.rememberUpdatedState(onSelectIndex)
    val latestOnDoubleTapActiveIndex by androidx.compose.runtime.rememberUpdatedState(onDoubleTapActiveIndex)
    val doubleTapTracker = remember { ActiveTabDoubleTapTracker(doubleTapTimeoutMs = 400L) }

    val gapPx = with(density) { 4.dp.toPx() }

    val activePillBg = remember(isDark) {
        if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.068f)
    }
    val activePillRim = remember(isDark) {
        if (isDark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.16f)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.88f),
                    Color.White.copy(alpha = 0.24f),
                    Color.White.copy(alpha = 0.68f)
                )
            )
        }
    }

    fun readLivePosition(): Float {
        return if (isDraggingScrub) {
            scrubbedPosition.coerceIn(0f, maxIndex)
        } else {
            tabPositionProvider().coerceIn(0f, maxIndex)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(tabCount, barWidthPx) {
                if (tabCount <= 0) return@pointerInput
                val slopPx = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = barWidthPx.toFloat().coerceAtLeast(1f)
                    val slotW = w / tabCount
                    var movedHorizontally = false
                    var lastX = down.position.x

                    isDraggingScrub = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (movedHorizontally) {
                                doubleTapTracker.reset()
                                val finalIdx = scrubbedPosition.roundToInt().coerceIn(0, tabCount - 1)
                                latestOnSelectIndex(finalIdx)
                            } else {
                                val finalIdx = (lastX / slotW).toInt().coerceIn(0, tabCount - 1)
                                if (doubleTapTracker.onTap(finalIdx, latestActiveIndex, change.uptimeMillis)) {
                                    latestOnDoubleTapActiveIndex(finalIdx)
                                } else {
                                    latestOnSelectIndex(finalIdx)
                                }
                            }
                            break
                        }
                        val dx = abs(change.position.x - down.position.x)
                        lastX = change.position.x
                        if (!movedHorizontally && dx > slopPx * 0.65f) {
                            movedHorizontally = true
                            isDraggingScrub = true
                        }
                        if (movedHorizontally) {
                            change.consume()
                            scrubbedPosition = ((change.position.x - slotW * 0.5f) / (w - slotW).coerceAtLeast(1f) * maxIndex)
                                .coerceIn(0f, maxIndex)
                        }
                    }
                    isDraggingScrub = false
                }
            }
            .liquidGlassSurface(
                backdrop = backdrop,
                spec = outerSpec
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .height(52.dp)
        ) {
            // Smooth 1:1 finger-tracking glass pill (zero scale distortion, zero per-frame recomposition)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .layout { measurable, constraints ->
                        val totalWidth = constraints.maxWidth
                        val gapInt = gapPx.roundToInt()
                        val tabWidthPx = ((totalWidth - gapInt * (tabCount - 1)) / tabCount)
                            .coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = tabWidthPx, maxWidth = tabWidthPx)
                        )
                        layout(totalWidth, placeable.height) {
                            placeable.placeRelativeWithLayer(0, 0) {
                                val stepPx = (totalWidth - tabWidthPx).toFloat() / maxIndex
                                translationX = readLivePosition() * stepPx
                            }
                        }
                    }
                    .clip(CircleShape)
                    .background(activePillBg)
                    .border(1.dp, activePillRim, CircleShape)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                content(readLivePosition())
            }
        }
    }
}
