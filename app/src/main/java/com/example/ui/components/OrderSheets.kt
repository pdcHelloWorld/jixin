package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AuthStatus
import com.example.model.InlineTrackingState
import com.example.model.LogisticsState
import com.example.model.OrderItem
import com.example.model.TimeFilterState
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import com.example.viewmodel.TimeFilterUtils
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogisticsBottomSheet(
    state: LogisticsState,
    inlineTrackingState: InlineTrackingState,
    onCopyTracking: (String) -> Unit,
    onSilentQueryTracking: (trackingNo: String, forceRefresh: Boolean) -> Unit,
    onOpenTrackingPage: (String) -> Unit,
    onRetry: (OrderItem) -> Unit,
    onDismiss: () -> Unit
) {
    if (state is LogisticsState.Idle) return

    val order = when (state) {
        is LogisticsState.Loading -> state.order
        is LogisticsState.Success -> state.order
        is LogisticsState.Error -> state.order
        LogisticsState.Idle -> return
    }

    val extColors = LocalYouxinColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()
    var copiedNotice by remember(order.id) { mutableStateOf<String?>(null) }
    var selectedTrackingNo by remember(order.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice != null) {
            delay(2000L)
            copiedNotice = null
        }
    }

    fun triggerCopy(value: String) {
        onCopyTracking(value)
        copiedNotice = "已复制物流号"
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
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.LocalShipping,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_logistics_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = order.senderName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = extColors.mutedText,
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(12.dp)
                        )
                        Text(
                            text = order.receiverName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = TimeFilterUtils.formatMoney(order.price),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    color = extColors.priceAccent
                )
            }

            AnimatedVisibility(
                visible = copiedNotice != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.shippedBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = extColors.shippedText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = copiedNotice.orEmpty(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = extColors.shippedText
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (state) {
                is LogisticsState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.label_logistics_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is LogisticsState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = AppIcons.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { onRetry(order) },
                                modifier = Modifier.testTag("retry_logistics_button")
                            ) {
                                Text(text = stringResource(R.string.action_retry))
                            }
                        }
                    }
                }

                is LogisticsState.Success -> {
                    if (state.numbers.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = extColors.routeSurface,
                            border = BorderStroke(1.dp, extColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = if (state.rawNote.isNotBlank()) {
                                        "物流备注：${state.rawNote}"
                                    } else {
                                        stringResource(R.string.label_logistics_empty)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        val activeTrackingNo = selectedTrackingNo
                            ?.takeIf { it in state.numbers }
                            ?: state.numbers.first()
                        val isSilentLoading = inlineTrackingState is InlineTrackingState.Loading

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            state.numbers.forEach { trackingNo ->
                                TrackingNumberCard(
                                    trackingNo = trackingNo,
                                    showQuickQuery = state.numbers.size > 1,
                                    onCopy = { triggerCopy(trackingNo) },
                                    onQuery = {
                                        selectedTrackingNo = trackingNo
                                        onSilentQueryTracking(trackingNo, false)
                                    }
                                )
                            }
                        }

                        if (inlineTrackingState !is InlineTrackingState.Idle) {
                            Spacer(modifier = Modifier.height(14.dp))
                            InlineTrackingTimelineCard(
                                state = inlineTrackingState,
                                onRetrySilentQuery = { no ->
                                    selectedTrackingNo = no
                                    onSilentQueryTracking(no, true)
                                },
                                onOpenManualPage = onOpenTrackingPage
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Primary Action: True Silent One-Tap Query (China Post + auto phone tail 3796)
                        Button(
                            onClick = {
                                val forceRefresh = inlineTrackingState is InlineTrackingState.Success &&
                                    inlineTrackingState.result.trackingNumber == activeTrackingNo
                                onSilentQueryTracking(activeTrackingNo, forceRefresh)
                            },
                            enabled = !isSilentLoading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("query_logistics_primary_button")
                        ) {
                            if (isSilentLoading) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "正在后台查询实时进度…",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            } else {
                                Icon(
                                    imageVector = AppIcons.TravelExplore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = stringResource(R.string.action_query_logistics),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Secondary Row: Copy Tracking Number + Jump to China Post Page (original behavior without tail autofill)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { triggerCopy(state.numbers.joinToString("\n")) },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, extColors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("copy_logistics_primary_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (state.numbers.size > 1) {
                                        stringResource(R.string.action_copy_all_logistics)
                                    } else {
                                        stringResource(R.string.action_copy_logistics)
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { onOpenTrackingPage(activeTrackingNo) },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, extColors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_tracking_page_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.action_open_tracking_page),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                LogisticsState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun TrackingNumberCard(
    trackingNo: String,
    showQuickQuery: Boolean,
    onCopy: () -> Unit,
    onQuery: () -> Unit
) {
    val extColors = LocalYouxinColors.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = extColors.routeSurface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = trackingNo,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoCodeFontFamily,
                    fontSize = 19.sp,
                    letterSpacing = 0.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (showQuickQuery) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onQuery)
                        .testTag("query_tracking_pill_$trackingNo"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.action_query_logistics_short),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag("copy_tracking_icon_$trackingNo")
            ) {
                Icon(
                    imageVector = AppIcons.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy_logistics),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomTimeRangeSheet(
    currentFilter: TimeFilterState,
    onApply: (startMs: Long?, endMs: Long?) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val now = remember { System.currentTimeMillis() }

    var startDateMs by remember(currentFilter) {
        mutableStateOf(currentFilter.customStartMs ?: TimeFilterUtils.startOfDayMs(now))
    }
    var startHour by remember(currentFilter) {
        mutableIntStateOf(TimeFilterUtils.extractHourOfDay(currentFilter.customStartMs, defaultHour = 0))
    }
    var endDateMs by remember(currentFilter) {
        mutableStateOf(currentFilter.customEndMs ?: now)
    }
    var endHour by remember(currentFilter) {
        mutableIntStateOf(TimeFilterUtils.extractHourOfDay(currentFilter.customEndMs, defaultHour = 23))
    }

    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    if (pickingStartDate || pickingEndDate) {
        val initialSelected = if (pickingStartDate) startDateMs else endDateMs
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialSelected)
        DatePickerDialog(
            onDismissRequest = {
                pickingStartDate = false
                pickingEndDate = false
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { chosen ->
                            if (pickingStartDate) {
                                startDateMs = TimeFilterUtils.combineDateAndHour(chosen, startHour)
                            } else {
                                endDateMs = TimeFilterUtils.combineDateAndHour(chosen, endHour)
                            }
                        }
                        pickingStartDate = false
                        pickingEndDate = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pickingStartDate = false
                        pickingEndDate = false
                    }
                ) {
                    Text("取消")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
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
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.label_custom_time_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "按小时精准筛选下单时间，结束小时包含整小时（至 :59）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            TimePointSelector(
                label = stringResource(R.string.label_start_time),
                dateText = dateFormatter.format(Date(startDateMs)),
                selectedHour = startHour,
                onDateClick = { pickingStartDate = true },
                onHourSelect = { hour ->
                    startHour = hour
                    startDateMs = updateLocalHour(startDateMs, hour)
                },
                testTagPrefix = "start"
            )

            Spacer(modifier = Modifier.height(16.dp))

            TimePointSelector(
                label = stringResource(R.string.label_end_time),
                dateText = dateFormatter.format(Date(endDateMs)),
                selectedHour = endHour,
                onDateClick = { pickingEndDate = true },
                onHourSelect = { hour ->
                    endHour = hour
                    endDateMs = updateLocalHour(endDateMs, hour)
                },
                testTagPrefix = "end"
            )

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, extColors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("custom_time_reset_button")
                ) {
                    Text(text = stringResource(R.string.action_reset_time))
                }
                Button(
                    onClick = {
                        val startFinal = updateLocalHour(startDateMs, startHour)
                        val endFinal = updateLocalHour(endDateMs, endHour)
                        onApply(startFinal, endFinal)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("custom_time_apply_button")
                ) {
                    Text(text = stringResource(R.string.action_apply_filter))
                }
            }
        }
    }
}

private fun updateLocalHour(baseMs: Long, hour: Int): Long {
    val cal = java.util.Calendar.getInstance().apply {
        timeInMillis = baseMs
        set(java.util.Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

@Composable
private fun TimePointSelector(
    label: String,
    dateText: String,
    selectedHour: Int,
    onDateClick: () -> Unit,
    onHourSelect: (Int) -> Unit,
    testTagPrefix: String
) {
    val extColors = LocalYouxinColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onDateClick)
                    .testTag("${testTagPrefix}_date_picker_button"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extColors.routeSurface,
                    border = BorderStroke(1.dp, extColors.cardBorder)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$dateText ${String.format(Locale.CHINA, "%02d:00", selectedHour)}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoCodeFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items((0..23).toList(), key = { it }) { hour ->
                val active = hour == selectedHour
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onHourSelect(hour) },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primary else extColors.routeSurface,
                        border = BorderStroke(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary else extColors.cardBorder
                        )
                    ) {
                        Text(
                            text = String.format(Locale.CHINA, "%02d时", hour),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSettingsSheet(
    account: String,
    password: String,
    authStatus: AuthStatus,
    onSaveAndRelogin: (account: String, password: String) -> Unit,
    onOpenWebLogin: () -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var accountDraft by remember(account) { mutableStateOf(account) }
    var passwordDraft by remember(password) { mutableStateOf(password) }
    var showPassword by remember { mutableStateOf(false) }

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
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.label_account_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val (badgeBg, badgeText, statusLabel) = when (authStatus) {
                    AuthStatus.AUTHENTICATED -> Triple(
                        extColors.shippedBg,
                        extColors.shippedText,
                        stringResource(R.string.label_session_active)
                    )
                    AuthStatus.LOGGING_IN, AuthStatus.CHECKING -> Triple(
                        extColors.pendingBg,
                        extColors.pendingText,
                        stringResource(R.string.label_session_connecting)
                    )
                    AuthStatus.NEEDS_MANUAL_LOGIN -> Triple(
                        MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        MaterialTheme.colorScheme.error,
                        stringResource(R.string.label_session_needs_login)
                    )
                }
                Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = badgeText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "已接入后台：yzwadmin.youjixin.asia",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoCodeFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = accountDraft,
                onValueChange = { accountDraft = it },
                label = { Text(stringResource(R.string.label_account_input)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account_username_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = passwordDraft,
                onValueChange = { passwordDraft = it },
                label = { Text(stringResource(R.string.label_password_input)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) AppIcons.VisibilityOff else AppIcons.Visibility,
                            contentDescription = if (showPassword) "隐藏密码" else "显示密码"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account_password_input")
            )

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = { onSaveAndRelogin(accountDraft, passwordDraft) },
                enabled = accountDraft.isNotBlank() && passwordDraft.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_and_relogin_button")
            ) {
                Text(text = stringResource(R.string.action_save_and_login))
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onOpenWebLogin,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, extColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_web_login_button")
            ) {
                Icon(
                    imageVector = AppIcons.Language,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.action_web_login))
            }
        }
    }
}
