package com.example.viewmodel

import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeFilterUtils {

    private const val HOUR_MS = 60L * 60L * 1000L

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

    fun startOfDayMs(referenceMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = referenceMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun floorToHourMs(ms: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = ms
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun ceilToHourEndMs(ms: Long): Long {
        return floorToHourMs(ms) + HOUR_MS - 1L
    }

    fun formatShortDateTimeHour(ms: Long?): String {
        if (ms == null) return "不限"
        val fmt = SimpleDateFormat("MM-dd HH:00", Locale.CHINA)
        return fmt.format(Date(ms))
    }

    fun formatFullDateHour(ms: Long?): String {
        if (ms == null) return "未设置"
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:00", Locale.CHINA)
        return fmt.format(Date(ms))
    }

    fun formatSyncTime(ms: Long?): String {
        if (ms == null) return ""
        val diffSec = ((System.currentTimeMillis() - ms) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 15L -> "刚刚同步"
            diffSec < 60L -> "${diffSec}秒前同步"
            diffSec < 3600L -> "${diffSec / 60}分钟前同步"
            else -> {
                val fmt = SimpleDateFormat("HH:mm", Locale.CHINA)
                "${fmt.format(Date(ms))} 同步"
            }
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

    fun combineDateAndHour(dateUtcMidnightMs: Long, hourOfDay: Int): Long {
        val utcCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = dateUtcMidnightMs
        }
        val localCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    fun extractHourOfDay(ms: Long?, defaultHour: Int): Int {
        if (ms == null) return defaultHour
        return Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)
    }
}
