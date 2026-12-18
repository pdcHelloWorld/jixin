package com.example.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AnalyticsPartyRole
import com.example.model.AnalyticsRankSortMetric
import com.example.model.PartyRankingItem
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils
import java.util.Locale

/**
 * Top 30 Sender / Receiver ranking card grouped by (Name + Order Province).
 * Supports switching role (寄件人 / 收件人) and sorting by 订单数 / 合计总价 / 均价.
 */
@Composable
fun AnalyticsPartyRankCard(
    items: List<PartyRankingItem>,
    totalDistinctCount: Int,
    role: AnalyticsPartyRole,
    sortMetric: AnalyticsRankSortMetric,
    onSelectRole: (AnalyticsPartyRole) -> Unit,
    onSelectSortMetric: (AnalyticsRankSortMetric) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = if (role == AnalyticsPartyRole.SENDER) primaryColor else MaterialTheme.colorScheme.secondary
    var expanded by remember(role, sortMetric, items.size) { mutableStateOf(false) }

    val displayItems = if (expanded) items else items.take(10)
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
            .testTag("analytics_party_rank_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${role.label}排行",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accentColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Top 30",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "同姓名+同归属省合并统计 · 共 $totalDistinctCount 组",
                        style = MaterialTheme.typography.labelSmall,
                        color = extColors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Role toggle: 寄件人 / 收件人
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extColors.routeSurface,
                    border = BorderStroke(0.5.dp, extColors.cardBorder)
                ) {
                    Row(modifier = Modifier.padding(2.dp)) {
                        AnalyticsPartyRole.entries.forEach { item ->
                            val selected = item == role
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) accentColor else Color.Transparent)
                                    .clickable { onSelectRole(item) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("analytics_party_role_${item.name.lowercase(Locale.ROOT)}")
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

            Spacer(modifier = Modifier.height(10.dp))

            // 3-way sort selector: 按订单数 / 按合计总价 / 按均价
            RankSortMetricToggleBar(
                selected = sortMetric,
                onSelect = onSelectSortMetric,
                testTagPrefix = "party_sort"
            )

            if (items.isEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "当前筛选范围内无${role.label}排行数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = extColors.mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    displayItems.forEachIndexed { idx, item ->
                        val rawVal = when (sortMetric) {
                            AnalyticsRankSortMetric.ORDER_COUNT -> item.orderCount.toDouble()
                            AnalyticsRankSortMetric.TOTAL_AMOUNT -> item.totalAmount
                            AnalyticsRankSortMetric.AVG_PRICE -> item.avgPrice
                        }
                        val ratio = (rawVal / topMetricValue).toFloat().coerceIn(0.04f, 1f)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (idx < 3) extColors.routeSurface.copy(alpha = 0.7f) else Color.Transparent)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RankMedalBadge(rank = idx + 1, accentColor = accentColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = accentColor.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = item.provinceShortName,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = accentColor,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "${item.orderCount}单",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (sortMetric == AnalyticsRankSortMetric.ORDER_COUNT) FontWeight.Bold else FontWeight.Medium,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (sortMetric == AnalyticsRankSortMetric.ORDER_COUNT) accentColor else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 30.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(extColors.routeSurface)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentColor.copy(alpha = if (idx < 3) 0.90f else 0.56f))
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = TimeFilterUtils.formatMoney(item.totalAmount),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (sortMetric == AnalyticsRankSortMetric.TOTAL_AMOUNT) FontWeight.Bold else FontWeight.Normal,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (sortMetric == AnalyticsRankSortMetric.TOTAL_AMOUNT) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = " · 均${TimeFilterUtils.formatMoney(item.avgPrice)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (sortMetric == AnalyticsRankSortMetric.AVG_PRICE) FontWeight.Bold else FontWeight.Normal,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (sortMetric == AnalyticsRankSortMetric.AVG_PRICE) accentColor else extColors.mutedText
                                )
                            }
                        }
                    }
                }

                if (items.size > 10) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("analytics_toggle_expand_party_rank")
                    ) {
                        Text(
                            text = if (expanded) "收起至 Top 10" else "展开全部 Top ${items.size}",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RankMedalBadge(rank: Int, accentColor: Color) {
    val extColors = LocalYouxinColors.current
    val (bg, fg) = when (rank) {
        1 -> Color(0xFFF59E0B).copy(alpha = 0.22f) to Color(0xFFF59E0B)
        2 -> Color(0xFF94A3B8).copy(alpha = 0.22f) to Color(0xFF94A3B8)
        3 -> Color(0xFFCD7F32).copy(alpha = 0.22f) to Color(0xFFCD7F32)
        else -> Color.Transparent to extColors.mutedText
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(bg)
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoCodeFontFamily,
                fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp
            ),
            color = if (rank <= 3) fg else accentColor.copy(alpha = 0.72f)
        )
    }
}
