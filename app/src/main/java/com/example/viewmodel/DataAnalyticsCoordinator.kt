package com.example.viewmodel

import com.example.data.AuthExpiredException
import com.example.data.OrderRepository
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsScanProgress
import com.example.model.AnalyticsSummary
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTimeRange
import com.example.model.AnalyticsTimeRanges
import com.example.model.AnalyticsTrendMetric
import com.example.model.AnalyticsUiState
import com.example.model.ChinaProvinces
import com.example.model.OrderItem
import com.example.model.ProvinceBreakdownItem
import com.example.model.StatusBreakdownItem
import com.example.model.TrendBucket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DataAnalyticsCoordinator(
    private val repository: OrderRepository,
    private val scope: CoroutineScope,
    private val onAuthExpired: () -> Unit
) {
    private val _uiState = MutableStateFlow(AnalyticsUiState())
    val uiState: StateFlow<AnalyticsUiState> = _uiState.asStateFlow()

    @Volatile
    private var rawOrdersForCurrentRange: List<OrderItem> = emptyList()
    private var fetchJob: Job? = null
    private var computeJob: Job? = null
    private var fetchGeneration: Long = 0L

    fun ensureLoaded() {
        val current = _uiState.value
        if (current.isLoading) return
        val lastFetch = current.lastFetchedAtMs
        val isFresh = current.hasLoadedOnce &&
            lastFetch != null &&
            (System.currentTimeMillis() - lastFetch) < OrderRepository.CACHE_TTL_MS &&
            current.errorMessage == null
        if (!isFresh) {
            loadRange(current.selectedTimeRange, forceRefresh = false)
        }
    }

    fun selectTimePreset(preset: AnalyticsTimePreset) {
        if (preset == AnalyticsTimePreset.CUSTOM) {
            _uiState.update { it.copy(showCustomTimeSheet = true) }
            return
        }
        val range = AnalyticsTimeRanges.forPreset(preset)
        _uiState.update {
            it.copy(
                selectedTimeRange = range,
                selectedTrendIndex = null,
                selectedStatusName = null
            )
        }
        loadRange(range, forceRefresh = false)
    }

    fun applyCustomTimeRange(startMs: Long?, endMs: Long?) {
        val now = System.currentTimeMillis()
        val resolvedStart = startMs ?: TimeFilterUtils.startOfDayMs(now)
        val resolvedEnd = endMs ?: now
        val range = AnalyticsTimeRanges.custom(resolvedStart, resolvedEnd)
        _uiState.update {
            it.copy(
                showCustomTimeSheet = false,
                selectedTimeRange = range,
                selectedTrendIndex = null,
                selectedStatusName = null
            )
        }
        loadRange(range, forceRefresh = false)
    }

    fun dismissCustomTimeSheet() {
        _uiState.update { it.copy(showCustomTimeSheet = false) }
    }

    fun openProvincePicker() {
        _uiState.update { it.copy(showProvincePicker = true) }
    }

    fun dismissProvincePicker() {
        _uiState.update { it.copy(showProvincePicker = false) }
    }

    fun selectRegionFilter(filter: AnalyticsRegionFilter) {
        val normalized = when (filter) {
            is AnalyticsRegionFilter.SpecificProvinces -> {
                if (filter.provinces.isEmpty()) AnalyticsRegionFilter.All else filter
            }
            else -> filter
        }
        _uiState.update {
            it.copy(
                selectedRegion = normalized,
                showProvincePicker = false,
                selectedTrendIndex = null,
                selectedStatusName = null
            )
        }
        recomputeMetricsAsync()
    }

    fun drillDownProvince(provinceName: String) {
        val normalized = ChinaProvinces.normalize(provinceName)
        val current = _uiState.value.selectedRegion
        val next = if (current is AnalyticsRegionFilter.SpecificProvinces &&
            current.provinces.size == 1 &&
            normalized in current.provinces
        ) {
            AnalyticsRegionFilter.All
        } else {
            AnalyticsRegionFilter.SpecificProvinces(setOf(normalized))
        }
        selectRegionFilter(next)
    }

    fun setTrendMetric(metric: AnalyticsTrendMetric) {
        if (_uiState.value.trendMetric == metric) return
        _uiState.update { it.copy(trendMetric = metric) }
        recomputeMetricsAsync()
    }

    fun selectTrendBucket(index: Int?) {
        _uiState.update { state ->
            val toggled = if (state.selectedTrendIndex == index) null else index
            state.copy(selectedTrendIndex = toggled)
        }
    }

    fun selectStatusSlice(statusName: String?) {
        _uiState.update { state ->
            val toggled = if (state.selectedStatusName == statusName) null else statusName
            state.copy(selectedStatusName = toggled)
        }
    }

    fun reloadCurrentRange() {
        val current = _uiState.value
        val refreshedRange = if (current.selectedTimeRange.preset == AnalyticsTimePreset.CUSTOM) {
            current.selectedTimeRange
        } else {
            AnalyticsTimeRanges.forPreset(current.selectedTimeRange.preset)
        }
        _uiState.update { it.copy(selectedTimeRange = refreshedRange) }
        loadRange(refreshedRange, forceRefresh = true)
    }

    fun resetOnAccountSwitch() {
        fetchGeneration++
        fetchJob?.cancel()
        computeJob?.cancel()
        rawOrdersForCurrentRange = emptyList()
        _uiState.value = AnalyticsUiState()
    }

    private fun loadRange(range: AnalyticsTimeRange, forceRefresh: Boolean) {
        val generation = ++fetchGeneration
        fetchJob?.cancel()
        computeJob?.cancel()
        fetchJob = scope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    scanProgress = AnalyticsScanProgress(
                        statusText = "正在采集${range.label}全状态订单…",
                        progressFraction = null
                    ),
                    errorMessage = null
                )
            }
            try {
                val (orders, fetchedAtMs) = repository.fetchAllStatusOrdersInRange(
                    startMs = range.startMs,
                    endMs = range.endMs,
                    forceRefresh = forceRefresh,
                    onProgress = { progress ->
                        if (fetchGeneration == generation) {
                            _uiState.update { it.copy(scanProgress = progress) }
                        }
                    }
                )
                if (fetchGeneration != generation) return@launch
                rawOrdersForCurrentRange = orders
                val stateSnapshot = _uiState.value
                val computed = withContext(Dispatchers.Default) {
                    computeAnalytics(
                        allOrders = orders,
                        range = range,
                        region = stateSnapshot.selectedRegion,
                        trendMetric = stateSnapshot.trendMetric
                    )
                }
                if (fetchGeneration != generation) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        scanProgress = AnalyticsScanProgress(),
                        errorMessage = null,
                        lastFetchedAtMs = fetchedAtMs,
                        hasLoadedOnce = true,
                        summary = computed.summary,
                        trendBuckets = computed.trendBuckets,
                        isHourlyTrend = computed.isHourlyTrend,
                        statusBreakdown = computed.statusBreakdown,
                        provinceBreakdown = computed.provinceBreakdown,
                        provinceCountsInPeriod = computed.provinceCountsInPeriod,
                        selectedTrendIndex = null,
                        selectedStatusName = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                if (fetchGeneration != generation) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        scanProgress = AnalyticsScanProgress(),
                        errorMessage = "登录状态已过期，正在尝试自动重新登录…"
                    )
                }
                onAuthExpired()
            } catch (e: Exception) {
                if (fetchGeneration != generation) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        scanProgress = AnalyticsScanProgress(),
                        errorMessage = e.message ?: "统计数据加载失败，请点击右上角重试"
                    )
                }
            }
        }
    }

    private fun recomputeMetricsAsync() {
        val orders = rawOrdersForCurrentRange
        val snapshot = _uiState.value
        if (!snapshot.hasLoadedOnce && orders.isEmpty()) return
        computeJob?.cancel()
        computeJob = scope.launch {
            val computed = withContext(Dispatchers.Default) {
                computeAnalytics(
                    allOrders = orders,
                    range = snapshot.selectedTimeRange,
                    region = snapshot.selectedRegion,
                    trendMetric = snapshot.trendMetric
                )
            }
            _uiState.update {
                it.copy(
                    summary = computed.summary,
                    trendBuckets = computed.trendBuckets,
                    isHourlyTrend = computed.isHourlyTrend,
                    statusBreakdown = computed.statusBreakdown,
                    provinceBreakdown = computed.provinceBreakdown,
                    provinceCountsInPeriod = computed.provinceCountsInPeriod
                )
            }
        }
    }

    private data class ComputedAnalytics(
        val summary: AnalyticsSummary,
        val trendBuckets: List<TrendBucket>,
        val isHourlyTrend: Boolean,
        val statusBreakdown: List<StatusBreakdownItem>,
        val provinceBreakdown: List<ProvinceBreakdownItem>,
        val provinceCountsInPeriod: Map<String, Int>
    )

    companion object {
        private const val HOUR_MS = 60L * 60L * 1000L
        private const val DAY_MS = 24L * HOUR_MS

        private fun computeAnalytics(
            allOrders: List<OrderItem>,
            range: AnalyticsTimeRange,
            region: AnalyticsRegionFilter,
            trendMetric: AnalyticsTrendMetric
        ): ComputedAnalytics {
            // National totals & province distribution across the whole period
            var nationalCount = 0
            var nationalAmount = 0.0
            var gdCount = 0
            var gdAmount = 0.0
            var nonGdCount = 0
            var nonGdAmount = 0.0
            val provinceCountsMap = HashMap<String, Int>()

            val filtered = ArrayList<OrderItem>(allOrders.size)
            for (order in allOrders) {
                nationalCount++
                nationalAmount += order.price
                val normProv = ChinaProvinces.normalize(order.province)
                provinceCountsMap[normProv] = (provinceCountsMap[normProv] ?: 0) + 1
                if (normProv == ChinaProvinces.GUANGDONG) {
                    gdCount++
                    gdAmount += order.price
                } else {
                    nonGdCount++
                    nonGdAmount += order.price
                }
                if (ChinaProvinces.matchesFilter(order.province, region)) {
                    filtered.add(order)
                }
            }

            val orderCount = filtered.size
            val totalAmount = filtered.sumOf { it.price }
            val avgPrice = if (orderCount > 0) totalAmount / orderCount else 0.0

            // Status breakdown (all statuses)
            val statusAcc = HashMap<String, Pair<Int, Double>>()
            for (order in filtered) {
                val statusLabel = order.statusName.trim().ifBlank { "其他状态" }
                val prev = statusAcc[statusLabel]
                statusAcc[statusLabel] = if (prev == null) {
                    1 to order.price
                } else {
                    (prev.first + 1) to (prev.second + order.price)
                }
            }
            val statusBreakdown = statusAcc.entries
                .sortedWith(compareByDescending<Map.Entry<String, Pair<Int, Double>>> { it.value.first }.thenByDescending { it.value.second })
                .map { (name, pair) ->
                    val cnt = pair.first
                    val amt = pair.second
                    StatusBreakdownItem(
                        statusName = name,
                        orderCount = cnt,
                        totalAmount = amt,
                        avgPrice = if (cnt > 0) amt / cnt else 0.0,
                        shareFraction = if (orderCount > 0) cnt.toFloat() / orderCount.toFloat() else 0f
                    )
                }

            // Province breakdown (within active region filter, or non-GD/all)
            val provAcc = HashMap<String, Pair<Int, Double>>()
            for (order in filtered) {
                val normProv = ChinaProvinces.normalize(order.province)
                val prev = provAcc[normProv]
                provAcc[normProv] = if (prev == null) {
                    1 to order.price
                } else {
                    (prev.first + 1) to (prev.second + order.price)
                }
            }
            val provinceBreakdown = provAcc.entries
                .sortedWith(
                    when (trendMetric) {
                        AnalyticsTrendMetric.ORDER_COUNT ->
                            compareByDescending<Map.Entry<String, Pair<Int, Double>>> { it.value.first }
                                .thenByDescending { it.value.second }
                        AnalyticsTrendMetric.TOTAL_AMOUNT ->
                            compareByDescending<Map.Entry<String, Pair<Int, Double>>> { it.value.second }
                                .thenByDescending { it.value.first }
                    }
                )
                .map { (provName, pair) ->
                    val cnt = pair.first
                    val amt = pair.second
                    val share = when (trendMetric) {
                        AnalyticsTrendMetric.ORDER_COUNT ->
                            if (orderCount > 0) cnt.toFloat() / orderCount.toFloat() else 0f
                        AnalyticsTrendMetric.TOTAL_AMOUNT ->
                            if (totalAmount > 0.0) (amt / totalAmount).toFloat() else 0f
                    }
                    ProvinceBreakdownItem(
                        provinceName = provName,
                        shortName = ChinaProvinces.shortName(provName),
                        orderCount = cnt,
                        totalAmount = amt,
                        avgPrice = if (cnt > 0) amt / cnt else 0.0,
                        shareFraction = share
                    )
                }

            // Trend buckets: Hourly when span <= 36h, Daily when <= 45d, Monthly when > 45d
            val (buckets, isHourly) = buildTrendBuckets(filtered, range)

            val summary = AnalyticsSummary(
                orderCount = orderCount,
                totalAmount = totalAmount,
                avgPrice = avgPrice,
                gdCount = gdCount,
                gdAmount = gdAmount,
                nonGdCount = nonGdCount,
                nonGdAmount = nonGdAmount,
                nationalOrderCount = nationalCount,
                nationalTotalAmount = nationalAmount,
                activeProvinceCount = provAcc.size
            )

            return ComputedAnalytics(
                summary = summary,
                trendBuckets = buckets,
                isHourlyTrend = isHourly,
                statusBreakdown = statusBreakdown,
                provinceBreakdown = provinceBreakdown,
                provinceCountsInPeriod = provinceCountsMap
            )
        }

        private fun buildTrendBuckets(
            orders: List<OrderItem>,
            range: AnalyticsTimeRange
        ): Pair<List<TrendBucket>, Boolean> {
            val spanMs = range.spanMs
            val useHourly = spanMs <= 36L * HOUR_MS
            val useMonthly = !useHourly && spanMs > 45L * DAY_MS

            val cal = Calendar.getInstance()
            if (useHourly) {
                val hourAxisFmt = SimpleDateFormat("HH时", Locale.CHINA)
                val hourFullFmt = SimpleDateFormat("MM-dd HH:00", Locale.CHINA)
                val keyFmt = SimpleDateFormat("yyyy-MM-dd-HH", Locale.CHINA)

                val acc = HashMap<String, Pair<Int, Double>>()
                for (o in orders) {
                    val t = o.createTimeMs ?: continue
                    val key = keyFmt.format(Date(t))
                    val prev = acc[key]
                    acc[key] = if (prev == null) 1 to o.price else (prev.first + 1) to (prev.second + o.price)
                }

                cal.timeInMillis = range.startMs
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)

                val result = mutableListOf<TrendBucket>()
                var guard = 0
                while (cal.timeInMillis <= range.endMs && guard < 40) {
                    val d = cal.time
                    val key = keyFmt.format(d)
                    val pair = acc[key]
                    val cnt = pair?.first ?: 0
                    val amt = pair?.second ?: 0.0
                    result.add(
                        TrendBucket(
                            key = key,
                            axisLabel = hourAxisFmt.format(d),
                            fullLabel = hourFullFmt.format(d),
                            orderCount = cnt,
                            totalAmount = amt,
                            avgPrice = if (cnt > 0) amt / cnt else 0.0
                        )
                    )
                    cal.add(Calendar.HOUR_OF_DAY, 1)
                    guard++
                }
                return result to true
            }

            if (useMonthly) {
                val monthFmt = SimpleDateFormat("yyyy-MM", Locale.CHINA)
                val axisFmt = SimpleDateFormat("yy/MM", Locale.CHINA)
                val acc = HashMap<String, Pair<Int, Double>>()
                for (o in orders) {
                    val t = o.createTimeMs ?: continue
                    val key = monthFmt.format(Date(t))
                    val prev = acc[key]
                    acc[key] = if (prev == null) 1 to o.price else (prev.first + 1) to (prev.second + o.price)
                }
                cal.timeInMillis = range.startMs
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)

                val result = mutableListOf<TrendBucket>()
                var guard = 0
                while (cal.timeInMillis <= range.endMs && guard < 36) {
                    val d = cal.time
                    val key = monthFmt.format(d)
                    val pair = acc[key]
                    val cnt = pair?.first ?: 0
                    val amt = pair?.second ?: 0.0
                    result.add(
                        TrendBucket(
                            key = key,
                            axisLabel = axisFmt.format(d),
                            fullLabel = "${key}月",
                            orderCount = cnt,
                            totalAmount = amt,
                            avgPrice = if (cnt > 0) amt / cnt else 0.0
                        )
                    )
                    cal.add(Calendar.MONTH, 1)
                    guard++
                }
                return result to false
            }

            // Daily buckets (most common: 近3天, 近7天, 近30天, 本月, or custom <= 45d)
            val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
            val axisFmt = SimpleDateFormat("MM-dd", Locale.CHINA)
            val acc = HashMap<String, Pair<Int, Double>>()
            for (o in orders) {
                val t = o.createTimeMs ?: continue
                val key = keyFmt.format(Date(t))
                val prev = acc[key]
                acc[key] = if (prev == null) 1 to o.price else (prev.first + 1) to (prev.second + o.price)
            }

            cal.timeInMillis = range.startMs
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)

            val result = mutableListOf<TrendBucket>()
            var guard = 0
            while (cal.timeInMillis <= range.endMs && guard < 50) {
                val d = cal.time
                val key = keyFmt.format(d)
                val pair = acc[key]
                val cnt = pair?.first ?: 0
                val amt = pair?.second ?: 0.0
                result.add(
                    TrendBucket(
                        key = key,
                        axisLabel = axisFmt.format(d),
                        fullLabel = key,
                        orderCount = cnt,
                        totalAmount = amt,
                        avgPrice = if (cnt > 0) amt / cnt else 0.0
                    )
                )
                cal.add(Calendar.DAY_OF_MONTH, 1)
                guard++
            }
            return result to false
        }
    }
}
