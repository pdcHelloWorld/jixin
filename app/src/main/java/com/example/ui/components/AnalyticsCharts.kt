package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AnalyticsRankSortMetric
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsSummary
import com.example.model.AnalyticsTimeRange
import com.example.model.AnalyticsTrendGranularity
import com.example.model.AnalyticsTrendMetric
import com.example.model.ProvinceBreakdownItem
import com.example.model.StatusBreakdownItem
import com.example.model.TrendBucket
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Hero KPI summary card: displays order count, total price, and average order price
 * for the selected region & time range, plus a compact Guangdong vs Non-Guangdong or
 * national-share comparison bar.
 */
@Composable
fun AnalyticsKpiHeroCard(
    summary: AnalyticsSummary,
    region: AnalyticsRegionFilter,
    timeRange: AnalyticsTimeRange,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 2.dp,
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .testTag("analytics_kpi_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(extColors.headerStart, extColors.headerMid, extColors.headerEnd),
                        start = Offset(0f, 0f),
                        end = Offset(1000f, 520f)
                    )
                )
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "${region.displayLabel()} · 全状态",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = timeRange.spanDescription,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoCodeFontFamily),
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroMetricCell(
                    label = "订单数量",
                    value = "${summary.orderCount}",
                    unit = "单",
                    modifier = Modifier.weight(0.95f)
                )
                HeroMetricCell(
                    label = "合计总价",
                    value = formatCompactMoney(summary.totalAmount),
                    unit = "",
                    modifier = Modifier.weight(1.25f)
                )
                HeroMetricCell(
                    label = "每单均价",
                    value = TimeFilterUtils.formatMoney(summary.avgPrice),
                    unit = "",
                    modifier = Modifier.weight(1.05f)
                )
            }

            if (summary.nationalOrderCount > 0) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.11f))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    if (region is AnalyticsRegionFilter.All) {
                        val gdRatio = (summary.gdCount.toFloat() / summary.nationalOrderCount.toFloat())
                            .coerceIn(0f, 1f)
                        val gdPct = (gdRatio * 100f).roundToInt()
                        val nonGdPct = (100 - gdPct).coerceAtLeast(0)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "广东和广西 ${summary.gdCount}单 ($gdPct%)",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = Color(0xFF93C5FD)
                                )
                                Text(
                                    text = "非广东和广西 ${summary.nonGdCount}单 ($nonGdPct%)",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = Color(0xFF6EE7B7)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.18f))
                            ) {
                                if (gdRatio > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(gdRatio.coerceAtLeast(0.01f))
                                            .height(6.dp)
                                            .background(Color(0xFF60A5FA))
                                    )
                                }
                                if (gdRatio < 1f) {
                                    Box(
                                        modifier = Modifier
                                            .weight((1f - gdRatio).coerceAtLeast(0.01f))
                                            .height(6.dp)
                                            .background(Color(0xFF34D399))
                                    )
                                }
                            }
                        }
                    } else {
                        val countShare = (summary.orderCount.toFloat() / summary.nationalOrderCount.toFloat() * 100f)
                            .coerceIn(0f, 100f)
                        val amtShare = if (summary.nationalTotalAmount > 0.0) {
                            (summary.totalAmount / summary.nationalTotalAmount * 100.0).coerceIn(0.0, 100.0)
                        } else 0.0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "同期全国占比",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.80f)
                            )
                            Text(
                                text = String.format(
                                    Locale.CHINA,
                                    "单量 %.1f%% · 金额 %.1f%%",
                                    countShare,
                                    amtShare
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = Color(0xFF93C5FD)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricCell(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.76f)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}

/**
 * Interactive combo Bar + Overlaid Smooth Trend Line chart with direct above-bar value labels.
 * Automatically adapts granularity (按小时 / 按日 / 按月) and prevents label collision on dense spans.
 */
@Composable
fun AnalyticsTrendChartCard(
    buckets: List<TrendBucket>,
    granularity: AnalyticsTrendGranularity,
    metric: AnalyticsTrendMetric,
    selectedIndex: Int?,
    onSelectMetric: (AnalyticsTrendMetric) -> Unit,
    onSelectBucket: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnSelectBucket by rememberUpdatedState(onSelectBucket)
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = MaterialTheme.colorScheme.secondary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = extColors.mutedText
    val gridColor = extColors.cardBorder
    val trendLineColor = Color(0xFFF59E0B) // Warm amber gold contrasts cleanly on both blue & emerald bars
    val textMeasurer = rememberTextMeasurer()

    val activeValues = remember(buckets, metric) {
        buckets.map { b ->
            if (metric == AnalyticsTrendMetric.ORDER_COUNT) b.orderCount.toDouble() else b.totalAmount
        }
    }
    val maxVal = remember(activeValues) { (activeValues.maxOrNull() ?: 0.0).coerceAtLeast(1.0) }
    val peakIndex = remember(activeValues) {
        activeValues.indices.maxByOrNull { activeValues[it] }
    }
    val inspectedIndex = selectedIndex?.takeIf { it in buckets.indices } ?: peakIndex
    val inspectedBucket = inspectedIndex?.let { buckets.getOrNull(it) }

    val labelStyle = remember(onSurfaceColor) {
        TextStyle(
            fontFamily = MonoCodeFontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = onSurfaceColor
        )
    }
    val selectedLabelStyle = remember(trendLineColor) {
        TextStyle(
            fontFamily = MonoCodeFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = trendLineColor
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("analytics_trend_chart_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "趋势走势",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = onSurfaceColor
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extColors.routeSurface
                    ) {
                        Text(
                            text = granularity.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                // Dual metric toggle: 按单量 / 按金额
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extColors.routeSurface,
                    border = BorderStroke(0.5.dp, extColors.cardBorder)
                ) {
                    Row(modifier = Modifier.padding(2.dp)) {
                        AnalyticsTrendMetric.entries.forEach { item ->
                            val selected = item == metric
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) primaryColor else Color.Transparent)
                                    .clickable { onSelectMetric(item) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("analytics_metric_${item.name.lowercase(Locale.ROOT)}")
                            ) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (inspectedBucket != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.routeSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = (if (selectedIndex == null) "峰值 " else "") + inspectedBucket.fullLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = onSurfaceColor
                        )
                        Text(
                            text = "${inspectedBucket.orderCount}单 · ${TimeFilterUtils.formatMoney(inspectedBucket.totalAmount)} · 均${TimeFilterUtils.formatMoney(inspectedBucket.avgPrice)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = primaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (buckets.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                ) {
                    Text(
                        text = "当前范围内暂无趋势数据",
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor
                    )
                }
            } else {
                // Legend & peak reference row
                val barColor = if (metric == AnalyticsTrendMetric.ORDER_COUNT) primaryColor else accentColor
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 10.dp, height = 6.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(barColor.copy(alpha = 0.72f))
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (metric == AnalyticsTrendMetric.ORDER_COUNT) "单量柱" else "金额柱",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = mutedColor
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 12.dp, height = 2.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(trendLineColor)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "走势折线",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = mutedColor
                        )
                    }
                    Text(
                        text = "点按柱状查明细",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = mutedColor
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(buckets) {
                                detectTapGestures { offset ->
                                    if (buckets.isEmpty() || size.width <= 0) return@detectTapGestures
                                    val slotWidth = size.width.toFloat() / buckets.size.toFloat()
                                    val idx = (offset.x / slotWidth).toInt().coerceIn(0, buckets.lastIndex)
                                    latestOnSelectBucket(idx)
                                }
                            }
                    ) {
                        val chartTop = 26.dp.toPx() // Generous headroom for above-bar value labels
                        val chartBottom = size.height - 8.dp.toPx()
                        val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

                        // Horizontal dashed grid lines (0%, 50%, 100%)
                        listOf(0f, 0.5f, 1f).forEach { frac ->
                            val y = chartBottom - chartHeight * frac
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (frac == 0f) null else dashEffect
                            )
                        }

                        val count = buckets.size
                        val slotWidth = size.width / count.toFloat()
                        val barWidth = (slotWidth * 0.54f).coerceIn(4.dp.toPx(), 28.dp.toPx())
                        val barCorner = (barWidth / 3.2f).coerceAtMost(6.dp.toPx())

                        // Compute bar top-center coordinates for both bars & overlaid trend line
                        val nodePoints = ArrayList<Offset>(count)

                        for (i in 0 until count) {
                            val value = activeValues[i]
                            val ratio = (value / maxVal).toFloat().coerceIn(0f, 1f)
                            val barHeight = if (value > 0.0) {
                                (chartHeight * ratio).coerceAtLeast(3.dp.toPx())
                            } else {
                                0f
                            }
                            val centerX = slotWidth * (i + 0.5f)
                            val topY = chartBottom - barHeight
                            nodePoints.add(Offset(centerX, topY))

                            val isSelected = i == inspectedIndex
                            if (isSelected) {
                                drawRect(
                                    color = barColor.copy(alpha = 0.08f),
                                    topLeft = Offset(slotWidth * i, chartTop - 4.dp.toPx()),
                                    size = Size(slotWidth, chartHeight + 4.dp.toPx())
                                )
                            }

                            if (barHeight > 0f) {
                                val barBrush = Brush.verticalGradient(
                                    colors = if (isSelected) {
                                        listOf(barColor, barColor.copy(alpha = 0.65f))
                                    } else {
                                        listOf(barColor.copy(alpha = 0.62f), barColor.copy(alpha = 0.28f))
                                    },
                                    startY = topY,
                                    endY = chartBottom
                                )
                                drawRoundRect(
                                    brush = barBrush,
                                    topLeft = Offset(centerX - barWidth / 2f, topY),
                                    size = Size(barWidth, barHeight),
                                    cornerRadius = CornerRadius(barCorner, barCorner)
                                )
                            }
                        }

                        // Overlaid Smooth Cubic Bezier Trend Line
                        if (nodePoints.size >= 2) {
                            val linePath = Path().apply {
                                moveTo(nodePoints[0].x, nodePoints[0].y)
                                for (i in 1 until nodePoints.size) {
                                    val prev = nodePoints[i - 1]
                                    val cur = nodePoints[i]
                                    val midX = (prev.x + cur.x) / 2f
                                    cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
                                }
                            }
                            drawPath(
                                path = linePath,
                                color = trendLineColor,
                                style = Stroke(
                                    width = 2.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        // Draw nodes on the trend line (compact for dense spans, bold ring on inspected node)
                        val showAllDots = count <= 16
                        val dotRadius = if (count <= 12) 3.4.dp.toPx() else 2.2.dp.toPx()
                        for (i in 0 until count) {
                            val pt = nodePoints[i]
                            val isSelected = i == inspectedIndex
                            if (isSelected) {
                                drawCircle(
                                    color = trendLineColor.copy(alpha = 0.25f),
                                    radius = 7.5.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = surfaceColor,
                                    radius = 4.6.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = trendLineColor,
                                    radius = 4.6.dp.toPx(),
                                    center = pt,
                                    style = Stroke(width = 2.2.dp.toPx())
                                )
                            } else if (showAllDots && activeValues[i] > 0.0) {
                                drawCircle(
                                    color = surfaceColor,
                                    radius = dotRadius,
                                    center = pt
                                )
                                drawCircle(
                                    color = trendLineColor,
                                    radius = dotRadius,
                                    center = pt,
                                    style = Stroke(width = 1.6.dp.toPx())
                                )
                            }
                        }

                        // Draw value labels directly above each bar with collision guard
                        val minGapPx = 3.dp.toPx()
                        val labelMarginAboveDot = 7.dp.toPx()
                        val compactDigits = count > 8

                        // Pre-reserve inspected label X-span so it is always rendered cleanly
                        var inspectedRectLeft = Float.POSITIVE_INFINITY
                        var inspectedRectRight = Float.NEGATIVE_INFINITY
                        if (inspectedIndex != null && inspectedIndex in 0 until count && activeValues[inspectedIndex] > 0.0) {
                            val text = formatBarTopLabel(activeValues[inspectedIndex], metric, compact = compactDigits)
                            val layout = textMeasurer.measure(text, style = selectedLabelStyle)
                            val pt = nodePoints[inspectedIndex]
                            val drawX = (pt.x - layout.size.width / 2f)
                                .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
                            val drawY = (pt.y - layout.size.height - labelMarginAboveDot - 2.dp.toPx())
                                .coerceAtLeast(0f)
                            inspectedRectLeft = drawX - minGapPx
                            inspectedRectRight = drawX + layout.size.width + minGapPx
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(drawX, drawY)
                            )
                        }

                        var lastDrawnRight = Float.NEGATIVE_INFINITY
                        for (i in 0 until count) {
                            if (i == inspectedIndex) continue
                            val v = activeValues[i]
                            if (v <= 0.0) continue
                            val text = formatBarTopLabel(v, metric, compact = compactDigits)
                            val layout = textMeasurer.measure(text, style = labelStyle)
                            val pt = nodePoints[i]
                            val drawX = (pt.x - layout.size.width / 2f)
                                .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
                            val rightX = drawX + layout.size.width

                            // Skip only if colliding horizontally with previous drawn label or inspected label
                            if (drawX < lastDrawnRight + minGapPx) continue
                            if (rightX > inspectedRectLeft && drawX < inspectedRectRight) continue

                            val drawY = (pt.y - layout.size.height - labelMarginAboveDot)
                                .coerceAtLeast(0f)
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(drawX, drawY)
                            )
                            lastDrawnRight = rightX
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Cleanly spaced X-axis labels (all labels if <=7, otherwise max 6 evenly spaced)
                val labelIndices = remember(buckets.size) {
                    when {
                        buckets.isEmpty() -> emptyList()
                        buckets.size <= 7 -> buckets.indices.toList()
                        else -> {
                            val step = ceil((buckets.size - 1).toDouble() / 5.0).toInt().coerceAtLeast(1)
                            val list = mutableListOf<Int>()
                            var idx = 0
                            while (idx < buckets.lastIndex) {
                                list.add(idx)
                                idx += step
                            }
                            if (list.lastOrNull() != buckets.lastIndex) {
                                list.add(buckets.lastIndex)
                            }
                            list
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    labelIndices.forEach { idx ->
                        Text(
                            text = buckets[idx].axisLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontSize = 10.sp
                            ),
                            color = if (idx == inspectedIndex) primaryColor else mutedColor
                        )
                    }
                }
            }
        }
    }
}

private fun formatBarTopLabel(value: Double, metric: AnalyticsTrendMetric, compact: Boolean): String {
    return when (metric) {
        AnalyticsTrendMetric.ORDER_COUNT -> {
            val n = value.roundToInt()
            if (n >= 10_000) String.format(Locale.CHINA, "%.1fw", n / 10_000.0) else "$n"
        }
        AnalyticsTrendMetric.TOTAL_AMOUNT -> {
            when {
                value >= 10_000.0 -> String.format(Locale.CHINA, "¥%.1f万", value / 10_000.0)
                compact && value >= 1_000.0 -> String.format(Locale.CHINA, "¥%.1fk", value / 1_000.0)
                else -> "¥${value.roundToInt()}"
            }
        }
    }
}

/**
 * Donut Ring Chart + structured breakdown of ALL order statuses in the selected range.
 */
@Composable
fun AnalyticsStatusDonutCard(
    items: List<StatusBreakdownItem>,
    totalOrderCount: Int,
    selectedStatusName: String?,
    onSelectStatus: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val palette = rememberStatusPalette()
    val focusedItem = items.firstOrNull { it.statusName == selectedStatusName }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("analytics_status_donut_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "全状态分布",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "共 ${items.size} 种状态",
                    style = MaterialTheme.typography.labelSmall,
                    color = extColors.mutedText
                )
            }

            if (items.isEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "当前筛选范围内无订单",
                    style = MaterialTheme.typography.bodySmall,
                    color = extColors.mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(126.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 18.dp.toPx()
                            val diameter = size.minDimension - strokeWidth
                            val topLeft = Offset(
                                (size.width - diameter) / 2f,
                                (size.height - diameter) / 2f
                            )
                            val arcSize = Size(diameter, diameter)

                            drawArc(
                                color = extColors.routeSurface,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth)
                            )

                            var startAngle = -90f
                            val gap = if (items.size > 1) 2.2f else 0f
                            items.forEachIndexed { index, item ->
                                val sweep = (item.shareFraction * 360f - gap).coerceAtLeast(1.5f)
                                val baseColor = statusColorFor(item.statusName, index, palette)
                                val alpha = if (selectedStatusName == null || selectedStatusName == item.statusName) 1f else 0.25f
                                drawArc(
                                    color = baseColor.copy(alpha = alpha),
                                    startAngle = startAngle,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(
                                        width = if (selectedStatusName == item.statusName) strokeWidth + 3.dp.toPx() else strokeWidth,
                                        cap = StrokeCap.Butt
                                    )
                                )
                                startAngle += item.shareFraction * 360f
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = focusedItem?.statusName ?: "全部状态",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${focusedItem?.orderCount ?: totalOrderCount}单",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (focusedItem != null) {
                                Text(
                                    text = "${(focusedItem.shareFraction * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items.take(4).forEachIndexed { idx, item ->
                            val color = statusColorFor(item.statusName, idx, palette)
                            val pct = String.format(Locale.CHINA, "%.1f%%", item.shareFraction * 100f)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectStatus(item.statusName) }
                                    .padding(vertical = 3.dp, horizontal = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = item.statusName,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selectedStatusName == item.statusName) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${item.orderCount}单 ($pct)",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = extColors.cardBorder, thickness = 0.7.dp)
                Spacer(modifier = Modifier.height(8.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.forEachIndexed { idx, item ->
                        val color = statusColorFor(item.statusName, idx, palette)
                        val isSelected = selectedStatusName == item.statusName
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) color.copy(alpha = 0.11f) else extColors.routeSurface,
                            border = if (isSelected) BorderStroke(1.dp, color.copy(alpha = 0.45f)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectStatus(item.statusName) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.statusName,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.CHINA,
                                            "%d 单 · 占 %.1f%%",
                                            item.orderCount,
                                            item.shareFraction * 100f
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = extColors.mutedText
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = TimeFilterUtils.formatMoney(item.totalAmount),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "均价 ${TimeFilterUtils.formatMoney(item.avgPrice)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = extColors.mutedText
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

/**
 * Horizontal ranked bar chart of provinces supporting 3-way sorting (订单数 / 合计总价 / 均价).
 * Tapping any province drills down into that province for immediate comparison.
 */
@Composable
fun AnalyticsProvinceRankCard(
    items: List<ProvinceBreakdownItem>,
    region: AnalyticsRegionFilter,
    sortMetric: AnalyticsRankSortMetric,
    onSelectSortMetric: (AnalyticsRankSortMetric) -> Unit,
    onDrillDownProvince: (String) -> Unit,
    onResetRegionToAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    var expanded by remember(region, items.size) { mutableStateOf(false) }

    val displayItems = if (expanded) items else items.take(8)
    val topMetricValue = remember(items, sortMetric) {
        items.maxOfOrNull { item ->
            when (sortMetric) {
                AnalyticsRankSortMetric.ORDER_COUNT -> item.orderCount.toDouble()
                AnalyticsRankSortMetric.TOTAL_AMOUNT -> item.totalAmount
                AnalyticsRankSortMetric.AVG_PRICE -> item.avgPrice
            }
        }?.coerceAtLeast(1.0) ?: 1.0
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("analytics_province_rank_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "省份排行对比",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (region is AnalyticsRegionFilter.All) {
                            "共覆盖 ${items.size} 个省级地区 · 点击省份可下钻对比"
                        } else {
                            "当前筛选：${region.displayLabel()} · 点击省份可切换对比"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = extColors.mutedText
                    )
                }

                if (region !is AnalyticsRegionFilter.All) {
                    TextButton(
                        onClick = onResetRegionToAll,
                        modifier = Modifier.testTag("analytics_reset_region_button")
                    ) {
                        Text(text = "查看全国", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3-way sort selector: 订单数 / 合计总价 / 均价
            RankSortMetricToggleBar(
                selected = sortMetric,
                onSelect = onSelectSortMetric,
                testTagPrefix = "province_sort"
            )

            if (items.isEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "当前筛选范围内无省份数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = extColors.mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    displayItems.forEachIndexed { idx, item ->
                        val rawVal = when (sortMetric) {
                            AnalyticsRankSortMetric.ORDER_COUNT -> item.orderCount.toDouble()
                            AnalyticsRankSortMetric.TOTAL_AMOUNT -> item.totalAmount
                            AnalyticsRankSortMetric.AVG_PRICE -> item.avgPrice
                        }
                        val ratio = (rawVal / topMetricValue).toFloat().coerceIn(0.04f, 1f)
                        val barColor = if (item.provinceName == "广东省" || item.provinceName == "广西壮族自治区") primaryColor else secondaryColor

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDrillDownProvince(item.provinceName) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("analytics_province_row_${item.shortName}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoCodeFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (idx < 3) primaryColor else extColors.mutedText,
                                    modifier = Modifier.width(22.dp)
                                )
                                Text(
                                    text = item.shortName,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(64.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${item.orderCount}单",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (sortMetric == AnalyticsRankSortMetric.ORDER_COUNT) FontWeight.Bold else FontWeight.Medium,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (sortMetric == AnalyticsRankSortMetric.ORDER_COUNT) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = TimeFilterUtils.formatMoney(item.totalAmount),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (sortMetric == AnalyticsRankSortMetric.TOTAL_AMOUNT) FontWeight.Bold else FontWeight.Normal,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (sortMetric == AnalyticsRankSortMetric.TOTAL_AMOUNT) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = " · 均${TimeFilterUtils.formatMoney(item.avgPrice)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (sortMetric == AnalyticsRankSortMetric.AVG_PRICE) FontWeight.Bold else FontWeight.Normal,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (sortMetric == AnalyticsRankSortMetric.AVG_PRICE) primaryColor else extColors.mutedText,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(extColors.routeSurface)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratio)
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(barColor.copy(alpha = if (idx < 3) 0.92f else 0.62f))
                                )
                            }
                        }
                    }
                }

                if (items.size > 8) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("analytics_toggle_expand_provinces")
                    ) {
                        Text(
                            text = if (expanded) "收起省份列表" else "展开全部 ${items.size} 个省份",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RankSortMetricToggleBar(
    selected: AnalyticsRankSortMetric,
    onSelect: (AnalyticsRankSortMetric) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = extColors.routeSurface,
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnalyticsRankSortMetric.entries.forEach { metric ->
                val isSelected = metric == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) primaryColor else Color.Transparent)
                        .clickable { onSelect(metric) }
                        .padding(vertical = 6.dp)
                        .testTag("${testTagPrefix}_${metric.name.lowercase(Locale.ROOT)}")
                ) {
                    Text(
                        text = "按${metric.label}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberStatusPalette(): List<Color> {
    val ext = LocalYouxinColors.current
    val primary = MaterialTheme.colorScheme.primary
    return remember(ext, primary) {
        listOf(
            ext.shippedDot,
            ext.pendingDot,
            ext.preparingDot,
            primary,
            Color(0xFF8B5CF6),
            Color(0xFFEC4899),
            Color(0xFF14B8A6),
            Color(0xFF64748B)
        )
    }
}

private fun statusColorFor(statusName: String, fallbackIndex: Int, palette: List<Color>): Color {
    return when {
        statusName.contains("已发货") || statusName.contains("已完成") || statusName.contains("已签收") -> palette[0]
        statusName.contains("待发货") -> palette[1]
        statusName.contains("准备中") || statusName.contains("打印") -> palette[2]
        statusName.contains("待付款") || statusName.contains("待支付") -> palette[4]
        statusName.contains("取消") || statusName.contains("退款") || statusName.contains("关闭") -> palette[5]
        else -> palette[fallbackIndex % palette.size]
    }
}

private fun formatCompactMoney(amount: Double): String {
    return if (amount >= 100_000.0) {
        String.format(Locale.CHINA, "¥%.2f万", amount / 10_000.0)
    } else {
        TimeFilterUtils.formatMoney(amount)
    }
}
