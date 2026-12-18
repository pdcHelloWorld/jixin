package com.example.model

import androidx.compose.runtime.Immutable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Immutable
sealed interface AnalyticsRegionFilter {
    data object All : AnalyticsRegionFilter
    data object Guangdong : AnalyticsRegionFilter
    data object NonGuangdong : AnalyticsRegionFilter
    @Immutable
    data class SpecificProvinces(val provinces: Set<String>) : AnalyticsRegionFilter

    fun displayLabel(): String = when (this) {
        All -> "全部地区"
        Guangdong -> "广东省"
        NonGuangdong -> "非广东省"
        is SpecificProvinces -> when {
            provinces.isEmpty() -> "选择省份"
            provinces.size == 1 -> provinces.first()
            else -> "${ChinaProvinces.shortName(provinces.first())}等${provinces.size}省"
        }
    }

    fun shortTag(): String = when (this) {
        All -> "全国"
        Guangdong -> "广东省"
        NonGuangdong -> "非广东省"
        is SpecificProvinces -> when {
            provinces.isEmpty() -> "选省份"
            provinces.size == 1 -> ChinaProvinces.shortName(provinces.first())
            else -> "已选${provinces.size}省"
        }
    }
}

enum class AnalyticsTimePreset(val label: String) {
    TODAY("今天"),
    YESTERDAY("昨天"),
    LAST_3_DAYS("近3天"),
    LAST_7_DAYS("近7天"),
    LAST_30_DAYS("近30天"),
    THIS_MONTH("本月"),
    LAST_3_MONTHS("近3个月"),
    LAST_6_MONTHS("近半年"),
    LAST_1_YEAR("近一年"),
    CUSTOM("自定义")
}

enum class AnalyticsTrendMetric(val label: String) {
    ORDER_COUNT("按单量"),
    TOTAL_AMOUNT("按金额")
}

enum class AnalyticsTrendGranularity(val label: String) {
    HOURLY("按小时"),
    DAILY("按日"),
    MONTHLY("按月")
}

enum class AnalyticsRankSortMetric(val label: String) {
    ORDER_COUNT("订单数"),
    TOTAL_AMOUNT("合计总价"),
    AVG_PRICE("均价")
}

enum class AnalyticsPartyRole(val label: String) {
    SENDER("寄件人"),
    RECEIVER("收件人")
}

@Immutable
data class AnalyticsTimeRange(
    val preset: AnalyticsTimePreset,
    val startMs: Long,
    val endMs: Long,
    val label: String,
    val spanDescription: String
) {
    val spanMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)
}

@Immutable
data class AnalyticsSummary(
    val orderCount: Int = 0,
    val totalAmount: Double = 0.0,
    val avgPrice: Double = 0.0,
    val gdCount: Int = 0,
    val gdAmount: Double = 0.0,
    val nonGdCount: Int = 0,
    val nonGdAmount: Double = 0.0,
    val nationalOrderCount: Int = 0,
    val nationalTotalAmount: Double = 0.0,
    val activeProvinceCount: Int = 0
)

@Immutable
data class TrendBucket(
    val key: String,
    val axisLabel: String,
    val fullLabel: String,
    val orderCount: Int,
    val totalAmount: Double,
    val avgPrice: Double
)

@Immutable
data class StatusBreakdownItem(
    val statusName: String,
    val orderCount: Int,
    val totalAmount: Double,
    val avgPrice: Double,
    val shareFraction: Float
)

@Immutable
data class ProvinceBreakdownItem(
    val provinceName: String,
    val shortName: String,
    val orderCount: Int,
    val totalAmount: Double,
    val avgPrice: Double,
    val shareFraction: Float
)

@Immutable
data class PartyRankingItem(
    val name: String,
    val provinceName: String,
    val provinceShortName: String,
    val orderCount: Int,
    val totalAmount: Double,
    val avgPrice: Double
)

@Immutable
data class AnalyticsScanProgress(
    val statusText: String = "",
    val scannedPages: Int = 0,
    val totalPages: Int = 0,
    val collectedCount: Int = 0,
    val reachedDateLabel: String = "",
    val progressFraction: Float? = null
)

@Immutable
data class AnalyticsUiState(
    val selectedTimeRange: AnalyticsTimeRange = AnalyticsTimeRanges.forPreset(AnalyticsTimePreset.LAST_7_DAYS),
    val selectedRegion: AnalyticsRegionFilter = AnalyticsRegionFilter.All,
    val trendMetric: AnalyticsTrendMetric = AnalyticsTrendMetric.ORDER_COUNT,
    val trendGranularity: AnalyticsTrendGranularity = AnalyticsTrendGranularity.DAILY,
    val provinceSortMetric: AnalyticsRankSortMetric = AnalyticsRankSortMetric.ORDER_COUNT,
    val partyRole: AnalyticsPartyRole = AnalyticsPartyRole.SENDER,
    val partySortMetric: AnalyticsRankSortMetric = AnalyticsRankSortMetric.ORDER_COUNT,
    val selectedTrendIndex: Int? = null,
    val selectedStatusName: String? = null,
    val showCustomTimeSheet: Boolean = false,
    val showProvincePicker: Boolean = false,
    val isLoading: Boolean = false,
    val scanProgress: AnalyticsScanProgress = AnalyticsScanProgress(),
    val errorMessage: String? = null,
    val lastFetchedAtMs: Long? = null,
    val hasLoadedOnce: Boolean = false,
    val summary: AnalyticsSummary = AnalyticsSummary(),
    val trendBuckets: List<TrendBucket> = emptyList(),
    val statusBreakdown: List<StatusBreakdownItem> = emptyList(),
    val provinceBreakdown: List<ProvinceBreakdownItem> = emptyList(),
    val partyRanking: List<PartyRankingItem> = emptyList(),
    val totalDistinctPartyCount: Int = 0,
    val provinceCountsInPeriod: Map<String, Int> = emptyMap()
)

object AnalyticsTimeRanges {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val HOUR_MS = 60L * 60L * 1000L

    private val mdFormatter = ThreadLocal.withInitial {
        SimpleDateFormat("MM-dd", Locale.CHINA)
    }
    private val ymdFormatter = ThreadLocal.withInitial {
        SimpleDateFormat("yy-MM-dd", Locale.CHINA)
    }
    private val mdHourFormatter = ThreadLocal.withInitial {
        SimpleDateFormat("MM-dd HH:00", Locale.CHINA)
    }

    fun forPreset(preset: AnalyticsTimePreset, nowMs: Long = System.currentTimeMillis()): AnalyticsTimeRange {
        val todayStart = startOfDay(nowMs)
        return when (preset) {
            AnalyticsTimePreset.TODAY -> {
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = todayStart,
                    endMs = nowMs,
                    label = "今天",
                    spanDescription = "${formatMd(todayStart)} 00:00 至今"
                )
            }
            AnalyticsTimePreset.YESTERDAY -> {
                val start = todayStart - DAY_MS
                val end = todayStart - 1L
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = end,
                    label = "昨天",
                    spanDescription = "${formatMd(start)} 全天"
                )
            }
            AnalyticsTimePreset.LAST_3_DAYS -> {
                val start = todayStart - 2L * DAY_MS
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "近3天",
                    spanDescription = "${formatMd(start)} ~ ${formatMd(nowMs)}"
                )
            }
            AnalyticsTimePreset.LAST_7_DAYS -> {
                val start = todayStart - 6L * DAY_MS
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "近7天",
                    spanDescription = "${formatMd(start)} ~ ${formatMd(nowMs)}"
                )
            }
            AnalyticsTimePreset.LAST_30_DAYS -> {
                val start = todayStart - 29L * DAY_MS
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "近30天",
                    spanDescription = "${formatMd(start)} ~ ${formatMd(nowMs)}"
                )
            }
            AnalyticsTimePreset.THIS_MONTH -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val start = cal.timeInMillis
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "本月",
                    spanDescription = "${formatMd(start)} ~ ${formatMd(nowMs)}"
                )
            }
            AnalyticsTimePreset.LAST_3_MONTHS -> {
                val start = shiftMonthsStartOfDay(nowMs, -3)
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "近3个月",
                    spanDescription = "${formatYmd(start)} ~ ${formatYmd(nowMs)}"
                )
            }
            AnalyticsTimePreset.LAST_6_MONTHS -> {
                val start = shiftMonthsStartOfDay(nowMs, -6)
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "近半年",
                    spanDescription = "${formatYmd(start)} ~ ${formatYmd(nowMs)}"
                )
            }
            AnalyticsTimePreset.LAST_1_YEAR -> {
                val start = shiftMonthsStartOfDay(nowMs, -12)
                AnalyticsTimeRange(
                    preset = preset,
                    startMs = start,
                    endMs = nowMs,
                    label = "近一年",
                    spanDescription = "${formatYmd(start)} ~ ${formatYmd(nowMs)}"
                )
            }
            AnalyticsTimePreset.CUSTOM -> forPreset(AnalyticsTimePreset.LAST_7_DAYS, nowMs)
        }
    }

    fun custom(startHourMs: Long, endHourMs: Long): AnalyticsTimeRange {
        val rawStart = minOf(startHourMs, endHourMs)
        val rawEnd = maxOf(startHourMs, endHourMs)
        val start = floorToHour(rawStart)
        val end = floorToHour(rawEnd) + HOUR_MS - 1L
        val desc = "${mdHourFormatter.get()!!.format(Date(start))} ~ ${mdHourFormatter.get()!!.format(Date(end))}"
        return AnalyticsTimeRange(
            preset = AnalyticsTimePreset.CUSTOM,
            startMs = start,
            endMs = end,
            label = "自定义",
            spanDescription = desc
        )
    }

    private fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun shiftMonthsStartOfDay(ms: Long, deltaMonths: Int): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        add(Calendar.MONTH, deltaMonths)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun floorToHour(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun formatMd(ms: Long): String = mdFormatter.get()!!.format(Date(ms))
    private fun formatYmd(ms: Long): String = ymdFormatter.get()!!.format(Date(ms))
}

/**
 * Canonical list and normalizer for all 34 Chinese provincial-level administrative divisions.
 * Ensures variant spellings returned by backend (e.g., "广东" vs "广东省", "广西" vs "广西壮族自治区")
 * map consistently for region filtering, charts, and comparisons.
 */
object ChinaProvinces {
    const val UNKNOWN = "未知省份"
    const val GUANGDONG = "广东省"

    val ALL_PROVINCES: List<String> = listOf(
        "广东省",
        "北京市", "天津市", "上海市", "重庆市",
        "河北省", "山西省", "辽宁省", "吉林省", "黑龙江省",
        "江苏省", "浙江省", "安徽省", "福建省", "江西省", "山东省",
        "河南省", "湖北省", "湖南省", "海南省",
        "四川省", "贵州省", "云南省", "陕西省", "甘肃省", "青海省",
        "台湾省",
        "内蒙古自治区", "广西壮族自治区", "西藏自治区", "宁夏回族自治区", "新疆维吾尔自治区",
        "香港特别行政区", "澳门特别行政区"
    )

    private val keywordToCanonical: List<Pair<String, String>> = listOf(
        "广东" to "广东省",
        "北京" to "北京市",
        "天津" to "天津市",
        "上海" to "上海市",
        "重庆" to "重庆市",
        "河北" to "河北省",
        "山西" to "山西省",
        "辽宁" to "辽宁省",
        "吉林" to "吉林省",
        "黑龙江" to "黑龙江省",
        "江苏" to "江苏省",
        "浙江" to "浙江省",
        "安徽" to "安徽省",
        "福建" to "福建省",
        "江西" to "江西省",
        "山东" to "山东省",
        "河南" to "河南省",
        "湖北" to "湖北省",
        "湖南" to "湖南省",
        "海南" to "海南省",
        "四川" to "四川省",
        "贵州" to "贵州省",
        "云南" to "云南省",
        "陕西" to "陕西省",
        "甘肃" to "甘肃省",
        "青海" to "青海省",
        "台湾" to "台湾省",
        "内蒙古" to "内蒙古自治区",
        "广西" to "广西壮族自治区",
        "西藏" to "西藏自治区",
        "宁夏" to "宁夏回族自治区",
        "新疆" to "新疆维吾尔自治区",
        "香港" to "香港特别行政区",
        "澳门" to "澳门特别行政区"
    )

    private val canonicalToShort: Map<String, String> = keywordToCanonical.associate { (short, full) ->
        full to short
    }

    fun normalize(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return UNKNOWN
        for ((keyword, canonical) in keywordToCanonical) {
            if (text.contains(keyword)) return canonical
        }
        return text
    }

    fun shortName(canonicalOrRaw: String): String {
        val norm = normalize(canonicalOrRaw)
        return canonicalToShort[norm] ?: norm.removeSuffix("省").removeSuffix("市").ifBlank { UNKNOWN }
    }

    fun isGuangdong(raw: String?): Boolean = normalize(raw) == GUANGDONG

    fun matchesFilter(rawProvince: String?, filter: AnalyticsRegionFilter): Boolean {
        val normalized = normalize(rawProvince)
        return when (filter) {
            AnalyticsRegionFilter.All -> true
            AnalyticsRegionFilter.Guangdong -> normalized == GUANGDONG
            AnalyticsRegionFilter.NonGuangdong -> normalized != GUANGDONG
            is AnalyticsRegionFilter.SpecificProvinces -> {
                if (filter.provinces.isEmpty()) true else normalized in filter.provinces
            }
        }
    }
}
