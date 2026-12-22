package com.example.viewmodel

import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.util.BeijingTime
import java.util.Locale

object TimeFilterUtils {

    private const val HOUR_MS = BeijingTime.HOUR_MS

    fun applyTimeFilter(
        orders: List<OrderItem>,
        filter: TimeFilterState,
        nowMs: Long = System.currentTimeMillis()
    ): List<OrderItem> {
        if (filter.preset == TimePreset.ALL) return orders

        val (startMs, endMs) = resolveBounds(filter, nowMs)
        return orders.filter { order ->
            val created = order.createTimeMs ?: return@filter false
            val afterStart = startMs == null || created >= startMs
            val beforeEnd = endMs == null || created <= endMs
            afterStart && beforeEnd
        }
    }

    fun resolveBounds(
        filter: TimeFilterState,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Long?, Long?> {
        return when (filter.preset) {
            TimePreset.ALL -> null to null
            TimePreset.TODAY -> startOfDayMs(nowMs) to nowMs
            TimePreset.LAST_6H -> (nowMs - 6L * HOUR_MS) to nowMs
            TimePreset.LAST_12H -> (nowMs - 12L * HOUR_MS) to nowMs
            TimePreset.LAST_24H -> (nowMs - 24L * HOUR_MS) to nowMs
            TimePreset.CUSTOM -> {
                val start = filter.customStartMs?.let { floorToHourMs(it) }
                val end = filter.customEndMs?.let { ceilToHourEndMs(it) }
                start to end
            }
        }
    }

    fun startOfDayMs(referenceMs: Long): Long = BeijingTime.startOfDayMs(referenceMs)

    fun floorToHourMs(ms: Long): Long = BeijingTime.floorToHourMs(ms)

    fun ceilToHourEndMs(ms: Long): Long = BeijingTime.ceilToHourEndMs(ms)

    fun formatShortDateTimeHour(ms: Long?): String {
        if (ms == null) return "不限"
        return BeijingTime.formatShortDateHour(ms)
    }

    fun formatShortDateTimeMinute(ms: Long?): String {
        if (ms == null) return "不限"
        return BeijingTime.formatShortDateMinute(ms)
    }

    fun formatFullDateHour(ms: Long?): String {
        if (ms == null) return "未设置"
        return BeijingTime.formatFullDateHour(ms)
    }

    fun formatClockTime(ms: Long): String = BeijingTime.formatClockTime(ms)

    fun formatSyncTime(ms: Long?): String {
        if (ms == null) return ""
        val diffSec = ((System.currentTimeMillis() - ms) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 15L -> "刚刚同步"
            diffSec < 60L -> "${diffSec}秒前同步"
            diffSec < 3600L -> "${diffSec / 60}分钟前同步"
            else -> "${BeijingTime.formatHourMinute(ms)} 同步"
        }
    }

    fun presetLabel(preset: TimePreset, tab: OrderTab): String = when (preset) {
        TimePreset.ALL -> if (tab == OrderTab.RECENT_SHIPPED) "近48小时" else "全部时间"
        TimePreset.TODAY -> "今天"
        TimePreset.LAST_6H -> "近6小时"
        TimePreset.LAST_12H -> "近12小时"
        TimePreset.LAST_24H -> "近24小时"
        TimePreset.CUSTOM -> "自定义时段"
    }

    fun formatMoney(amount: Double): String {
        return String.format(Locale.CHINA, "¥%.2f", amount)
    }

    fun combineDateAndHour(dateUtcMidnightMs: Long, hourOfDay: Int): Long =
        BeijingTime.combineDateAndHour(dateUtcMidnightMs, hourOfDay)

    fun extractHourOfDay(ms: Long?, defaultHour: Int): Int =
        BeijingTime.extractHourOfDay(ms, defaultHour)
}
