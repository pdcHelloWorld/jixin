package com.example.viewmodel

import com.example.data.AuthExpiredException
import com.example.data.OrderRepository
import com.example.model.AnalyticsPartyRole
import com.example.model.AnalyticsRankSortMetric
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsScanProgress
import com.example.model.AnalyticsSummary
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTimeRange
import com.example.model.AnalyticsTimeRanges
import com.example.model.AnalyticsTrendGranularity
import com.example.model.AnalyticsTrendMetric
import com.example.model.AnalyticsUiState
import com.example.model.ChinaProvinces
import com.example.model.OrderItem
import com.example.model.PartyRankingItem
import com.example.model.ProvinceBreakdownItem
import com.example.model.StatusBreakdownItem
import com.example.model.TrendBucket
import com.example.util.BeijingTime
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
import java.util.Calendar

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
    private var computeGeneration: Long = 0L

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
    }

    fun selectProvinceSortMetric(metric: AnalyticsRankSortMetric) {
        if (_uiState.value.provinceSortMetric == metric) return
        _uiState.update { it.copy(provinceSortMetric = metric) }
        recomputeMetricsAsync()
    }

    fun selectPartyRole(role: AnalyticsPartyRole) {
        if (_uiState.value.partyRole == role) return
        _uiState.update { it.copy(partyRole = role) }
        recomputeMetricsAsync()
    }

    fun selectPartySortMetric(metric: AnalyticsRankSortMetric) {
        if (_uiState.value.partySortMetric == metric) return
        _uiState.update { it.copy(partySortMetric = metric) }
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

    fun getCurrentRawOrdersForAi(): List<OrderItem> = rawOrdersForCurrentRange

    fun getPreviousPeriodRawOrdersForAi(range: AnalyticsTimeRange): List<OrderItem>? {
        val (prevStart, prevEnd) = when (range.preset) {
            AnalyticsTimePreset.TODAY -> {
                val prevStart = range.startMs - DAY_MS
                val prevEnd = (range.endMs - DAY_MS).coerceAtLeast(prevStart)
                prevStart to prevEnd
            }
            AnalyticsTimePreset.YESTERDAY -> {
                (range.startMs - DAY_MS) to (range.endMs - DAY_MS)
            }
            else -> {
                val shift = range.spanMs + 1L
                (range.startMs - shift) to (range.endMs - shift)
            }
        }
        return repository.getCachedAnalyticsOrdersInRange(prevStart, prevEnd)
    }

    fun resetOnAccountSwitch() {
        fetchGeneration++
        computeGeneration++
        fetchJob?.cancel()
        computeJob?.cancel()
        rawOrdersForCurrentRange = emptyList()
        _uiState.value = AnalyticsUiState()
    }

    private fun loadRange(range: AnalyticsTimeRange, forceRefresh: Boolean) {
        val generation = ++fetchGeneration
        computeGeneration++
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
                val compGen = ++computeGeneration
                val computed = withContext(Dispatchers.Default) {
                    computeAnalytics(
                        allOrders = orders,
                        range = range,
                        region = stateSnapshot.selectedRegion,
                        provinceSortMetric = stateSnapshot.provinceSortMetric,
                        partyRole = stateSnapshot.partyRole,
                        partySortMetric = stateSnapshot.partySortMetric
                    )
                }
                if (fetchGeneration != generation || computeGeneration != compGen) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        scanProgress = AnalyticsScanProgress(),
                        errorMessage = null,
                        lastFetchedAtMs = fetchedAtMs,
                        hasLoadedOnce = true,
                        summary = computed.summary,
                        trendBuckets = computed.trendBuckets,
                        trendGranularity = computed.trendGranularity,
                        statusBreakdown = computed.statusBreakdown,
                        provinceBreakdown = computed.provinceBreakdown,
                        partyRanking = computed.partyRanking,
                        totalDistinctPartyCount = computed.totalDistinctPartyCount,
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
        val compGen = ++computeGeneration
        computeJob?.cancel()
        computeJob = scope.launch {
            val computed = withContext(Dispatchers.Default) {
                computeAnalytics(
                    allOrders = orders,
                    range = snapshot.selectedTimeRange,
                    region = snapshot.selectedRegion,
                    provinceSortMetric = snapshot.provinceSortMetric,
                    partyRole = snapshot.partyRole,
                    partySortMetric = snapshot.partySortMetric
                )
            }
            if (computeGeneration != compGen) return@launch
            _uiState.update {
                it.copy(
                    summary = computed.summary,
                    trendBuckets = computed.trendBuckets,
                    trendGranularity = computed.trendGranularity,
                    statusBreakdown = computed.statusBreakdown,
                    provinceBreakdown = computed.provinceBreakdown,
                    partyRanking = computed.partyRanking,
                    totalDistinctPartyCount = computed.totalDistinctPartyCount,
                    provinceCountsInPeriod = computed.provinceCountsInPeriod
                )
            }
        }
    }

    internal data class ComputedAnalytics(
        val summary: AnalyticsSummary,
        val trendBuckets: List<TrendBucket>,
        val trendGranularity: AnalyticsTrendGranularity,
        val statusBreakdown: List<StatusBreakdownItem>,
        val provinceBreakdown: List<ProvinceBreakdownItem>,
        val partyRanking: List<PartyRankingItem>,
        val totalDistinctPartyCount: Int,
        val provinceCountsInPeriod: Map<String, Int>
    )

    private class CountAmountAcc(
        var count: Int = 0,
        var amount: Double = 0.0
    ) {
        fun add(price: Double) {
            count++
            amount += price
        }
    }

    companion object {
        private const val HOUR_MS = BeijingTime.HOUR_MS
        private const val DAY_MS = BeijingTime.DAY_MS
        private const val TOP_PARTY_LIMIT = 30

        internal fun computeAnalytics(
            allOrders: List<OrderItem>,
            range: AnalyticsTimeRange,
            region: AnalyticsRegionFilter,
            provinceSortMetric: AnalyticsRankSortMetric,
            partyRole: AnalyticsPartyRole,
            partySortMetric: AnalyticsRankSortMetric
        ): ComputedAnalytics {
            val spanMs = range.spanMs
            val granularity = when {
                spanMs <= 36L * HOUR_MS -> AnalyticsTrendGranularity.HOURLY
                spanMs > 45L * DAY_MS -> AnalyticsTrendGranularity.MONTHLY
                else -> AnalyticsTrendGranularity.DAILY
            }

            var nationalCount = 0
            var nationalAmount = 0.0
            var gdCount = 0
            var gdAmount = 0.0
            var nonGdCount = 0
            var nonGdAmount = 0.0
            var orderCount = 0
            var totalAmount = 0.0

            val provinceCountsMap = HashMap<String, Int>(48)
            val statusAcc = HashMap<String, CountAmountAcc>(16)
            val provAcc = HashMap<String, CountAmountAcc>(48)
            val partyAcc = HashMap<Pair<String, String>, CountAmountAcc>()
            val trendAcc = HashMap<Long, CountAmountAcc>(64)

            // Single pass over all orders: normalize each province once and accumulate all dimensions without Pair boxing
            for (order in allOrders) {
                val price = order.price
                nationalCount++
                nationalAmount += price

                val normProv = ChinaProvinces.normalize(order.province)
                provinceCountsMap[normProv] = (provinceCountsMap[normProv] ?: 0) + 1
                if (normProv == ChinaProvinces.GUANGDONG || normProv == ChinaProvinces.GUANGXI) {
                    gdCount++
                    gdAmount += price
                } else {
                    nonGdCount++
                    nonGdAmount += price
                }

                if (!ChinaProvinces.matchesNormalizedFilter(normProv, region)) continue

                orderCount++
                totalAmount += price

                val statusLabel = order.statusName.trim().ifBlank { "其他状态" }
                statusAcc.getOrPut(statusLabel) { CountAmountAcc() }.add(price)

                provAcc.getOrPut(normProv) { CountAmountAcc() }.add(price)

                val rawName = when (partyRole) {
                    AnalyticsPartyRole.SENDER -> order.senderName
                    AnalyticsPartyRole.RECEIVER -> order.receiverName
                }.trim()
                if (rawName.isNotEmpty() && rawName != "-") {
                    partyAcc.getOrPut(rawName to normProv) { CountAmountAcc() }.add(price)
                }

                val ts = order.createTimeMs
                if (ts != null) {
                    val bucketKey = when (granularity) {
                        AnalyticsTrendGranularity.HOURLY -> BeijingTime.hourBucketKey(ts)
                        AnalyticsTrendGranularity.DAILY -> BeijingTime.dayBucketKey(ts)
                        AnalyticsTrendGranularity.MONTHLY -> BeijingTime.monthBucketKey(ts)
                    }
                    trendAcc.getOrPut(bucketKey) { CountAmountAcc() }.add(price)
                }
            }

            val avgPrice = if (orderCount > 0) totalAmount / orderCount else 0.0

            val statusBreakdown = statusAcc.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, CountAmountAcc>> { it.value.count }
                        .thenByDescending { it.value.amount }
                )
                .map { (name, acc) ->
                    StatusBreakdownItem(
                        statusName = name,
                        orderCount = acc.count,
                        totalAmount = acc.amount,
                        avgPrice = if (acc.count > 0) acc.amount / acc.count else 0.0,
                        shareFraction = if (orderCount > 0) acc.count.toFloat() / orderCount.toFloat() else 0f
                    )
                }

            val provinceBreakdown = provAcc.entries
                .map { (provName, acc) ->
                    ProvinceBreakdownItem(
                        provinceName = provName,
                        shortName = ChinaProvinces.shortName(provName),
                        orderCount = acc.count,
                        totalAmount = acc.amount,
                        avgPrice = if (acc.count > 0) acc.amount / acc.count else 0.0,
                        shareFraction = if (orderCount > 0) acc.count.toFloat() / orderCount.toFloat() else 0f
                    )
                }
                .sortedWith(
                    when (provinceSortMetric) {
                        AnalyticsRankSortMetric.ORDER_COUNT ->
                            compareByDescending<ProvinceBreakdownItem> { it.orderCount }
                                .thenByDescending { it.totalAmount }
                        AnalyticsRankSortMetric.TOTAL_AMOUNT ->
                            compareByDescending<ProvinceBreakdownItem> { it.totalAmount }
                                .thenByDescending { it.orderCount }
                        AnalyticsRankSortMetric.AVG_PRICE ->
                            compareByDescending<ProvinceBreakdownItem> { it.avgPrice }
                                .thenByDescending { it.orderCount }
                    }
                )

            val partyRanking = partyAcc.entries
                .map { (key, acc) ->
                    PartyRankingItem(
                        name = key.first,
                        provinceName = key.second,
                        provinceShortName = ChinaProvinces.shortName(key.second),
                        orderCount = acc.count,
                        totalAmount = acc.amount,
                        avgPrice = if (acc.count > 0) acc.amount / acc.count else 0.0
                    )
                }
                .sortedWith(
                    when (partySortMetric) {
                        AnalyticsRankSortMetric.ORDER_COUNT ->
                            compareByDescending<PartyRankingItem> { it.orderCount }
                                .thenByDescending { it.totalAmount }
                        AnalyticsRankSortMetric.TOTAL_AMOUNT ->
                            compareByDescending<PartyRankingItem> { it.totalAmount }
                                .thenByDescending { it.orderCount }
                        AnalyticsRankSortMetric.AVG_PRICE ->
                            compareByDescending<PartyRankingItem> { it.avgPrice }
                                .thenByDescending { it.orderCount }
                    }
                )
                .take(TOP_PARTY_LIMIT)

            val buckets = buildTrendBucketsFromAcc(trendAcc, granularity, range)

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
                trendGranularity = granularity,
                statusBreakdown = statusBreakdown,
                provinceBreakdown = provinceBreakdown,
                partyRanking = partyRanking,
                totalDistinctPartyCount = partyAcc.size,
                provinceCountsInPeriod = provinceCountsMap
            )
        }

        private fun buildTrendBucketsFromAcc(
            acc: Map<Long, CountAmountAcc>,
            granularity: AnalyticsTrendGranularity,
            range: AnalyticsTimeRange
        ): List<TrendBucket> {
            val cal = BeijingTime.newCalendar(range.startMs)
            return when (granularity) {
                AnalyticsTrendGranularity.HOURLY -> {
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    val result = ArrayList<TrendBucket>(36)
                    var guard = 0
                    while (cal.timeInMillis <= range.endMs && guard < 40) {
                        val ms = cal.timeInMillis
                        val bucket = acc[BeijingTime.hourBucketKey(ms)]
                        val cnt = bucket?.count ?: 0
                        val amt = bucket?.amount ?: 0.0
                        result.add(
                            TrendBucket(
                                key = BeijingTime.formatYmdHourKey(ms),
                                axisLabel = BeijingTime.formatHourAxis(ms),
                                fullLabel = BeijingTime.formatShortDateHour(ms),
                                orderCount = cnt,
                                totalAmount = amt,
                                avgPrice = if (cnt > 0) amt / cnt else 0.0
                            )
                        )
                        cal.add(Calendar.HOUR_OF_DAY, 1)
                        guard++
                    }
                    result
                }

                AnalyticsTrendGranularity.MONTHLY -> {
                    cal.set(Calendar.DAY_OF_MONTH, 1)
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    val result = ArrayList<TrendBucket>(24)
                    var guard = 0
                    while (cal.timeInMillis <= range.endMs && guard < 36) {
                        val ms = cal.timeInMillis
                        val bucket = acc[BeijingTime.monthBucketKey(ms)]
                        val cnt = bucket?.count ?: 0
                        val amt = bucket?.amount ?: 0.0
                        val ymKey = BeijingTime.formatYm(ms)
                        result.add(
                            TrendBucket(
                                key = ymKey,
                                axisLabel = BeijingTime.formatYmShort(ms),
                                fullLabel = "${ymKey}月",
                                orderCount = cnt,
                                totalAmount = amt,
                                avgPrice = if (cnt > 0) amt / cnt else 0.0
                            )
                        )
                        cal.add(Calendar.MONTH, 1)
                        guard++
                    }
                    result
                }

                AnalyticsTrendGranularity.DAILY -> {
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    val result = ArrayList<TrendBucket>(32)
                    var guard = 0
                    while (cal.timeInMillis <= range.endMs && guard < 50) {
                        val ms = cal.timeInMillis
                        val bucket = acc[BeijingTime.dayBucketKey(ms)]
                        val cnt = bucket?.count ?: 0
                        val amt = bucket?.amount ?: 0.0
                        val ymdKey = BeijingTime.formatYmd(ms)
                        result.add(
                            TrendBucket(
                                key = ymdKey,
                                axisLabel = BeijingTime.formatMd(ms),
                                fullLabel = ymdKey,
                                orderCount = cnt,
                                totalAmount = amt,
                                avgPrice = if (cnt > 0) amt / cnt else 0.0
                            )
                        )
                        cal.add(Calendar.DAY_OF_MONTH, 1)
                        guard++
                    }
                    result
                }
            }
        }
    }
}
