package com.example.viewmodel

import com.example.data.AuthExpiredException
import com.example.data.ChinaPostTraceParser
import com.example.data.OrderRepository
import com.example.model.AnchorOrderCandidate
import com.example.model.BatchItemStatus
import com.example.model.BatchQueryOutcome
import com.example.model.BatchTimePreset
import com.example.model.BatchTimeRange
import com.example.model.BatchTrackingItem
import com.example.model.BatchTrackingTab
import com.example.model.OrderItem
import com.example.model.ProvinceScope
import com.example.model.TrackingResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SilentQuerySource {
    SINGLE_SHEET,
    BATCH_QUEUE
}

data class ActiveSilentEngineRequest(
    val nonce: Int,
    val trackingNumber: String,
    val forceFullReload: Boolean,
    val source: SilentQuerySource
)

/**
 * Shared in-memory 5-minute bounded LRU trajectory cache connecting Home single-order lookups and
 * Batch Logistics Tracking so previously queried tracking numbers resolve instantaneously.
 */
class TrackingTraceCache(
    private val ttlMs: Long = 5L * 60L * 1000L,
    private val maxEntries: Int = 400
) {
    private val lock = Any()
    private val store = LinkedHashMap<String, TrackingResult>(64, 0.75f, true)

    fun getFresh(trackingNumber: String): TrackingResult? {
        val key = trackingNumber.trim()
        if (key.isBlank()) return null
        return synchronized(lock) {
            val cached = store[key] ?: return null
            if (System.currentTimeMillis() - cached.fetchedAtMs > ttlMs) {
                store.remove(key)
                return null
            }
            cached
        }
    }

    fun put(result: TrackingResult) {
        val key = result.trackingNumber.trim()
        if (key.isBlank() || result.traces.isEmpty()) return
        synchronized(lock) {
            store[key] = result
            while (store.size > maxEntries) {
                val eldestKey = store.keys.firstOrNull() ?: break
                store.remove(eldestKey)
            }
        }
    }

    fun clear() {
        synchronized(lock) { store.clear() }
    }
}

data class BatchTrackingUiState(
    val activeProvinceScope: ProvinceScope = ProvinceScope.GUANGDONG,
    val selectedRange: BatchTimeRange? = null,
    val showCustomTimeSheet: Boolean = false,
    val showAnchorOrderSheet: Boolean = false,
    val anchorSearchQuery: String = "",
    val isSearchingAnchorOrders: Boolean = false,
    val anchorSearchStatusText: String = "",
    val anchorSearchError: String? = null,
    val anchorSearchHasExecuted: Boolean = false,
    val anchorSearchCandidates: List<AnchorOrderCandidate> = emptyList(),
    val isPreparingOrders: Boolean = false,
    val prepStatusText: String = "",
    val prepError: String? = null,
    val totalShippedInRange: Int = 0,
    val filteredOutWithoutNumberCount: Int = 0,
    val items: List<BatchTrackingItem> = emptyList(),
    val selectedTab: BatchTrackingTab = BatchTrackingTab.NO_TRACE,
    val isBatchRunning: Boolean = false,
    val activeQueryItemId: String? = null,
    val activeQueryTrackingNumber: String? = null,
    val activeQueryNonce: Int = 0,
    val activeLiveStepText: String = "",
    val queueItemIds: List<String> = emptyList()
) {
    val hasTraceItems: List<BatchTrackingItem> by lazy {
        items.filter { it.tab == BatchTrackingTab.HAS_TRACE }
    }

    val noTraceItems: List<BatchTrackingItem> by lazy {
        items.filter { it.tab == BatchTrackingTab.NO_TRACE }
    }

    val abnormalItems: List<BatchTrackingItem> by lazy {
        items.filter { it.tab == BatchTrackingTab.ABNORMAL }
    }

    val completedCount: Int by lazy {
        items.count {
            it.status == BatchItemStatus.HAS_TRACE ||
                it.status == BatchItemStatus.NO_TRACE ||
                it.status == BatchItemStatus.ABNORMAL
        }
    }

    val pendingCount: Int by lazy {
        items.count {
            it.status == BatchItemStatus.PENDING || it.status == BatchItemStatus.QUERYING
        }
    }

    val retryableCount: Int by lazy {
        items.count {
            it.status == BatchItemStatus.NO_TRACE || it.status == BatchItemStatus.ABNORMAL
        }
    }

    fun itemsForTab(tab: BatchTrackingTab): List<BatchTrackingItem> = when (tab) {
        BatchTrackingTab.HAS_TRACE -> hasTraceItems
        BatchTrackingTab.NO_TRACE -> noTraceItems
        BatchTrackingTab.ABNORMAL -> abnormalItems
    }

    fun countForTab(tab: BatchTrackingTab): Int = when (tab) {
        BatchTrackingTab.HAS_TRACE -> hasTraceItems.size
        BatchTrackingTab.NO_TRACE -> noTraceItems.size
        BatchTrackingTab.ABNORMAL -> abnormalItems.size
    }
}

class BatchTrackingCoordinator(
    private val repository: OrderRepository,
    private val sharedTraceCache: TrackingTraceCache,
    private val scope: CoroutineScope,
    private val allocateEngineNonce: () -> Int,
    private val onDispatchEngineRequest: (ActiveSilentEngineRequest?) -> Unit,
    private val onLogisticsDiscovered: (Map<String, List<String>>) -> Unit,
    private val onAuthExpired: () -> Unit
) {
    private val _uiState = MutableStateFlow(BatchTrackingUiState())
    val uiState: StateFlow<BatchTrackingUiState> = _uiState.asStateFlow()

    private var prepJob: Job? = null
    private var anchorSearchJob: Job? = null
    private var nextAdvanceJob: Job? = null
    private var bypassCacheForCurrentRun: Boolean = false
    private var forceReloadNextItem: Boolean = false
    private var lastManualSelectedOrders: List<OrderItem> = emptyList()

    fun syncProvinceScope(provinceScope: ProvinceScope) {
        val current = _uiState.value
        if (current.activeProvinceScope == provinceScope) return
        pauseBatchQuery()
        prepJob?.cancel()
        val existingRange = current.selectedRange
        if (existingRange?.preset == BatchTimePreset.SELECTED_ORDERS) {
            lastManualSelectedOrders = emptyList()
            _uiState.update {
                it.copy(
                    activeProvinceScope = provinceScope,
                    selectedRange = null,
                    items = emptyList(),
                    totalShippedInRange = 0,
                    filteredOutWithoutNumberCount = 0,
                    prepError = null
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                activeProvinceScope = provinceScope,
                items = emptyList(),
                totalShippedInRange = 0,
                filteredOutWithoutNumberCount = 0,
                prepError = null
            )
        }
        if (existingRange != null) {
            loadOrdersForRange(existingRange, forceRefresh = false)
        }
    }

    fun selectTab(tab: BatchTrackingTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openCustomTimeSheet() {
        _uiState.update { it.copy(showCustomTimeSheet = true) }
    }

    fun dismissCustomTimeSheet() {
        _uiState.update { it.copy(showCustomTimeSheet = false) }
    }

    fun openAnchorOrderSheet() {
        _uiState.update {
            it.copy(
                showAnchorOrderSheet = true,
                anchorSearchError = null
            )
        }
    }

    fun dismissAnchorOrderSheet() {
        anchorSearchJob?.cancel()
        _uiState.update {
            it.copy(
                showAnchorOrderSheet = false,
                isSearchingAnchorOrders = false,
                anchorSearchStatusText = ""
            )
        }
    }

    fun updateAnchorSearchQuery(query: String) {
        if (query.isBlank()) {
            anchorSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    anchorSearchQuery = "",
                    isSearchingAnchorOrders = false,
                    anchorSearchStatusText = "",
                    anchorSearchError = null,
                    anchorSearchHasExecuted = false,
                    anchorSearchCandidates = emptyList()
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    anchorSearchQuery = query,
                    anchorSearchError = null
                )
            }
        }
    }

    fun searchAnchorOrders(rawQuery: String = _uiState.value.anchorSearchQuery) {
        val trimmed = rawQuery.trim()
        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(anchorSearchError = "请输入寄件人、收件人姓名或物流单号")
            }
            return
        }
        anchorSearchJob?.cancel()
        _uiState.update {
            it.copy(
                anchorSearchQuery = trimmed,
                isSearchingAnchorOrders = true,
                anchorSearchStatusText = "正在查询匹配订单…",
                anchorSearchError = null,
                anchorSearchHasExecuted = true
            )
        }
        anchorSearchJob = scope.launch {
            try {
                val results = repository.searchAnchorOrders(trimmed) { progressText ->
                    _uiState.update { it.copy(anchorSearchStatusText = progressText) }
                }
                val logisticsSnapshot = repository.getCachedLogisticsSnapshot()
                if (logisticsSnapshot.isNotEmpty()) {
                    onLogisticsDiscovered(logisticsSnapshot)
                }
                _uiState.update {
                    it.copy(
                        isSearchingAnchorOrders = false,
                        anchorSearchStatusText = "",
                        anchorSearchError = null,
                        anchorSearchCandidates = results
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                _uiState.update {
                    it.copy(
                        isSearchingAnchorOrders = false,
                        anchorSearchStatusText = "",
                        anchorSearchError = "后台登录状态已过期，请返回首页重新登录后再试"
                    )
                }
                onAuthExpired()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearchingAnchorOrders = false,
                        anchorSearchStatusText = "",
                        anchorSearchError = e.message ?: "检索订单失败，请检查网络后重试"
                    )
                }
            }
        }
    }

    fun selectAnchorOrder(candidate: AnchorOrderCandidate) {
        val anchorOrder = candidate.order
        val anchorMs = anchorOrder.createTimeMs
        if (anchorMs == null) {
            _uiState.update {
                it.copy(anchorSearchError = "该订单缺少有效下单时间，无法作为排查起点")
            }
            return
        }
        anchorSearchJob?.cancel()
        val now = System.currentTimeMillis()
        val sender = anchorOrder.senderName.ifBlank { "未知" }
        val receiver = anchorOrder.receiverName.ifBlank { "未知" }
        val timeLabel = TimeFilterUtils.formatShortDateTimeMinute(anchorMs)
        val range = BatchTimeRange(
            preset = BatchTimePreset.AFTER_ORDER,
            startMs = anchorMs,
            endMs = maxOf(now, anchorMs),
            displayLabel = "自「$sender→$receiver」$timeLabel 起",
            anchorOrder = anchorOrder
        )
        _uiState.update {
            it.copy(
                showAnchorOrderSheet = false,
                isSearchingAnchorOrders = false,
                anchorSearchStatusText = "",
                anchorSearchError = null
            )
        }
        loadOrdersForRange(range, forceRefresh = false)
    }

    fun selectTimePreset(preset: BatchTimePreset) {
        if (preset == BatchTimePreset.CUSTOM) {
            openCustomTimeSheet()
            return
        }
        if (preset == BatchTimePreset.AFTER_ORDER) {
            openAnchorOrderSheet()
            return
        }
        if (preset == BatchTimePreset.SELECTED_ORDERS) {
            if (lastManualSelectedOrders.isNotEmpty()) {
                startBatchFromSelectedOrders(lastManualSelectedOrders, _uiState.value.activeProvinceScope)
            }
            return
        }
        val range = buildPresetRange(preset, System.currentTimeMillis())
        loadOrdersForRange(range, forceRefresh = false)
    }

    fun applyCustomTimeRange(startMs: Long?, endMs: Long?) {
        _uiState.update { it.copy(showCustomTimeSheet = false) }
        val now = System.currentTimeMillis()
        val rawStart = startMs ?: TimeFilterUtils.startOfDayMs(now)
        val rawEnd = endMs ?: now
        val orderedStart = minOf(rawStart, rawEnd)
        val orderedEnd = maxOf(rawStart, rawEnd)
        val boundStart = TimeFilterUtils.floorToHourMs(orderedStart)
        val boundEnd = TimeFilterUtils.ceilToHourEndMs(orderedEnd)
        val range = BatchTimeRange(
            preset = BatchTimePreset.CUSTOM,
            startMs = boundStart,
            endMs = boundEnd,
            displayLabel = "${TimeFilterUtils.formatShortDateTimeHour(boundStart)} 至 ${TimeFilterUtils.formatShortDateTimeHour(boundEnd)}"
        )
        loadOrdersForRange(range, forceRefresh = false)
    }

    fun startBatchFromSelectedOrders(
        selectedOrders: List<OrderItem>,
        provinceScope: ProvinceScope
    ) {
        val deduped = selectedOrders.distinctBy { orderSelectionKey(it) }
        if (deduped.isEmpty()) return

        pauseBatchQuery()
        prepJob?.cancel()
        lastManualSelectedOrders = deduped

        val now = System.currentTimeMillis()
        val timestamps = deduped.mapNotNull { it.createTimeMs }
        val startMs = timestamps.minOrNull() ?: now
        val endMs = timestamps.maxOrNull() ?: now
        val range = BatchTimeRange(
            preset = BatchTimePreset.SELECTED_ORDERS,
            startMs = startMs,
            endMs = maxOf(startMs, endMs),
            displayLabel = "手动选择 ${deduped.size} 单"
        )

        _uiState.update {
            it.copy(
                activeProvinceScope = provinceScope,
                selectedRange = range,
                isPreparingOrders = true,
                prepStatusText = "正在读取已选 ${deduped.size} 单的物流单号…",
                prepError = null,
                items = emptyList(),
                totalShippedInRange = deduped.size,
                filteredOutWithoutNumberCount = 0,
                selectedTab = BatchTrackingTab.NO_TRACE
            )
        }

        prepJob = scope.launch {
            try {
                val cachedMap = repository.getCachedLogisticsSnapshot()
                val missingCount = deduped.count {
                    it.id.isNotBlank() &&
                        it.listLogisticsNumbers.isEmpty() &&
                        cachedMap[it.id] == null
                }
                if (missingCount > 0) {
                    _uiState.update {
                        it.copy(prepStatusText = "正在读取订单物流单号 0/$missingCount…")
                    }
                    repository.enrichMissingLogisticsForOrders(deduped) { _, _, done, total ->
                        _uiState.update {
                            it.copy(prepStatusText = "正在读取订单物流单号 $done/$total…")
                        }
                    }
                }

                val logisticsSnapshot = repository.getCachedLogisticsSnapshot()
                if (logisticsSnapshot.isNotEmpty()) {
                    onLogisticsDiscovered(logisticsSnapshot)
                }

                val builtItems = buildBatchItems(deduped, logisticsSnapshot)
                val ordersWithNumbers = builtItems.map { it.order.id.ifBlank { it.order.orderNo } }.toSet().size
                val withoutNumberCount = (deduped.size - ordersWithNumbers).coerceAtLeast(0)

                _uiState.update {
                    it.copy(
                        isPreparingOrders = false,
                        prepStatusText = "",
                        prepError = null,
                        totalShippedInRange = deduped.size,
                        filteredOutWithoutNumberCount = withoutNumberCount,
                        items = builtItems,
                        selectedTab = BatchTrackingTab.NO_TRACE
                    )
                }

                if (builtItems.isNotEmpty()) {
                    startBatchQuery(retryAll = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                _uiState.update {
                    it.copy(
                        isPreparingOrders = false,
                        prepStatusText = "",
                        prepError = "后台登录状态已过期，请返回首页自动重新登录后再试"
                    )
                }
                onAuthExpired()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPreparingOrders = false,
                        prepStatusText = "",
                        prepError = e.message ?: "读取已选订单物流单号失败，请检查网络后重试"
                    )
                }
            }
        }
    }

    fun reloadCurrentRange() {
        val currentRange = _uiState.value.selectedRange ?: return
        if (currentRange.preset == BatchTimePreset.SELECTED_ORDERS) {
            if (lastManualSelectedOrders.isNotEmpty()) {
                startBatchFromSelectedOrders(lastManualSelectedOrders, _uiState.value.activeProvinceScope)
            }
            return
        }
        val refreshedRange = refreshRangeForReload(currentRange, System.currentTimeMillis())
        loadOrdersForRange(refreshedRange, forceRefresh = true)
    }

    private fun loadOrdersForRange(range: BatchTimeRange, forceRefresh: Boolean) {
        pauseBatchQuery()
        prepJob?.cancel()
        val provinceScope = _uiState.value.activeProvinceScope
        val provinceLabel = if (provinceScope == ProvinceScope.GUANGDONG) "广东和广西" else "非广东和广西"

        _uiState.update {
            it.copy(
                selectedRange = range,
                isPreparingOrders = true,
                prepStatusText = "正在筛选${provinceLabel}已发货订单…",
                prepError = null,
                items = emptyList(),
                totalShippedInRange = 0,
                filteredOutWithoutNumberCount = 0
            )
        }

        prepJob = scope.launch {
            try {
                val shippedOrders = repository.fetchShippedOrdersInRange(
                    startMs = range.startMs,
                    endMs = range.endMs,
                    activeProvinceScope = provinceScope,
                    forceRefresh = forceRefresh,
                    onProgress = { progressText ->
                        _uiState.update { it.copy(prepStatusText = progressText) }
                    }
                )

                if (shippedOrders.isNotEmpty()) {
                    val cachedMap = repository.getCachedLogisticsSnapshot()
                    val missingCount = shippedOrders.count {
                        it.id.isNotBlank() &&
                            it.listLogisticsNumbers.isEmpty() &&
                            cachedMap[it.id] == null
                    }
                    if (missingCount > 0) {
                        _uiState.update {
                            it.copy(prepStatusText = "正在读取订单物流单号 0/$missingCount…")
                        }
                        repository.enrichMissingLogisticsForOrders(shippedOrders) { _, _, done, total ->
                            _uiState.update {
                                it.copy(prepStatusText = "正在读取订单物流单号 $done/$total…")
                            }
                        }
                    }
                }

                val logisticsSnapshot = repository.getCachedLogisticsSnapshot()
                if (logisticsSnapshot.isNotEmpty()) {
                    onLogisticsDiscovered(logisticsSnapshot)
                }

                val builtItems = buildBatchItems(shippedOrders, logisticsSnapshot)
                val ordersWithNumbers = builtItems.map { it.order.id.ifBlank { it.order.orderNo } }.toSet().size
                val withoutNumberCount = (shippedOrders.size - ordersWithNumbers).coerceAtLeast(0)

                _uiState.update {
                    it.copy(
                        isPreparingOrders = false,
                        prepStatusText = "",
                        prepError = null,
                        totalShippedInRange = shippedOrders.size,
                        filteredOutWithoutNumberCount = withoutNumberCount,
                        items = builtItems,
                        selectedTab = BatchTrackingTab.NO_TRACE
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                _uiState.update {
                    it.copy(
                        isPreparingOrders = false,
                        prepStatusText = "",
                        prepError = "后台登录状态已过期，请返回首页自动重新登录后再试"
                    )
                }
                onAuthExpired()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPreparingOrders = false,
                        prepStatusText = "",
                        prepError = e.message ?: "筛选已发货订单失败，请检查网络后重试"
                    )
                }
            }
        }
    }

    private fun buildBatchItems(
        orders: List<OrderItem>,
        resolvedLogistics: Map<String, List<String>>
    ): List<BatchTrackingItem> {
        val result = mutableListOf<BatchTrackingItem>()
        for (order in orders) {
            val rawNumbers = order.listLogisticsNumbers.ifEmpty {
                resolvedLogistics[order.id].orEmpty()
            }
            val cleanedNumbers = rawNumbers
                .map { it.trim() }
                .filter { it.length >= 6 }
                .distinct()
            if (cleanedNumbers.isEmpty()) continue
            val orderKey = order.id.ifBlank { "${order.orderNo}_${order.createTimeText}" }
            for (trackingNo in cleanedNumbers) {
                result.add(
                    BatchTrackingItem(
                        itemId = "${orderKey}_$trackingNo",
                        order = order,
                        trackingNumber = trackingNo,
                        status = BatchItemStatus.PENDING,
                        statusDetail = "等待批量查询"
                    )
                )
            }
        }
        return result
    }

    fun startBatchQuery(retryAll: Boolean = false) {
        val current = _uiState.value
        if (current.isPreparingOrders || current.items.isEmpty()) return
        nextAdvanceJob?.cancel()
        bypassCacheForCurrentRun = retryAll
        forceReloadNextItem = retryAll

        val resetItems = if (retryAll) {
            current.items.map {
                it.copy(
                    status = BatchItemStatus.PENDING,
                    statusDetail = "等待批量查询",
                    trackingResult = null,
                    isPostalAnomaly = false
                )
            }
        } else {
            current.items
        }

        val targetIds = if (retryAll) {
            resetItems.map { it.itemId }
        } else {
            val pending = resetItems.filter { it.status == BatchItemStatus.PENDING }.map { it.itemId }
            if (pending.isNotEmpty()) pending else resetItems.map { it.itemId }
        }

        if (targetIds.isEmpty()) return

        _uiState.update {
            it.copy(
                items = resetItems,
                isBatchRunning = true,
                queueItemIds = targetIds
            )
        }
        dispatchNextInQueue()
    }

    fun retryFailedAndNoTrace() {
        val current = _uiState.value
        if (current.isPreparingOrders || current.items.isEmpty()) return
        nextAdvanceJob?.cancel()
        bypassCacheForCurrentRun = true
        forceReloadNextItem = true

        val targetIds = current.items
            .filter {
                it.status == BatchItemStatus.NO_TRACE ||
                    it.status == BatchItemStatus.ABNORMAL ||
                    it.status == BatchItemStatus.PENDING
            }
            .map { it.itemId }
        if (targetIds.isEmpty()) return

        val targetSet = targetIds.toSet()
        val updatedItems = current.items.map { item ->
            if (item.itemId in targetSet) {
                item.copy(
                    status = BatchItemStatus.PENDING,
                    statusDetail = "等待重新查询"
                )
            } else {
                item
            }
        }

        _uiState.update {
            it.copy(
                items = updatedItems,
                isBatchRunning = true,
                queueItemIds = targetIds
            )
        }
        dispatchNextInQueue()
    }

    fun querySingleItem(itemId: String) {
        val current = _uiState.value
        val target = current.items.firstOrNull { it.itemId == itemId } ?: return
        nextAdvanceJob?.cancel()
        bypassCacheForCurrentRun = true
        forceReloadNextItem = target.status == BatchItemStatus.ABNORMAL

        val updatedItems = current.items.map { item ->
            when {
                item.itemId == itemId -> item.copy(
                    status = BatchItemStatus.PENDING,
                    statusDetail = "准备静默查询…"
                )
                item.status == BatchItemStatus.QUERYING -> item.copy(
                    status = BatchItemStatus.PENDING,
                    statusDetail = "已暂停，等待继续查询"
                )
                else -> item
            }
        }

        _uiState.update {
            it.copy(
                items = updatedItems,
                isBatchRunning = true,
                queueItemIds = listOf(target.itemId)
            )
        }
        dispatchNextInQueue()
    }

    fun pauseBatchQuery() {
        nextAdvanceJob?.cancel()
        val wasActive = _uiState.value.activeQueryItemId != null || _uiState.value.isBatchRunning
        _uiState.update { state ->
            val reverted = state.items.map { item ->
                if (item.status == BatchItemStatus.QUERYING) {
                    item.copy(
                        status = BatchItemStatus.PENDING,
                        statusDetail = "已暂停，点击上方按钮可继续查询"
                    )
                } else {
                    item
                }
            }
            state.copy(
                items = reverted,
                isBatchRunning = false,
                activeQueryItemId = null,
                activeQueryTrackingNumber = null,
                activeLiveStepText = "",
                queueItemIds = emptyList()
            )
        }
        if (wasActive) {
            onDispatchEngineRequest(null)
        }
    }

    fun onWorkerProgress(nonce: Int, message: String) {
        _uiState.update { state ->
            if (state.activeQueryNonce != nonce || state.activeQueryItemId == null) return@update state
            val activeId = state.activeQueryItemId
            state.copy(
                activeLiveStepText = message,
                items = state.items.map { item ->
                    if (item.itemId == activeId && item.status == BatchItemStatus.QUERYING) {
                        item.copy(statusDetail = message)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun onWorkerOutcome(nonce: Int, outcome: BatchQueryOutcome) {
        val current = _uiState.value
        val activeId = current.activeQueryItemId ?: return
        if (current.activeQueryNonce != nonce) return
        applyOutcomeForItem(
            finishedItemId = activeId,
            outcome = outcome,
            fromCache = false,
            expectedNonce = nonce
        )
    }

    private fun applyOutcomeForItem(
        finishedItemId: String,
        outcome: BatchQueryOutcome,
        fromCache: Boolean,
        expectedNonce: Int? = null
    ) {
        val nowMs = System.currentTimeMillis()
        if (outcome is BatchQueryOutcome.HasTrace) {
            sharedTraceCache.put(outcome.result)
        }

        val anomalyReason = if (outcome is BatchQueryOutcome.HasTrace) {
            ChinaPostTraceParser.detectPostalAnomalyReason(outcome.result)
        } else {
            null
        }

        var didApply = false
        var isDoneAfterUpdate = true

        _uiState.update { state ->
            didApply = false
            isDoneAfterUpdate = true
            if (expectedNonce != null && (state.activeQueryNonce != expectedNonce || state.activeQueryItemId != finishedItemId)) {
                return@update state
            }
            if (!state.isBatchRunning && fromCache) {
                return@update state
            }

            val updatedItems = state.items.map { item ->
                if (item.itemId != finishedItemId) return@map item
                when (outcome) {
                    is BatchQueryOutcome.HasTrace -> {
                        if (anomalyReason != null) {
                            item.copy(
                                status = BatchItemStatus.ABNORMAL,
                                statusDetail = anomalyReason,
                                trackingResult = outcome.result,
                                isPostalAnomaly = true,
                                updatedAtMs = outcome.result.fetchedAtMs
                            )
                        } else {
                            item.copy(
                                status = BatchItemStatus.HAS_TRACE,
                                statusDetail = outcome.result.statusLabel,
                                trackingResult = outcome.result,
                                isPostalAnomaly = false,
                                updatedAtMs = outcome.result.fetchedAtMs
                            )
                        }
                    }

                    is BatchQueryOutcome.NoTrace -> item.copy(
                        status = BatchItemStatus.NO_TRACE,
                        statusDetail = outcome.reason,
                        trackingResult = null,
                        isPostalAnomaly = false,
                        updatedAtMs = nowMs
                    )

                    is BatchQueryOutcome.Abnormal -> item.copy(
                        status = BatchItemStatus.ABNORMAL,
                        statusDetail = outcome.reason,
                        trackingResult = null,
                        isPostalAnomaly = false,
                        updatedAtMs = nowMs
                    )
                }
            }

            val remainingQueue = state.queueItemIds.filterNot { it == finishedItemId }
            val isDone = remainingQueue.isEmpty()

            val nextTab = if (isDone && state.selectedTab == BatchTrackingTab.NO_TRACE) {
                val remainingNoTrace = updatedItems.count { it.tab == BatchTrackingTab.NO_TRACE }
                val hasTraceNow = updatedItems.count { it.tab == BatchTrackingTab.HAS_TRACE }
                if (remainingNoTrace == 0 && hasTraceNow > 0) BatchTrackingTab.HAS_TRACE else state.selectedTab
            } else {
                state.selectedTab
            }

            didApply = true
            isDoneAfterUpdate = isDone

            state.copy(
                items = updatedItems,
                queueItemIds = remainingQueue,
                isBatchRunning = !isDone,
                activeQueryItemId = null,
                activeQueryTrackingNumber = null,
                activeLiveStepText = "",
                selectedTab = nextTab
            )
        }

        if (!didApply) return

        if (isDoneAfterUpdate) {
            onDispatchEngineRequest(null)
        } else {
            nextAdvanceJob?.cancel()
            nextAdvanceJob = scope.launch {
                // Instant advance on cache hits; brief 140ms breather between live China Post queries
                delay(if (fromCache) 30L else 140L)
                dispatchNextInQueue()
            }
        }
    }

    private fun dispatchNextInQueue() {
        val current = _uiState.value
        if (!current.isBatchRunning) return
        val nextId = current.queueItemIds.firstOrNull { id ->
            current.items.any { it.itemId == id }
        }
        if (nextId == null) {
            _uiState.update {
                it.copy(
                    isBatchRunning = false,
                    activeQueryItemId = null,
                    activeQueryTrackingNumber = null,
                    activeLiveStepText = "",
                    queueItemIds = emptyList()
                )
            }
            onDispatchEngineRequest(null)
            return
        }

        val targetItem = current.items.first { it.itemId == nextId }

        // Check shared 5-min trajectory cache first unless user explicitly requested a forced re-query
        if (!bypassCacheForCurrentRun) {
            val cached = sharedTraceCache.getFresh(targetItem.trackingNumber)
            if (cached != null) {
                applyOutcomeForItem(
                    finishedItemId = targetItem.itemId,
                    outcome = BatchQueryOutcome.HasTrace(cached),
                    fromCache = true
                )
                return
            }
        }

        val nextNonce = allocateEngineNonce()
        val shouldForceReload = forceReloadNextItem
        forceReloadNextItem = false

        _uiState.update { state ->
            state.copy(
                activeQueryItemId = targetItem.itemId,
                activeQueryTrackingNumber = targetItem.trackingNumber,
                activeQueryNonce = nextNonce,
                activeLiveStepText = "正在静默连接中国邮政…",
                items = state.items.map { item ->
                    if (item.itemId == targetItem.itemId) {
                        item.copy(
                            status = BatchItemStatus.QUERYING,
                            statusDetail = "正在静默连接中国邮政…"
                        )
                    } else {
                        item
                    }
                }
            )
        }

        onDispatchEngineRequest(
            ActiveSilentEngineRequest(
                nonce = nextNonce,
                trackingNumber = targetItem.trackingNumber,
                forceFullReload = shouldForceReload,
                source = SilentQuerySource.BATCH_QUEUE
            )
        )
    }

    companion object {
        fun buildPresetRange(
            preset: BatchTimePreset,
            nowMs: Long = System.currentTimeMillis()
        ): BatchTimeRange {
            val hourMs = 60L * 60L * 1000L
            val (startMs, endMs) = when (preset) {
                BatchTimePreset.TODAY -> TimeFilterUtils.startOfDayMs(nowMs) to nowMs
                BatchTimePreset.LAST_6H -> (nowMs - 6L * hourMs) to nowMs
                BatchTimePreset.LAST_12H -> (nowMs - 12L * hourMs) to nowMs
                BatchTimePreset.LAST_24H -> (nowMs - 24L * hourMs) to nowMs
                BatchTimePreset.LAST_48H -> (nowMs - 48L * hourMs) to nowMs
                BatchTimePreset.LAST_3D -> (nowMs - 72L * hourMs) to nowMs
                BatchTimePreset.CUSTOM,
                BatchTimePreset.AFTER_ORDER,
                BatchTimePreset.SELECTED_ORDERS -> TimeFilterUtils.startOfDayMs(nowMs) to nowMs
            }
            return BatchTimeRange(
                preset = preset,
                startMs = startMs,
                endMs = endMs,
                displayLabel = "${preset.label} · ${TimeFilterUtils.formatShortDateTimeHour(startMs)} 至 现在"
            )
        }

        fun refreshRangeForReload(
            range: BatchTimeRange,
            nowMs: Long = System.currentTimeMillis()
        ): BatchTimeRange = when (range.preset) {
            BatchTimePreset.CUSTOM,
            BatchTimePreset.SELECTED_ORDERS -> range
            BatchTimePreset.AFTER_ORDER -> range.copy(endMs = maxOf(nowMs, range.startMs))
            BatchTimePreset.TODAY,
            BatchTimePreset.LAST_6H,
            BatchTimePreset.LAST_12H,
            BatchTimePreset.LAST_24H,
            BatchTimePreset.LAST_48H,
            BatchTimePreset.LAST_3D -> buildPresetRange(range.preset, nowMs)
        }
    }
}
