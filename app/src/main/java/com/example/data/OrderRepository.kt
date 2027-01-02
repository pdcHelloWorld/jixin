package com.example.data

import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.ProvinceScope
import com.example.model.ScanProgress
import com.example.util.BeijingTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.min

data class StatusQuerySpec(
    val orderStatus: String,
    val statusName: String,
    val isUnfilteredFallback: Boolean = false
)

private data class PendingQueryPlan(
    val specs: List<StatusQuerySpec>,
    val preloadedMatches: List<OrderItem> = emptyList(),
    val knownUnfilteredTotal: Int = 0
)

data class CachedScopeOrders(
    val fetchedAtMs: Long,
    val windowStartMs: Long?,
    val windowEndMs: Long?,
    val orders: List<OrderItem>
)

class OrderRepository(
    private val sessionStore: SessionStore,
    private val apiClient: OrderApiClient,
    private val snapshotCache: OrderSnapshotCache
) {
    companion object {
        const val FETCH_PAGE_SIZE = 500
        const val SOURCE_FETCH_CONCURRENCY = 4
        const val MAX_SOURCE_PAGES = 120
        const val MAX_UNFILTERED_PENDING_PAGES = 6
        const val QUICK_SHIPPED_WINDOW_MS = 48L * 60L * 60L * 1000L
        const val CACHE_TTL_MS = 3L * 60L * 1000L
        const val PREFETCH_SKIP_TTL_MS = 2L * 60L * 1000L
        const val DETAIL_CACHE_TTL_MS = 5L * 60L * 1000L
        private const val MAX_DETAIL_CACHE_ENTRIES = 80
        private const val MAX_LOGISTICS_CACHE_ENTRIES = 1200
        private const val SNAPSHOT_PERSIST_DEBOUNCE_MS = 1500L
        private const val UNFILTERED_PENDING_MAX_AGE_MS = 14L * 24L * 60L * 60L * 1000L
    }

    private val scopeCache = ConcurrentHashMap<OrderTab, CachedScopeOrders>()
    private val logisticsCacheLock = Any()
    private val logisticsCache = LinkedHashMap<String, ParsedLogistics>(256, 0.75f, true)
    private val detailCache = ConcurrentHashMap<String, com.example.model.OrderDetail>()
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var pendingPersistJob: Job? = null

    private fun getLogisticsCached(orderId: String): ParsedLogistics? {
        if (orderId.isBlank()) return null
        return synchronized(logisticsCacheLock) { logisticsCache[orderId] }
    }

    private fun hasLogisticsCached(orderId: String): Boolean {
        if (orderId.isBlank()) return false
        return synchronized(logisticsCacheLock) { logisticsCache.containsKey(orderId) }
    }

    private fun putLogisticsCached(orderId: String, value: ParsedLogistics) {
        if (orderId.isBlank()) return
        synchronized(logisticsCacheLock) {
            logisticsCache[orderId] = value
            while (logisticsCache.size > MAX_LOGISTICS_CACHE_ENTRIES) {
                val eldestKey = logisticsCache.keys.firstOrNull() ?: break
                logisticsCache.remove(eldestKey)
            }
        }
    }

    private fun putLogisticsIfAbsent(orderId: String, value: ParsedLogistics) {
        if (orderId.isBlank()) return
        synchronized(logisticsCacheLock) {
            if (!logisticsCache.containsKey(orderId)) {
                logisticsCache[orderId] = value
                while (logisticsCache.size > MAX_LOGISTICS_CACHE_ENTRIES) {
                    val eldestKey = logisticsCache.keys.firstOrNull() ?: break
                    logisticsCache.remove(eldestKey)
                }
            }
        }
    }

    private fun clearLogisticsCache() {
        synchronized(logisticsCacheLock) { logisticsCache.clear() }
    }

    private fun snapshotLogisticsForPersist(): LinkedHashMap<String, ParsedLogistics> {
        return synchronized(logisticsCacheLock) {
            LinkedHashMap(logisticsCache)
        }
    }

    private data class CachedAnalyticsRange(
        val fetchedAtMs: Long,
        val windowStartMs: Long,
        val windowEndMs: Long,
        val orders: List<OrderItem>
    )

    @Volatile
    private var analyticsRangeCache: CachedAnalyticsRange? = null

    @Volatile
    private var resolvedAwaitingSpec: StatusQuerySpec? = null

    @Volatile
    private var resolvedPreparingSpec: StatusQuerySpec? = null

    @Volatile
    private var lastEmptyPreparingProbeAtMs: Long = 0L

    @Volatile
    private var resolvedShippedSpec: StatusQuerySpec? = null

    @Volatile
    private var knownUnfilteredOrderTotal: Int = 0

    fun evictStaleConnections() {
        apiClient.evictIdleConnections()
    }

    suspend fun loadStoredSession(): StoredSession = sessionStore.loadSession()

    suspend fun loadTrackingPhoneTail(): String =
        sessionStore.loadTrackingSettings().chinaPostPhoneTail

    suspend fun saveTrackingPhoneTail(phoneTail: String): String {
        val current = sessionStore.loadTrackingSettings()
        val cleanTail = phoneTail.filter { it.isDigit() }.takeLast(4)
            .ifBlank { com.example.model.TrackingSettings.DEFAULT_CHINA_POST_PHONE_TAIL }
        sessionStore.saveTrackingSettings(
            channel = current.channel,
            chinaPostPhoneTail = cleanTail
        )
        return cleanTail
    }

    suspend fun loadCheckBetaUpdates(): Boolean = sessionStore.loadCheckBetaUpdates()

    suspend fun saveCheckBetaUpdates(enabled: Boolean) = sessionStore.saveCheckBetaUpdates(enabled)

    /**
     * Loads the persisted on-device snapshot for instant cold-start display and hydrates
     * the in-memory logistics map (while intentionally keeping network sync able to refresh).
     */
    suspend fun loadPersistedSnapshot(account: String): PersistedOrderSnapshot? {
        val snapshot = snapshotCache.load(account) ?: return null
        for ((orderId, parsed) in snapshot.logisticsByOrderId) {
            putLogisticsIfAbsent(orderId, parsed)
        }
        return snapshot
    }

    private suspend fun persistCurrentSnapshot(account: String) {
        pendingPersistJob?.cancel()
        pendingPersistJob = null
        val logisticsSnapshot = snapshotLogisticsForPersist()
        if (scopeCache.isEmpty() && logisticsSnapshot.isEmpty()) return
        snapshotCache.save(
            account = account,
            tabs = HashMap(scopeCache),
            logisticsByOrderId = logisticsSnapshot
        )
    }

    private fun scheduleDebouncedSnapshotPersist(account: String) {
        pendingPersistJob?.cancel()
        pendingPersistJob = persistScope.launch {
            delay(SNAPSHOT_PERSIST_DEBOUNCE_MS)
            val logisticsSnapshot = snapshotLogisticsForPersist()
            if (scopeCache.isEmpty() && logisticsSnapshot.isEmpty()) return@launch
            snapshotCache.save(
                account = account,
                tabs = HashMap(scopeCache),
                logisticsByOrderId = logisticsSnapshot
            )
        }
    }

    suspend fun saveSessionToken(token: String, cookies: String = "", apiPrefix: String? = null) {
        sessionStore.saveAuthToken(token, cookies, apiPrefix)
    }

    suspend fun saveCredentials(account: String, password: String) {
        sessionStore.saveCredentials(account, password)
        clearPortalWebViewAuthState()
        pendingPersistJob?.cancel()
        pendingPersistJob = null
        invalidateAllCaches()
        clearLogisticsCache()
        detailCache.clear()
        snapshotCache.clear()
    }

    suspend fun clearAuthToken() {
        sessionStore.clearToken()
        clearPortalWebViewAuthState()
        invalidateAllCaches()
    }

    fun invalidateAllCaches() {
        scopeCache.clear()
        analyticsRangeCache = null
        resolvedAwaitingSpec = null
        resolvedPreparingSpec = null
        lastEmptyPreparingProbeAtMs = 0L
        resolvedShippedSpec = null
        knownUnfilteredOrderTotal = 0
    }

    fun getCachedOrders(tab: OrderTab, maxAgeMs: Long = CACHE_TTL_MS): CachedScopeOrders? {
        val entry = scopeCache[tab] ?: return null
        if (System.currentTimeMillis() - entry.fetchedAtMs > maxAgeMs) {
            if (maxAgeMs == CACHE_TTL_MS) {
                scopeCache.remove(tab)
            }
            return null
        }
        return entry
    }

    suspend fun attemptDirectLogin(rejectedTokens: Set<String> = emptySet()): DirectLoginResult? {
        evictStaleConnections()
        val session = sessionStore.loadSession()
        val result = apiClient.tryDirectLogin(session.account, session.password) ?: return null
        if (result.token in rejectedTokens) return null
        sessionStore.saveAuthToken(
            token = result.token,
            cookies = result.cookies,
            apiPrefix = result.apiPrefix
        )
        return result
    }

    suspend fun fetchOrdersForTab(
        tab: OrderTab,
        activeProvinceScope: ProvinceScope,
        forceRefresh: Boolean,
        onProgress: (ScanProgress) -> Unit
    ): CachedScopeOrders {
        if (!forceRefresh) {
            getCachedOrders(tab)?.let { return it }
        }

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            throw AuthExpiredException("尚未登录")
        }

        val nowMs = System.currentTimeMillis()
        val windowStartMs = if (tab == OrderTab.RECENT_SHIPPED) nowMs - QUICK_SHIPPED_WINDOW_MS else null
        val windowEndMs = if (tab == OrderTab.RECENT_SHIPPED) nowMs else null

        if (forceRefresh) {
            onProgress(ScanProgress(currentPage = 1, statusText = "正在连接订单列表…"))
        }

        val queryPlan = when (tab) {
            OrderTab.PREPARING,
            OrderTab.PENDING_SHIPMENT -> resolvePendingQueryPlan(
                tab = tab,
                session = session,
                forceRefresh = forceRefresh
            )
            OrderTab.RECENT_SHIPPED -> PendingQueryPlan(specs = listOf(resolveShippedQuerySpec(session)))
        }

        val matched = mutableListOf<OrderItem>()
        val seenKeys = HashSet<String>()
        var activeScopeMatchedCount = 0
        var activeScopeAmount = 0.0

        fun acceptRow(row: OrderItem): Boolean {
            val matchesTabStatus = when (tab) {
                OrderTab.PREPARING -> row.isPreparing
                OrderTab.PENDING_SHIPMENT -> row.isAwaitingShipment
                OrderTab.RECENT_SHIPPED -> row.isShipped
            }
            if (!matchesTabStatus) return false
            if (windowStartMs != null) {
                val created = row.createTimeMs ?: return false
                if (created < windowStartMs || (windowEndMs != null && created > windowEndMs)) {
                    return false
                }
            }
            return true
        }

        fun recordRow(row: OrderItem) {
            if (!acceptRow(row)) return
            val key = row.id.ifBlank { "${row.createTimeText}_${row.senderName}_${row.receiverName}" }
            if (!seenKeys.add(key)) return
            matched.add(row)
            if (OrderJsonParser.matchesProvinceScope(row.province, activeProvinceScope)) {
                activeScopeMatchedCount++
                activeScopeAmount += row.price
            }
        }

        // Seed any preloaded matches discovered during self-calibration (deduped automatically)
        queryPlan.preloadedMatches.forEach(::recordRow)

        val scopeLabel = if (activeProvinceScope == ProvinceScope.GUANGDONG) "广东和广西" else "非广东和广西"
        val multiSpec = queryPlan.specs.size > 1

        for ((specIdx, querySpec) in queryPlan.specs.withIndex()) {
            var fetchedRows = 0
            var sourceCount = 0
            var sourcePages = 0
            var treatAsUnfiltered = querySpec.isUnfilteredFallback
            var consecutiveEmptyPendingPages = 0

            fun processPage(pageNo: Int, page: ParsedOrderPage): Boolean {
                if (page.isAuthError) {
                    throw AuthExpiredException(page.msg.ifBlank { "登录状态已过期" })
                }
                if (page.code != 1) {
                    throw IllegalStateException(page.msg.ifBlank { "订单接口返回错误" })
                }
                if (sourceCount == 0 && page.count > 0) {
                    sourceCount = page.count
                    sourcePages = ceil(sourceCount.toDouble() / FETCH_PAGE_SIZE).toInt()
                }
                fetchedRows += page.orders.size

                var pageMatchedTabCount = 0
                var pageNonPendingCount = 0
                for (row in page.orders) {
                    if (!row.isPending) {
                        pageNonPendingCount++
                    }
                    if (acceptRow(row)) {
                        pageMatchedTabCount++
                        recordRow(row)
                    }
                }

                val isPendingFamilyTab = tab != OrderTab.RECENT_SHIPPED
                if (isPendingFamilyTab && !treatAsUnfiltered) {
                    val knownTotal = maxOf(queryPlan.knownUnfilteredTotal, knownUnfilteredOrderTotal)
                    val matchesFullTable = knownTotal > 50 && sourceCount >= (knownTotal * 0.9).toInt()
                    val mostlyNonPendingLargeScan = page.orders.size >= 50 &&
                        pageNonPendingCount > page.orders.size / 2 &&
                        sourcePages > 5
                    if (matchesFullTable || mostlyNonPendingLargeScan) {
                        treatAsUnfiltered = true
                        // Evict server-ignored filter so subsequent refreshes re-calibrate cleanly
                        if (resolvedAwaitingSpec == querySpec) resolvedAwaitingSpec = null
                        if (resolvedPreparingSpec == querySpec) resolvedPreparingSpec = null
                    }
                }

                if (isPendingFamilyTab && treatAsUnfiltered) {
                    if (pageMatchedTabCount == 0) {
                        consecutiveEmptyPendingPages++
                    } else {
                        consecutiveEmptyPendingPages = 0
                    }
                }

                val specSuffix = if (multiSpec) " (${specIdx + 1}/${queryPlan.specs.size})" else ""
                val displayTotalPages = if (isPendingFamilyTab && treatAsUnfiltered) {
                    min(
                        if (sourcePages > 0) sourcePages else MAX_UNFILTERED_PENDING_PAGES,
                        MAX_UNFILTERED_PENDING_PAGES
                    )
                } else {
                    sourcePages
                }
                val totalPagesLabel = if (displayTotalPages > 0) "$displayTotalPages" else "?"
                val progressPrefix = if (isPendingFamilyTab && treatAsUnfiltered) {
                    "正在扫描近期订单"
                } else {
                    "正在扫描"
                }
                onProgress(
                    ScanProgress(
                        currentPage = pageNo,
                        totalPages = displayTotalPages,
                        matchedCount = activeScopeMatchedCount,
                        totalAmount = activeScopeAmount,
                        statusText = "$progressPrefix $pageNo/$totalPagesLabel 页$specSuffix · $scopeLabel $activeScopeMatchedCount 单"
                    )
                )

                if (page.orders.isEmpty()) return true
                if (sourceCount > 0 && fetchedRows >= sourceCount) return true
                if (page.orders.size < FETCH_PAGE_SIZE) return true

                if (windowStartMs != null) {
                    val oldestCreatedAt = page.orders.lastOrNull()?.createTimeMs
                    if (oldestCreatedAt != null && oldestCreatedAt < windowStartMs) {
                        return true
                    }
                }

                if (isPendingFamilyTab && treatAsUnfiltered) {
                    if (pageNo >= MAX_UNFILTERED_PENDING_PAGES) return true
                    if (consecutiveEmptyPendingPages >= 2) return true
                    if (pageMatchedTabCount == 0) {
                        val oldestCreatedAt = page.orders.lastOrNull()?.createTimeMs
                        if (oldestCreatedAt != null && oldestCreatedAt < nowMs - UNFILTERED_PENDING_MAX_AGE_MS) {
                            return true
                        }
                    }
                }
                return false
            }

            coroutineContext.ensureActive()
            if (specIdx == 0) {
                onProgress(ScanProgress(currentPage = 1, statusText = "正在连接订单列表…"))
            }
            val firstPage = apiClient.fetchOrderListPage(
                pageNo = 1,
                pageSize = FETCH_PAGE_SIZE,
                orderStatus = querySpec.orderStatus,
                statusName = querySpec.statusName,
                token = session.token,
                cookies = session.cookies,
                apiPrefix = session.apiPrefix
            )
            var shouldStop = processPage(1, firstPage)

            var nextBatchStart = 2
            while (!shouldStop) {
                val maxPagesForSpec = if (tab != OrderTab.RECENT_SHIPPED && treatAsUnfiltered) {
                    min(
                        if (sourcePages > 0) sourcePages else MAX_UNFILTERED_PENDING_PAGES,
                        MAX_UNFILTERED_PENDING_PAGES
                    )
                } else {
                    if (sourcePages > 0) min(sourcePages, MAX_SOURCE_PAGES) else MAX_SOURCE_PAGES
                }
                if (nextBatchStart > maxPagesForSpec) break

                coroutineContext.ensureActive()
                val batchConcurrency = if (tab != OrderTab.RECENT_SHIPPED && treatAsUnfiltered) {
                    2
                } else {
                    SOURCE_FETCH_CONCURRENCY
                }
                val batchEnd = min(nextBatchStart + batchConcurrency - 1, maxPagesForSpec)
                val pagesToFetch = (nextBatchStart..batchEnd).toList()

                val batchResults = coroutineScope {
                    pagesToFetch.map { pageNo ->
                        async {
                            pageNo to apiClient.fetchOrderListPage(
                                pageNo = pageNo,
                                pageSize = FETCH_PAGE_SIZE,
                                orderStatus = querySpec.orderStatus,
                                statusName = querySpec.statusName,
                                token = session.token,
                                cookies = session.cookies,
                                apiPrefix = session.apiPrefix
                            )
                        }
                    }.awaitAll()
                }

                for ((pageNo, page) in batchResults) {
                    if (processPage(pageNo, page)) {
                        shouldStop = true
                        break
                    }
                }
                nextBatchStart = batchEnd + 1
            }
        }

        // Deduplicate by order ID while preserving server newest-first order
        val deduped = LinkedHashMap<String, OrderItem>(matched.size)
        for (item in matched) {
            val key = item.id.ifBlank { "${item.createTimeText}_${item.senderName}_${item.receiverName}" }
            if (!deduped.containsKey(key)) {
                deduped[key] = item
            }
        }

        val sortedOrders = deduped.values.sortedByDescending { it.createTimeMs ?: 0L }
        val cached = CachedScopeOrders(
            fetchedAtMs = System.currentTimeMillis(),
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            orders = sortedOrders
        )
        scopeCache[tab] = cached
        persistCurrentSnapshot(session.account)
        return cached
    }

    /**
     * Fetches all shipped orders within an arbitrary [startMs, endMs] time range filtered by
     * [activeProvinceScope]. Reuses the RECENT_SHIPPED cache when the requested range is fully
     * covered, and otherwise scans shipped pages from the backend until oldestCreatedAt < startMs.
     */
    suspend fun fetchShippedOrdersInRange(
        startMs: Long,
        endMs: Long,
        activeProvinceScope: ProvinceScope,
        forceRefresh: Boolean = false,
        onProgress: (String) -> Unit
    ): List<OrderItem> {
        val scopeLabel = if (activeProvinceScope == ProvinceScope.GUANGDONG) "广东和广西" else "非广东和广西"
        if (!forceRefresh) {
            val cached = getCachedOrders(OrderTab.RECENT_SHIPPED)
            if (cached != null &&
                cached.windowStartMs != null &&
                startMs >= cached.windowStartMs &&
                (cached.windowEndMs == null || endMs <= cached.windowEndMs + 60_000L)
            ) {
                return cached.orders.filter { row ->
                    val created = row.createTimeMs ?: return@filter false
                    row.isShipped &&
                        created in startMs..endMs &&
                        OrderJsonParser.matchesProvinceScope(row.province, activeProvinceScope)
                }
            }
        }

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            throw AuthExpiredException("尚未登录")
        }

        val querySpec = resolveShippedQuerySpec(session)
        val matched = mutableListOf<OrderItem>()
        var fetchedRows = 0
        var sourceCount = 0
        var sourcePages = 0

        fun processPage(pageNo: Int, page: ParsedOrderPage): Boolean {
            if (page.isAuthError) {
                throw AuthExpiredException(page.msg.ifBlank { "登录状态已过期" })
            }
            if (page.code != 1) {
                throw IllegalStateException(page.msg.ifBlank { "订单接口返回错误" })
            }
            if (sourceCount == 0 && page.count > 0) {
                sourceCount = page.count
                sourcePages = ceil(sourceCount.toDouble() / FETCH_PAGE_SIZE).toInt()
            }
            fetchedRows += page.orders.size

            for (row in page.orders) {
                if (!row.isShipped) continue
                val created = row.createTimeMs ?: continue
                if (created in startMs..endMs &&
                    OrderJsonParser.matchesProvinceScope(row.province, activeProvinceScope)
                ) {
                    matched.add(row)
                }
            }

            val totalPagesLabel = if (sourcePages > 0) "$sourcePages" else "?"
            onProgress("正在扫描已发货订单 $pageNo/$totalPagesLabel 页 · $scopeLabel ${matched.size} 单")

            if (page.orders.isEmpty()) return true
            if (sourceCount > 0 && fetchedRows >= sourceCount) return true
            if (page.orders.size < FETCH_PAGE_SIZE) return true

            val oldestCreatedAt = page.orders.lastOrNull()?.createTimeMs
            if (oldestCreatedAt != null && oldestCreatedAt < startMs) {
                return true
            }
            return false
        }

        coroutineContext.ensureActive()
        onProgress("正在连接后台获取${scopeLabel}已发货订单…")
        val firstPage = apiClient.fetchOrderListPage(
            pageNo = 1,
            pageSize = FETCH_PAGE_SIZE,
            orderStatus = querySpec.orderStatus,
            statusName = querySpec.statusName,
            token = session.token,
            cookies = session.cookies,
            apiPrefix = session.apiPrefix
        )
        var shouldStop = processPage(1, firstPage)

        var nextBatchStart = 2
        while (!shouldStop && nextBatchStart <= MAX_SOURCE_PAGES) {
            coroutineContext.ensureActive()
            val maxKnown = if (sourcePages > 0) sourcePages else MAX_SOURCE_PAGES
            val batchEnd = min(
                min(nextBatchStart + SOURCE_FETCH_CONCURRENCY - 1, maxKnown),
                MAX_SOURCE_PAGES
            )
            val pagesToFetch = (nextBatchStart..batchEnd).toList()
            val batchResults = coroutineScope {
                pagesToFetch.map { pageNo ->
                    async {
                        pageNo to apiClient.fetchOrderListPage(
                            pageNo = pageNo,
                            pageSize = FETCH_PAGE_SIZE,
                            orderStatus = querySpec.orderStatus,
                            statusName = querySpec.statusName,
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }
                }.awaitAll()
            }
            for ((pageNo, page) in batchResults) {
                if (processPage(pageNo, page)) {
                    shouldStop = true
                    break
                }
            }
            nextBatchStart = batchEnd + 1
        }

        val deduped = LinkedHashMap<String, OrderItem>(matched.size)
        for (item in matched) {
            val key = item.id.ifBlank { "${item.createTimeText}_${item.senderName}_${item.receiverName}" }
            if (!deduped.containsKey(key)) {
                deduped[key] = item
            }
        }
        return deduped.values.sortedByDescending { it.createTimeMs ?: 0L }
    }

    /**
     * Searches orders across all statuses by sender name, receiver name, logistics tracking number,
     * or order number so the user can pick an anchor order for "自某个订单之后" batch logistics tracking.
     */
    suspend fun searchAnchorOrders(
        rawQuery: String,
        onProgress: (String) -> Unit
    ): List<com.example.model.AnchorOrderCandidate> {
        val query = rawQuery.trim()
        if (query.isBlank()) return emptyList()

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            throw AuthExpiredException("尚未登录")
        }

        val resultsByKey = LinkedHashMap<String, com.example.model.AnchorOrderCandidate>()
        fun orderKey(order: OrderItem): String =
            order.id.ifBlank { "${order.orderNo}_${order.createTimeText}_${order.senderName}_${order.receiverName}" }

        fun knownTrackingFor(order: OrderItem): List<String> =
            (order.listLogisticsNumbers + getLogisticsCached(order.id)?.numbers.orEmpty())
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()

        fun matchOrderLocally(order: OrderItem): com.example.model.AnchorOrderCandidate? {
            val trackingNos = knownTrackingFor(order)
            val matchedSender = order.senderName.contains(query, ignoreCase = true)
            val matchedReceiver = order.receiverName.contains(query, ignoreCase = true)
            val matchedTracking = trackingNos.any { it.contains(query, ignoreCase = true) }
            val matchedOrderNo = order.orderNo.contains(query, ignoreCase = true)
            if (!matchedSender && !matchedReceiver && !matchedTracking && !matchedOrderNo) {
                return null
            }
            val reason = when {
                matchedTracking -> "匹配物流号"
                matchedSender && matchedReceiver -> "匹配寄/收件人"
                matchedSender -> "匹配寄件人"
                matchedReceiver -> "匹配收件人"
                else -> "匹配订单号"
            }
            return com.example.model.AnchorOrderCandidate(
                order = order,
                matchedTrackingNumbers = trackingNos,
                matchReason = reason
            )
        }

        fun recordCandidate(candidate: com.example.model.AnchorOrderCandidate) {
            val key = orderKey(candidate.order)
            val existing = resultsByKey[key]
            if (existing == null || existing.matchedTrackingNumbers.isEmpty() && candidate.matchedTrackingNumbers.isNotEmpty()) {
                resultsByKey[key] = candidate
            }
        }

        val looksLikeCode = query.length >= 4 && query.all { it.isLetterOrDigit() || it == '-' || it == '_' }

        // 1) If query looks like a tracking/order code, try direct server-side lookup first (instant across all history)
        if (looksLikeCode) {
            coroutineContext.ensureActive()
            onProgress("正在按物流号/订单号精准检索后台…")
            val byTrackingPage = runCatching {
                apiClient.fetchOrderListPage(
                    pageNo = 1,
                    pageSize = 30,
                    orderStatus = "",
                    statusName = "",
                    token = session.token,
                    cookies = session.cookies,
                    apiPrefix = session.apiPrefix,
                    outDeliveNo = query
                )
            }.getOrNull()
            if (byTrackingPage?.isAuthError == true) {
                throw AuthExpiredException(byTrackingPage.msg.ifBlank { "登录状态已过期" })
            }
            if (byTrackingPage != null &&
                byTrackingPage.code == 1 &&
                byTrackingPage.orders.isNotEmpty() &&
                isTrulyServerFiltered(byTrackingPage, knownUnfilteredOrderTotal) &&
                byTrackingPage.count in 1..60
            ) {
                val subset = byTrackingPage.orders.take(15)
                runCatching {
                    enrichMissingLogisticsForOrders(subset) { _, _, _, _ -> }
                }
                for (order in subset) {
                    val trackingNos = knownTrackingFor(order)
                    recordCandidate(
                        com.example.model.AnchorOrderCandidate(
                            order = order,
                            matchedTrackingNumbers = trackingNos.ifEmpty { listOf(query) },
                            matchReason = "匹配物流号"
                        )
                    )
                }
            }

            if (resultsByKey.isEmpty() && query.length >= 8) {
                val byOrderNoPage = runCatching {
                    apiClient.fetchOrderListPage(
                        pageNo = 1,
                        pageSize = 20,
                        orderStatus = "",
                        statusName = "",
                        token = session.token,
                        cookies = session.cookies,
                        apiPrefix = session.apiPrefix,
                        orderNo = query
                    )
                }.getOrNull()
                if (byOrderNoPage?.isAuthError == true) {
                    throw AuthExpiredException(byOrderNoPage.msg.ifBlank { "登录状态已过期" })
                }
                if (byOrderNoPage != null &&
                    byOrderNoPage.code == 1 &&
                    byOrderNoPage.orders.isNotEmpty() &&
                    isTrulyServerFiltered(byOrderNoPage, knownUnfilteredOrderTotal) &&
                    byOrderNoPage.count in 1..30
                ) {
                    val subset = byOrderNoPage.orders.take(15)
                    runCatching {
                        enrichMissingLogisticsForOrders(subset) { _, _, _, _ -> }
                    }
                    for (order in subset) {
                        recordCandidate(
                            com.example.model.AnchorOrderCandidate(
                                order = order,
                                matchedTrackingNumbers = knownTrackingFor(order),
                                matchReason = "匹配订单号"
                            )
                        )
                    }
                }
            }

            // Direct exact code hit resolved immediately
            if (resultsByKey.isNotEmpty() && query.length >= 8) {
                return resultsByKey.values.sortedByDescending { it.order.createTimeMs ?: 0L }
            }
        }

        // 2) Check in-memory / snapshot caches immediately (covers cached logistics tails & recent tabs)
        for (cachedScope in scopeCache.values) {
            for (order in cachedScope.orders) {
                matchOrderLocally(order)?.let(::recordCandidate)
            }
        }
        analyticsRangeCache?.orders?.forEach { order ->
            matchOrderLocally(order)?.let(::recordCandidate)
        }

        // 3) Scan recent unfiltered backend pages (up to 90 days / 16 pages at 500/page) for sender/receiver/cached tracking
        val maxSearchPages = 16
        val maxResultsCap = 40
        val lookbackCutoffMs = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
        var fetchedRows = 0
        var sourceCount = 0
        var sourcePages = 0

        fun processSearchPage(pageNo: Int, page: ParsedOrderPage): Boolean {
            if (page.isAuthError) {
                throw AuthExpiredException(page.msg.ifBlank { "登录状态已过期" })
            }
            if (page.code != 1) {
                throw IllegalStateException(page.msg.ifBlank { "订单接口返回错误" })
            }
            if (sourceCount == 0 && page.count > 0) {
                sourceCount = page.count
                knownUnfilteredOrderTotal = maxOf(knownUnfilteredOrderTotal, sourceCount)
                sourcePages = ceil(sourceCount.toDouble() / FETCH_PAGE_SIZE).toInt()
            }
            fetchedRows += page.orders.size

            for (row in page.orders) {
                matchOrderLocally(row)?.let(::recordCandidate)
            }

            val oldestCreatedAt = page.orders.lastOrNull()?.createTimeMs
            val datePart = oldestCreatedAt?.let { "（扫至 ${BeijingTime.formatMd(it)}）" }.orEmpty()
            onProgress("正在检索近期订单 第 $pageNo 页$datePart · 已找到 ${resultsByKey.size} 单")

            if (page.orders.isEmpty()) return true
            if (sourceCount > 0 && fetchedRows >= sourceCount) return true
            if (page.orders.size < FETCH_PAGE_SIZE) return true
            if (resultsByKey.size >= maxResultsCap) return true
            if (oldestCreatedAt != null && oldestCreatedAt < lookbackCutoffMs) return true
            return false
        }

        coroutineContext.ensureActive()
        onProgress("正在检索近期订单…")
        val firstPage = apiClient.fetchOrderListPage(
            pageNo = 1,
            pageSize = FETCH_PAGE_SIZE,
            orderStatus = "",
            statusName = "",
            token = session.token,
            cookies = session.cookies,
            apiPrefix = session.apiPrefix
        )
        var shouldStop = processSearchPage(1, firstPage)

        var nextBatchStart = 2
        while (!shouldStop && nextBatchStart <= maxSearchPages) {
            coroutineContext.ensureActive()
            val maxKnown = if (sourcePages > 0) sourcePages else maxSearchPages
            val batchEnd = min(
                min(nextBatchStart + SOURCE_FETCH_CONCURRENCY - 1, maxKnown),
                maxSearchPages
            )
            val pagesToFetch = (nextBatchStart..batchEnd).toList()
            val batchResults = coroutineScope {
                pagesToFetch.map { pageNo ->
                    async {
                        pageNo to apiClient.fetchOrderListPage(
                            pageNo = pageNo,
                            pageSize = FETCH_PAGE_SIZE,
                            orderStatus = "",
                            statusName = "",
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }
                }.awaitAll()
            }
            for ((pageNo, page) in batchResults) {
                if (processSearchPage(pageNo, page)) {
                    shouldStop = true
                    break
                }
            }
            nextBatchStart = batchEnd + 1
        }

        return resultsByKey.values.sortedByDescending { it.order.createTimeMs ?: 0L }
    }

    /**
     * Fetches ALL orders across ALL order statuses (待发货, 准备中, 已发货, 已完成, 待付款, 已取消, etc.)
     * within [startMs, endMs] for Data Analytics.
     *
     * Caches the widest recently fetched window in memory so switching regions (全部 / 广东省 /
     * 非广东省 / 任意省份) or narrowing date presets resolves instantaneously with zero network delay.
     */
    fun getCachedAnalyticsOrdersInRange(startMs: Long, endMs: Long): List<OrderItem>? {
        val cached = analyticsRangeCache ?: return null
        if (System.currentTimeMillis() - cached.fetchedAtMs > CACHE_TTL_MS) return null
        if (startMs < cached.windowStartMs || endMs > cached.windowEndMs + 60_000L) return null
        return cached.orders.filter { row ->
            val created = row.createTimeMs ?: return@filter false
            created in startMs..endMs
        }
    }

    suspend fun fetchAllStatusOrdersInRange(
        startMs: Long,
        endMs: Long,
        forceRefresh: Boolean = false,
        onProgress: (com.example.model.AnalyticsScanProgress) -> Unit
    ): Pair<List<OrderItem>, Long> {
        val nowMs = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = analyticsRangeCache
            if (cached != null &&
                nowMs - cached.fetchedAtMs <= CACHE_TTL_MS &&
                startMs >= cached.windowStartMs &&
                endMs <= cached.windowEndMs + 60_000L
            ) {
                val sliced = cached.orders.filter { row ->
                    val created = row.createTimeMs ?: return@filter false
                    created in startMs..endMs
                }
                return sliced to cached.fetchedAtMs
            }
        }

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            throw AuthExpiredException("尚未登录")
        }

        val maxAnalyticsPages = 400
        val matched = mutableListOf<OrderItem>()
        var fetchedRows = 0
        var sourceCount = 0
        var sourcePages = 0
        var newestAnchorMs = maxOf(endMs, nowMs)
        var lastKnownProgress: Float? = null
        var lastReachedDate = ""
        val spanMs = (endMs - startMs).coerceAtLeast(0L)
        fun formatReachedDate(tsMs: Long): String = when {
            spanMs <= 48L * 60L * 60L * 1000L -> BeijingTime.formatShortDateMinute(tsMs)
            spanMs > 120L * 24L * 60L * 60L * 1000L -> BeijingTime.formatYmdShort(tsMs)
            else -> BeijingTime.formatMd(tsMs)
        }

        fun estimateProgress(pageNo: Int, oldestCreatedAt: Long?, done: Boolean): Float? {
            if (done) return 1f
            val timeFrac = oldestCreatedAt?.let { oldest ->
                val span = (newestAnchorMs - startMs).coerceAtLeast(1L)
                ((newestAnchorMs - oldest).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            }
            val pageFrac = if (sourcePages > 0) {
                (pageNo.toFloat() / sourcePages.toFloat()).coerceIn(0f, 1f)
            } else null
            val raw = listOfNotNull(timeFrac, pageFrac).maxOrNull() ?: return lastKnownProgress
            val clamped = raw.coerceIn(0.05f, 0.98f)
            return if (lastKnownProgress != null) maxOf(lastKnownProgress!!, clamped) else clamped
        }

        fun processPage(pageNo: Int, page: ParsedOrderPage): Boolean {
            if (page.isAuthError) {
                throw AuthExpiredException(page.msg.ifBlank { "登录状态已过期" })
            }
            if (page.code != 1) {
                throw IllegalStateException(page.msg.ifBlank { "订单接口返回错误" })
            }
            if (pageNo == 1) {
                page.orders.firstOrNull()?.createTimeMs?.let { firstTs ->
                    newestAnchorMs = maxOf(firstTs, startMs + 1L)
                }
            }
            if (sourceCount == 0 && page.count > 0) {
                sourceCount = page.count
                knownUnfilteredOrderTotal = maxOf(knownUnfilteredOrderTotal, sourceCount)
                sourcePages = ceil(sourceCount.toDouble() / FETCH_PAGE_SIZE).toInt()
            }
            fetchedRows += page.orders.size

            for (row in page.orders) {
                val created = row.createTimeMs ?: continue
                if (created in startMs..endMs) {
                    matched.add(row)
                }
            }

            val oldestCreatedAt = page.orders.lastOrNull()?.createTimeMs
            if (oldestCreatedAt != null) {
                lastReachedDate = formatReachedDate(oldestCreatedAt)
            }

            val willStop = page.orders.isEmpty() ||
                (sourceCount > 0 && fetchedRows >= sourceCount) ||
                page.orders.size < FETCH_PAGE_SIZE ||
                (oldestCreatedAt != null && oldestCreatedAt < startMs)

            val estProgress = estimateProgress(pageNo, oldestCreatedAt, done = willStop)
            lastKnownProgress = estProgress

            val datePart = if (lastReachedDate.isNotBlank()) " · 扫至 $lastReachedDate" else ""
            val statusText = if (willStop) {
                "采集完成，正在汇总 ${matched.size} 单统计数据…"
            } else {
                "第 $pageNo 页$datePart · 已采集 ${matched.size} 单"
            }
            onProgress(
                com.example.model.AnalyticsScanProgress(
                    statusText = statusText,
                    scannedPages = pageNo,
                    totalPages = sourcePages,
                    collectedCount = matched.size,
                    reachedDateLabel = lastReachedDate,
                    progressFraction = estProgress
                )
            )
            return willStop
        }

        coroutineContext.ensureActive()
        onProgress(
            com.example.model.AnalyticsScanProgress(
                statusText = "正在连接后台采集全状态订单…",
                progressFraction = null
            )
        )
        val firstPage = apiClient.fetchOrderListPage(
            pageNo = 1,
            pageSize = FETCH_PAGE_SIZE,
            orderStatus = "",
            statusName = "",
            token = session.token,
            cookies = session.cookies,
            apiPrefix = session.apiPrefix
        )
        var shouldStop = processPage(1, firstPage)

        var nextBatchStart = 2
        while (!shouldStop && nextBatchStart <= maxAnalyticsPages) {
            coroutineContext.ensureActive()
            val maxKnown = if (sourcePages > 0) sourcePages else maxAnalyticsPages
            val batchEnd = min(
                min(nextBatchStart + SOURCE_FETCH_CONCURRENCY - 1, maxKnown),
                maxAnalyticsPages
            )
            val pagesToFetch = (nextBatchStart..batchEnd).toList()

            // Immediately inform UI which pages are being requested in this parallel batch
            val datePart = if (lastReachedDate.isNotBlank()) " · 扫至 $lastReachedDate" else ""
            val batchRangeText = if (nextBatchStart == batchEnd) "第 $nextBatchStart 页" else "第 $nextBatchStart~$batchEnd 页"
            onProgress(
                com.example.model.AnalyticsScanProgress(
                    statusText = "正在读取$batchRangeText$datePart · 已采集 ${matched.size} 单",
                    scannedPages = nextBatchStart - 1,
                    totalPages = sourcePages,
                    collectedCount = matched.size,
                    reachedDateLabel = lastReachedDate,
                    progressFraction = lastKnownProgress
                )
            )

            val batchResults = coroutineScope {
                pagesToFetch.map { pageNo ->
                    async {
                        pageNo to apiClient.fetchOrderListPage(
                            pageNo = pageNo,
                            pageSize = FETCH_PAGE_SIZE,
                            orderStatus = "",
                            statusName = "",
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }
                }.awaitAll()
            }
            for ((pageNo, page) in batchResults) {
                if (processPage(pageNo, page)) {
                    shouldStop = true
                    break
                }
            }
            nextBatchStart = batchEnd + 1
        }

        val deduped = LinkedHashMap<String, OrderItem>(matched.size)
        for (item in matched) {
            val key = item.id.ifBlank { "${item.createTimeText}_${item.senderName}_${item.receiverName}_${item.price}" }
            if (!deduped.containsKey(key)) {
                deduped[key] = item
            }
        }
        val sorted = deduped.values.sortedByDescending { it.createTimeMs ?: 0L }
        val fetchedAt = System.currentTimeMillis()

        // Preserve wider fresh cache if current query is a narrower sub-window and not forced
        val prev = analyticsRangeCache
        val shouldReplaceCache = forceRefresh ||
            prev == null ||
            fetchedAt - prev.fetchedAtMs > CACHE_TTL_MS ||
            startMs <= prev.windowStartMs ||
            endMs >= prev.windowEndMs
        if (shouldReplaceCache) {
            analyticsRangeCache = CachedAnalyticsRange(
                fetchedAtMs = fetchedAt,
                windowStartMs = startMs,
                windowEndMs = endMs,
                orders = sorted
            )
        }
        return sorted to fetchedAt
    }

    /**
     * Verifies that a backend filter probe genuinely narrowed the dataset instead of being silently
     * ignored by the server (which returns the entire unfiltered table and can false-positive when
     * the top 20 newest orders all happen to share the target status).
     */
    private fun isTrulyServerFiltered(probe: ParsedOrderPage, unfilteredTotal: Int): Boolean {
        if (probe.code != 1) return false
        if (probe.count == 0 && probe.orders.isEmpty()) return true
        if (unfilteredTotal > 50 && probe.count >= (unfilteredTotal * 0.9).toInt()) {
            return false
        }
        if (unfilteredTotal == 0 && probe.count > 10_000) {
            return false
        }
        return true
    }

    /**
     * Resolves the backend filter query for "已发货" matching userscript ADDRESS_SHIPPED_FILTERS.
     */
    private suspend fun resolveShippedQuerySpec(session: StoredSession): StatusQuerySpec {
        resolvedShippedSpec?.let { return it }
        val candidates = listOf(
            StatusQuerySpec(orderStatus = "3", statusName = ""),
            StatusQuerySpec(orderStatus = "", statusName = "已发货")
        )
        val knownTotal = knownUnfilteredOrderTotal
        for (candidate in candidates) {
            val probe = apiClient.fetchOrderListPage(
                pageNo = 1,
                pageSize = 20,
                orderStatus = candidate.orderStatus,
                statusName = candidate.statusName,
                token = session.token,
                cookies = session.cookies,
                apiPrefix = session.apiPrefix
            )
            if (probe.isAuthError) {
                throw AuthExpiredException(probe.msg.ifBlank { "登录已失效" })
            }
            if (probe.code == 1 &&
                probe.orders.isNotEmpty() &&
                probe.orders.all { it.isShipped } &&
                (knownTotal == 0 || probe.count < knownTotal)
            ) {
                resolvedShippedSpec = candidate
                return candidate
            }
        }
        return candidates.first().also { resolvedShippedSpec = it }
    }

    /**
     * Self-calibrates the backend filter parameters for BOTH "待发货" and "准备中" orders with minimal
     * lightweight probes (2–3 requests) while verifying each candidate's total count against the
     * unfiltered order count so server-ignored parameters can never trigger a full-table scan.
     */
    private suspend fun resolvePendingQueryPlan(
        tab: OrderTab,
        session: StoredSession,
        forceRefresh: Boolean
    ): PendingQueryPlan {
        val cachedAwaiting = resolvedAwaitingSpec
        val cachedPreparing = resolvedPreparingSpec
        val nowMs = System.currentTimeMillis()

        when (tab) {
            OrderTab.PENDING_SHIPMENT -> {
                if (cachedAwaiting != null) {
                    return PendingQueryPlan(
                        specs = listOf(cachedAwaiting),
                        knownUnfilteredTotal = knownUnfilteredOrderTotal
                    )
                }
            }
            OrderTab.PREPARING -> {
                if (cachedPreparing != null) {
                    return PendingQueryPlan(
                        specs = listOf(cachedPreparing),
                        knownUnfilteredTotal = knownUnfilteredOrderTotal
                    )
                }
                if (!forceRefresh && nowMs - lastEmptyPreparingProbeAtMs < 60_000L) {
                    return PendingQueryPlan(
                        specs = emptyList(),
                        knownUnfilteredTotal = knownUnfilteredOrderTotal
                    )
                }
            }
            OrderTab.RECENT_SHIPPED -> {
                return PendingQueryPlan(specs = listOf(resolveShippedQuerySpec(session)))
            }
        }

        val preloadedMatches = mutableListOf<OrderItem>()
        var awaitingSpec = cachedAwaiting
        var preparingSpec = cachedPreparing
        var sawEmptyAwaitingFilter = false
        var sawEmptyPreparingFilter = false
        var sawPreparingInRecent = false

        // 1) Lightweight parallel probe: awaiting ("order_status=2" if unknown) + preparing ("status_name=准备中")
        // + one recent unfiltered page (pageSize=100) which reveals both unfiltered total count and exact orderStatusCode.
        val probeAwaitingCandidate = if (awaitingSpec == null) {
            StatusQuerySpec(orderStatus = "2", statusName = "")
        } else null
        val probePreparingCandidate = if (preparingSpec == null) {
            StatusQuerySpec(orderStatus = "", statusName = "准备中")
        } else null

        suspend fun probeSafe(block: suspend () -> ParsedOrderPage): Pair<ParsedOrderPage?, Throwable?> {
            return try {
                block() to null
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                null to t
            }
        }

        val (awaitingOutcome, preparingOutcome, unfilteredOutcome) = coroutineScope {
            val awaitingDef = probeAwaitingCandidate?.let { cand ->
                async {
                    probeSafe {
                        apiClient.fetchOrderListPage(
                            pageNo = 1,
                            pageSize = 20,
                            orderStatus = cand.orderStatus,
                            statusName = cand.statusName,
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }
                }
            }
            val preparingDef = probePreparingCandidate?.let { cand ->
                async {
                    probeSafe {
                        apiClient.fetchOrderListPage(
                            pageNo = 1,
                            pageSize = 20,
                            orderStatus = cand.orderStatus,
                            statusName = cand.statusName,
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }
                }
            }
            val unfilteredDef = async {
                probeSafe {
                    apiClient.fetchOrderListPage(
                        pageNo = 1,
                        pageSize = 100,
                        orderStatus = "",
                        statusName = "",
                        token = session.token,
                        cookies = session.cookies,
                        apiPrefix = session.apiPrefix
                    )
                }
            }
            Triple(awaitingDef?.await(), preparingDef?.await(), unfilteredDef.await())
        }
        coroutineContext.ensureActive()

        val awaitingProbe = awaitingOutcome?.first
        val preparingProbe = preparingOutcome?.first
        val unfilteredProbe = unfilteredOutcome.first

        // If every launched probe failed due to network/transport errors, propagate the error immediately
        val allProbesFailed = (probeAwaitingCandidate == null || awaitingProbe == null) &&
            (probePreparingCandidate == null || preparingProbe == null) &&
            unfilteredProbe == null
        if (allProbesFailed) {
            throw (unfilteredOutcome.second
                ?: awaitingOutcome?.second
                ?: preparingOutcome?.second
                ?: IOException("无法连接订单服务器，请检查网络连接"))
        }

        if (awaitingProbe?.isAuthError == true) {
            throw AuthExpiredException(awaitingProbe.msg.ifBlank { "登录已失效" })
        }
        if (preparingProbe?.isAuthError == true) {
            throw AuthExpiredException(preparingProbe.msg.ifBlank { "登录已失效" })
        }
        if (unfilteredProbe?.isAuthError == true) {
            throw AuthExpiredException(unfilteredProbe.msg.ifBlank { "登录已失效" })
        }

        val unfilteredTotal = unfilteredProbe?.takeIf { it.code == 1 && it.count > 0 }?.count
            ?: knownUnfilteredOrderTotal
        if (unfilteredTotal > 0) {
            knownUnfilteredOrderTotal = unfilteredTotal
        }

        if (probeAwaitingCandidate != null && awaitingProbe != null &&
            isTrulyServerFiltered(awaitingProbe, unfilteredTotal)
        ) {
            if (awaitingProbe.orders.isNotEmpty()) {
                when {
                    awaitingProbe.orders.all { OrderJsonParser.isAwaitingShipmentStatus(it.statusName) } -> {
                        awaitingSpec = probeAwaitingCandidate
                        resolvedAwaitingSpec = probeAwaitingCandidate
                    }
                    awaitingProbe.orders.all { OrderJsonParser.isPreparingStatus(it.statusName) } -> {
                        if (preparingSpec == null) {
                            preparingSpec = probeAwaitingCandidate
                            resolvedPreparingSpec = probeAwaitingCandidate
                        }
                    }
                    awaitingProbe.orders.all { it.isPending } -> {
                        awaitingSpec = probeAwaitingCandidate
                        preparingSpec = probeAwaitingCandidate
                        resolvedAwaitingSpec = probeAwaitingCandidate
                        resolvedPreparingSpec = probeAwaitingCandidate
                    }
                }
            } else {
                sawEmptyAwaitingFilter = true
            }
        }

        if (probePreparingCandidate != null && preparingProbe != null &&
            isTrulyServerFiltered(preparingProbe, unfilteredTotal)
        ) {
            if (preparingProbe.orders.isNotEmpty()) {
                if (preparingSpec == null && preparingProbe.orders.all { OrderJsonParser.isPreparingStatus(it.statusName) }) {
                    preparingSpec = probePreparingCandidate
                    resolvedPreparingSpec = probePreparingCandidate
                } else if (preparingSpec == null && preparingProbe.orders.all { it.isPending }) {
                    preparingSpec = probePreparingCandidate
                    resolvedPreparingSpec = probePreparingCandidate
                }
            } else {
                sawEmptyPreparingFilter = true
            }
        }

        if (unfilteredProbe != null && unfilteredProbe.code == 1) {
            val unfilteredPending = unfilteredProbe.orders.filter { it.isPending }
            preloadedMatches.addAll(unfilteredPending)
            sawPreparingInRecent = unfilteredPending.any { OrderJsonParser.isPreparingStatus(it.statusName) }

            // Auto-discover exact order_status code for "准备中" directly from recent orders
            if (preparingSpec == null) {
                val discoveredPreparingCode = unfilteredPending
                    .firstOrNull { OrderJsonParser.isPreparingStatus(it.statusName) && it.orderStatusCode.isNotBlank() }
                    ?.orderStatusCode
                if (!discoveredPreparingCode.isNullOrBlank()) {
                    val discoveredSpec = StatusQuerySpec(orderStatus = discoveredPreparingCode, statusName = "")
                    val verify = runCatching {
                        apiClient.fetchOrderListPage(
                            pageNo = 1,
                            pageSize = 20,
                            orderStatus = discoveredSpec.orderStatus,
                            statusName = "",
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }.getOrNull()
                    if (verify?.isAuthError == true) {
                        throw AuthExpiredException(verify.msg.ifBlank { "登录已失效" })
                    }
                    if (verify != null &&
                        isTrulyServerFiltered(verify, unfilteredTotal) &&
                        verify.orders.isNotEmpty() &&
                        verify.orders.all { OrderJsonParser.isPreparingStatus(it.statusName) || it.isPending }
                    ) {
                        preparingSpec = discoveredSpec
                        resolvedPreparingSpec = discoveredSpec
                    }
                }
            }

            // Auto-discover exact order_status code for "待发货" if still unresolved
            if (awaitingSpec == null) {
                val discoveredAwaitingCode = unfilteredPending
                    .firstOrNull { OrderJsonParser.isAwaitingShipmentStatus(it.statusName) && it.orderStatusCode.isNotBlank() }
                    ?.orderStatusCode
                if (!discoveredAwaitingCode.isNullOrBlank()) {
                    val discoveredSpec = StatusQuerySpec(orderStatus = discoveredAwaitingCode, statusName = "")
                    val verify = runCatching {
                        apiClient.fetchOrderListPage(
                            pageNo = 1,
                            pageSize = 20,
                            orderStatus = discoveredSpec.orderStatus,
                            statusName = "",
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                    }.getOrNull()
                    if (verify?.isAuthError == true) {
                        throw AuthExpiredException(verify.msg.ifBlank { "登录已失效" })
                    }
                    if (verify != null &&
                        isTrulyServerFiltered(verify, unfilteredTotal) &&
                        verify.orders.isNotEmpty() &&
                        verify.orders.all { OrderJsonParser.isAwaitingShipmentStatus(it.statusName) || it.isPending }
                    ) {
                        awaitingSpec = discoveredSpec
                        resolvedAwaitingSpec = discoveredSpec
                    }
                }
            }
        }

        // Secondary fallback only if awaitingSpec is still null and order_status=2 wasn't already confirmed empty
        if (awaitingSpec == null && !sawEmptyAwaitingFilter) {
            val fallbackAwaiting = listOf(
                StatusQuerySpec(orderStatus = "1", statusName = ""),
                StatusQuerySpec(orderStatus = "", statusName = "待发货")
            )
            for (cand in fallbackAwaiting) {
                val probe = runCatching {
                    apiClient.fetchOrderListPage(
                        pageNo = 1,
                        pageSize = 20,
                        orderStatus = cand.orderStatus,
                        statusName = cand.statusName,
                        token = session.token,
                        cookies = session.cookies,
                        apiPrefix = session.apiPrefix
                    )
                }.getOrNull() ?: continue
                if (probe.isAuthError) throw AuthExpiredException(probe.msg.ifBlank { "登录已失效" })
                if (!isTrulyServerFiltered(probe, unfilteredTotal)) continue
                if (probe.orders.isNotEmpty() && probe.orders.all { it.isPending }) {
                    awaitingSpec = cand
                    resolvedAwaitingSpec = cand
                    break
                } else if (probe.orders.isEmpty()) {
                    sawEmptyAwaitingFilter = true
                }
            }
        }

        if (preparingSpec == null && (sawEmptyPreparingFilter || (unfilteredProbe != null && !sawPreparingInRecent))) {
            lastEmptyPreparingProbeAtMs = nowMs
        }

        val unfilteredFallback = StatusQuerySpec(
            orderStatus = "",
            statusName = "",
            isUnfilteredFallback = true
        )

        if (tab == OrderTab.PREPARING) {
            val preloadedPreparing = preloadedMatches.filter { it.isPreparing }
            if (preparingSpec != null) {
                return PendingQueryPlan(
                    specs = listOf(preparingSpec),
                    preloadedMatches = preloadedPreparing,
                    knownUnfilteredTotal = unfilteredTotal
                )
            }
            if (sawPreparingInRecent) {
                return PendingQueryPlan(
                    specs = listOf(unfilteredFallback),
                    preloadedMatches = preloadedPreparing,
                    knownUnfilteredTotal = unfilteredTotal
                )
            }
            if (sawEmptyPreparingFilter || (unfilteredProbe != null && !sawPreparingInRecent)) {
                return PendingQueryPlan(
                    specs = emptyList(),
                    preloadedMatches = emptyList(),
                    knownUnfilteredTotal = unfilteredTotal
                )
            }
            return PendingQueryPlan(
                specs = listOf(unfilteredFallback),
                preloadedMatches = preloadedPreparing,
                knownUnfilteredTotal = unfilteredTotal
            )
        }

        val preloadedAwaiting = preloadedMatches.filter { it.isAwaitingShipment }
        if (awaitingSpec != null) {
            return PendingQueryPlan(
                specs = listOf(awaitingSpec),
                preloadedMatches = preloadedAwaiting,
                knownUnfilteredTotal = unfilteredTotal
            )
        }
        if (sawEmptyAwaitingFilter && preloadedAwaiting.isEmpty()) {
            return PendingQueryPlan(
                specs = emptyList(),
                preloadedMatches = emptyList(),
                knownUnfilteredTotal = unfilteredTotal
            )
        }
        return PendingQueryPlan(
            specs = listOf(unfilteredFallback),
            preloadedMatches = preloadedAwaiting,
            knownUnfilteredTotal = unfilteredTotal
        )
    }

    fun getCachedLogisticsSnapshot(): Map<String, List<String>> {
        return synchronized(logisticsCacheLock) {
            val out = LinkedHashMap<String, List<String>>(logisticsCache.size)
            for ((orderId, parsed) in logisticsCache) {
                out[orderId] = parsed.numbers
            }
            out
        }
    }

    suspend fun enrichMissingLogisticsForOrders(
        orders: List<OrderItem>,
        onOrderResolved: (orderId: String, numbers: List<String>, completed: Int, total: Int) -> Unit
    ) {
        val targets = orders.filter { order ->
            order.id.isNotBlank() &&
                order.listLogisticsNumbers.isEmpty() &&
                !hasLogisticsCached(order.id)
        }
        if (targets.isEmpty()) return

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            throw AuthExpiredException("尚未登录")
        }

        val total = targets.size
        val nextIndex = java.util.concurrent.atomic.AtomicInteger(0)
        val completedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val workerCount = min(6, total)

        coroutineScope {
            val workers = (0 until workerCount).map {
                async {
                    while (true) {
                        coroutineContext.ensureActive()
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= total) break
                        val order = targets[idx]
                        val result = apiClient.fetchOrderDetail(
                            orderId = order.id,
                            token = session.token,
                            cookies = session.cookies,
                            apiPrefix = session.apiPrefix
                        )
                        val err = result.exceptionOrNull()
                        if (err is AuthExpiredException) throw err
                        if (err is CancellationException) throw err
                        val parsed = result.getOrNull()
                        val numbers = parsed?.numbers ?: emptyList()
                        if (parsed != null) {
                            putLogisticsCached(order.id, parsed)
                        }
                        val done = completedCount.incrementAndGet()
                        onOrderResolved(order.id, numbers, done, total)
                    }
                }
            }
            workers.awaitAll()
        }
        persistCurrentSnapshot(session.account)
    }

    suspend fun fetchLogisticsForOrder(order: OrderItem): Result<ParsedLogistics> {
        if (order.listLogisticsNumbers.isNotEmpty()) {
            return Result.success(
                ParsedLogistics(order.listLogisticsNumbers, order.listLogisticsRawNote)
            )
        }
        getLogisticsCached(order.id)?.let { return Result.success(it) }

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            return Result.failure(AuthExpiredException("登录已失效，请重新登录"))
        }

        val result = apiClient.fetchOrderDetail(
            orderId = order.id,
            token = session.token,
            cookies = session.cookies,
            apiPrefix = session.apiPrefix
        )
        result.getOrNull()?.let { parsed ->
            putLogisticsCached(order.id, parsed)
            scheduleDebouncedSnapshotPersist(session.account)
        }
        return result
    }

    fun getCachedOrderDetail(orderId: String): com.example.model.OrderDetail? {
        if (orderId.isBlank()) return null
        val cached = detailCache[orderId] ?: return null
        if (System.currentTimeMillis() - cached.fetchedAtMs > DETAIL_CACHE_TTL_MS) {
            detailCache.remove(orderId)
            return null
        }
        return cached
    }

    suspend fun fetchFullOrderDetail(
        order: OrderItem,
        forceRefresh: Boolean = false
    ): Result<com.example.model.OrderDetail> {
        if (!forceRefresh) {
            getCachedOrderDetail(order.id)?.let { return Result.success(it) }
        }

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) {
            return Result.failure(AuthExpiredException("登录已失效，请重新登录"))
        }

        val result = apiClient.fetchFullOrderDetail(
            fallbackOrder = order,
            token = session.token,
            cookies = session.cookies,
            apiPrefix = session.apiPrefix
        )
        return result.map { bundle ->
            if (detailCache.size >= MAX_DETAIL_CACHE_ENTRIES) {
                val oldestKey = detailCache.entries.minByOrNull { it.value.fetchedAtMs }?.key
                if (oldestKey != null) detailCache.remove(oldestKey)
            }
            if (order.id.isNotBlank()) {
                detailCache[order.id] = bundle.detail
                if (bundle.logistics.numbers.isNotEmpty() || bundle.logistics.rawNote.isNotBlank()) {
                    putLogisticsCached(order.id, bundle.logistics)
                    scheduleDebouncedSnapshotPersist(session.account)
                }
            }
            bundle.detail
        }
    }
}
