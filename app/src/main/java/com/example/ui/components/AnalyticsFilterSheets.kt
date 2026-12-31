package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AnalyticsRegionFilter
import com.example.model.ChinaProvinces
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily

/**
 * Multi-select Chinese province picker sheet for Data Analytics.
 * Displays live order counts from the selected time period so active provinces are easy to spot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvincePickerBottomSheet(
    currentRegion: AnalyticsRegionFilter,
    provinceCountsInPeriod: Map<String, Int>,
    onApplyProvinces: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var searchQuery by remember { mutableStateOf("") }
    var selectedSet by remember(currentRegion) {
        mutableStateOf(
            when (currentRegion) {
                is AnalyticsRegionFilter.SpecificProvinces -> currentRegion.provinces
                AnalyticsRegionFilter.Guangdong -> setOf(ChinaProvinces.GUANGDONG, ChinaProvinces.GUANGXI)
                else -> emptySet()
            }
        )
    }

    // Sort: provinces with orders in the current period first (desc by count), then remaining standard provinces
    val orderedProvinces = remember(provinceCountsInPeriod, searchQuery) {
        val extras = provinceCountsInPeriod.keys.filter { it !in ChinaProvinces.ALL_PROVINCES }
        val combined = ChinaProvinces.ALL_PROVINCES + extras
        val q = searchQuery.trim()
        val filtered = if (q.isEmpty()) {
            combined
        } else {
            combined.filter { prov ->
                prov.contains(q, ignoreCase = true) ||
                    ChinaProvinces.shortName(prov).contains(q, ignoreCase = true)
            }
        }
        filtered.sortedWith(
            compareByDescending<String> { provinceCountsInPeriod[it] ?: 0 }
                .thenBy { ChinaProvinces.ALL_PROVINCES.indexOf(it).let { i -> if (i < 0) 999 else i } }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "选择指定省份",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "支持单选或多选对比，括号内为当前时段订单数",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedSet.isNotEmpty()) {
                    TextButton(
                        onClick = { selectedSet = emptySet() },
                        modifier = Modifier.testTag("province_picker_clear_button")
                    ) {
                        Text(text = "清空(${selectedSet.size})")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("搜索省份名称（如 浙江、江苏、北京）") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空搜索",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("province_picker_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 98.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 320.dp)
            ) {
                items(orderedProvinces, key = { it }) { province ->
                    val isSelected = province in selectedSet
                    val count = provinceCountsInPeriod[province] ?: 0
                    val short = ChinaProvinces.shortName(province)

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                selectedSet = if (isSelected) {
                                    selectedSet - province
                                } else {
                                    selectedSet + province
                                }
                            }
                            .testTag("province_chip_$short")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else if (count > 0) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                extColors.routeSurface
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else extColors.cardBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 9.dp)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                }
                                Text(
                                    text = short,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected || count > 0) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (count > 0) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "($count)",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MonoCodeFontFamily
                                        ),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, extColors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("province_picker_cancel_button")
                ) {
                    Text(text = "取消")
                }
                Button(
                    onClick = { onApplyProvinces(selectedSet) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(48.dp)
                        .testTag("province_picker_apply_button")
                ) {
                    Text(
                        text = if (selectedSet.isEmpty()) {
                            "查看全部地区"
                        } else {
                            "统计已选 ${selectedSet.size} 省"
                        }
                    )
                }
            }
        }
    }
}
