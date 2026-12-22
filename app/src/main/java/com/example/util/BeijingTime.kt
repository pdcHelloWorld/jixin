package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Centralized Beijing Time (Asia/Shanghai, UTC+8) date/time utility.
 * Ensures all backend order timestamps, presets, filters, and analytics buckets behave identically
 * regardless of the Android device's local timezone setting, with minimal object allocations.
 */
object BeijingTime {

    const val HOUR_MS = 60L * 60L * 1000L
    const val DAY_MS = 24L * HOUR_MS
    private const val UTC_OFFSET_MS = 8L * HOUR_MS

    val TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    private val DATE_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2})(?::(\d{2})(?::(\d{2}))?)?)?"""
    )

    private inline fun <T> threadLocalOf(crossinline initial: () -> T): ThreadLocal<T> =
        object : ThreadLocal<T>() {
            override fun initialValue(): T = initial()
        }

    private val threadCalendar = threadLocalOf { Calendar.getInstance(TIME_ZONE) }
    private val utcCalendar = threadLocalOf { Calendar.getInstance(TimeZone.getTimeZone("UTC")) }

    private fun formatter(pattern: String): ThreadLocal<SimpleDateFormat> = threadLocalOf {
        SimpleDateFormat(pattern, Locale.CHINA).apply {
            timeZone = TIME_ZONE
        }
    }

    private val fullDateTimeFmt = formatter("yyyy-MM-dd HH:mm:ss")
    private val fullDateHourFmt = formatter("yyyy-MM-dd HH:00")
    private val shortDateHourFmt = formatter("MM-dd HH:00")
    private val shortDateMinuteFmt = formatter("MM-dd HH:mm")
    private val hourMinuteFmt = formatter("HH:mm")
    private val clockTimeFmt = formatter("HH:mm:ss")
    private val mdFmt = formatter("MM-dd")
    private val ymdShortFmt = formatter("yy-MM-dd")
    private val ymdFmt = formatter("yyyy-MM-dd")
    private val ymFmt = formatter("yyyy-MM")
    private val ymShortFmt = formatter("yy/MM")
    private val ymdHourFmt = formatter("yyyy-MM-dd-HH")
    private val hourAxisFmt = formatter("HH时")

    fun newCalendar(ms: Long): Calendar = Calendar.getInstance(TIME_ZONE).apply {
        timeInMillis = ms
    }

    /**
     * Parses backend Beijing-time strings ("yyyy-MM-dd HH:mm:ss", "yyyy-MM-ddTHH:mm:ss", "yyyy-MM-dd")
     * into UTC epoch milliseconds without allocating Calendar or MatchResult on the hot path.
     */
    fun parseDateTimeMs(value: String?): Long? {
        if (value.isNullOrEmpty()) return null
        val text = value.trim()
        if (text.length < 10) return null

        // Fast zero-allocation path for standard "yyyy-MM-dd" / "yyyy-MM-dd HH:mm:ss"
        if (text[4] == '-' && text[7] == '-') {
            val year = parseDigits(text, 0, 4)
            val month = parseDigits(text, 5, 2)
            val day = parseDigits(text, 8, 2)
            if (year != null && month != null && day != null) {
                var hour = 0
                var minute = 0
                var second = 0
                var valid = true
                if (text.length >= 13 && (text[10] == ' ' || text[10] == 'T')) {
                    val h = parseDigits(text, 11, 2)
                    if (h != null) {
                        hour = h
                        if (text.length >= 16 && text[13] == ':') {
                            val m = parseDigits(text, 14, 2)
                            if (m != null) {
                                minute = m
                                if (text.length >= 19 && text[16] == ':') {
                                    val s = parseDigits(text, 17, 2)
                                    if (s != null) second = s else valid = false
                                }
                            } else {
                                valid = false
                            }
                        }
                    } else {
                        valid = false
                    }
                }
                if (valid) {
                    return toBeijingEpochMs(year, month, day, hour, minute, second)
                }
            }
        }

        // Fallback regex for non-standard suffixes or partial timestamps
        val match = DATE_REGEX.find(text) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: 0
        val minute = match.groupValues[5].toIntOrNull() ?: 0
        val second = match.groupValues[6].toIntOrNull() ?: 0
        return toBeijingEpochMs(year, month, day, hour, minute, second)
    }

    private fun parseDigits(text: String, start: Int, count: Int): Int? {
        var acc = 0
        for (i in start until start + count) {
            val ch = text[i]
            if (ch < '0' || ch > '9') return null
            acc = acc * 10 + (ch - '0')
        }
        return acc
    }

    /**
     * Converts a Beijing (UTC+8) civil date-time to UTC epoch milliseconds using O(1) integer math.
     */
    private fun toBeijingEpochMs(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Long? {
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        // Civil-to-days algorithm (Howard Hinnant), exact for Gregorian calendar
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        val daysSinceEpoch = era * 146097L + doe - 719468L
        val beijingMs = daysSinceEpoch * DAY_MS +
            hour * HOUR_MS +
            minute * 60_000L +
            second * 1_000L
        return beijingMs - UTC_OFFSET_MS
    }

    private fun floorDiv(a: Long, b: Long): Long {
        var q = a / b
        if ((a xor b) < 0L && q * b != a) {
            q--
        }
        return q
    }

    fun startOfDayMs(referenceMs: Long): Long {
        val beijingDay = floorDiv(referenceMs + UTC_OFFSET_MS, DAY_MS)
        return beijingDay * DAY_MS - UTC_OFFSET_MS
    }

    fun floorToHourMs(ms: Long): Long {
        val beijingHour = floorDiv(ms + UTC_OFFSET_MS, HOUR_MS)
        return beijingHour * HOUR_MS - UTC_OFFSET_MS
    }

    fun ceilToHourEndMs(ms: Long): Long = floorToHourMs(ms) + HOUR_MS - 1L

    fun startOfMonthMs(referenceMs: Long): Long {
        val cal = threadCalendar.get()!!
        cal.timeInMillis = referenceMs
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun shiftMonthsStartOfDayMs(referenceMs: Long, deltaMonths: Int): Long {
        val cal = threadCalendar.get()!!
        cal.timeInMillis = referenceMs
        cal.add(Calendar.MONTH, deltaMonths)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun combineDateAndHour(dateUtcMidnightMs: Long, hourOfDay: Int): Long {
        val utcCal = utcCalendar.get()!!
        utcCal.timeInMillis = dateUtcMidnightMs
        val year = utcCal.get(Calendar.YEAR)
        val month = utcCal.get(Calendar.MONTH) + 1
        val day = utcCal.get(Calendar.DAY_OF_MONTH)
        return toBeijingEpochMs(year, month, day, hourOfDay.coerceIn(0, 23), 0, 0)
            ?: startOfDayMs(dateUtcMidnightMs)
    }

    fun extractHourOfDay(ms: Long?, defaultHour: Int): Int {
        if (ms == null) return defaultHour
        val cal = threadCalendar.get()!!
        cal.timeInMillis = ms
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    /**
     * Compact integer bucket key for O(1) trend aggregation without SimpleDateFormat allocations:
     * - Hourly: Beijing hour index since epoch
     * - Daily: Beijing day index since epoch
     * - Monthly: year * 12 + (month0)
     */
    fun hourBucketKey(ms: Long): Long = floorDiv(ms + UTC_OFFSET_MS, HOUR_MS)

    fun dayBucketKey(ms: Long): Long = floorDiv(ms + UTC_OFFSET_MS, DAY_MS)

    fun monthBucketKey(ms: Long): Long {
        val cal = threadCalendar.get()!!
        cal.timeInMillis = ms
        return cal.get(Calendar.YEAR).toLong() * 12L + cal.get(Calendar.MONTH).toLong()
    }

    fun formatFullDateTime(ms: Long): String = fullDateTimeFmt.get()!!.format(Date(ms))
    fun formatFullDateHour(ms: Long): String = fullDateHourFmt.get()!!.format(Date(ms))
    fun formatShortDateHour(ms: Long): String = shortDateHourFmt.get()!!.format(Date(ms))
    fun formatShortDateMinute(ms: Long): String = shortDateMinuteFmt.get()!!.format(Date(ms))
    fun formatHourMinute(ms: Long): String = hourMinuteFmt.get()!!.format(Date(ms))
    fun formatClockTime(ms: Long): String = clockTimeFmt.get()!!.format(Date(ms))
    fun formatMd(ms: Long): String = mdFmt.get()!!.format(Date(ms))
    fun formatYmdShort(ms: Long): String = ymdShortFmt.get()!!.format(Date(ms))
    fun formatYmd(ms: Long): String = ymdFmt.get()!!.format(Date(ms))
    fun formatYm(ms: Long): String = ymFmt.get()!!.format(Date(ms))
    fun formatYmShort(ms: Long): String = ymShortFmt.get()!!.format(Date(ms))
    fun formatYmdHourKey(ms: Long): String = ymdHourFmt.get()!!.format(Date(ms))
    fun formatHourAxis(ms: Long): String = hourAxisFmt.get()!!.format(Date(ms))
}
