package com.example.data

import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.ProvinceScope
import com.example.model.ScanProgress
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.min

data class StatusQuerySpec(
    val orderStatus: String,
    val statusName: String,
    val isUnfilteredFallback: Boolean = false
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
        const val QUICK_SHIPPED_WINDOW_MS = 48L * 60L * 60L * 1000L
        const val CACHE_TTL_MS = 3L * 60L * 1000L
        const val PREFETCH_SKIP_TTL_MS = 2L * 60L * 1000L
        const val DETAIL_CACHE_TTL_MS = 5L * 60L * 1000L
        private const val MAX_DETAIL_CACHE_ENTRIES = 80
    }

    private val scopeCache = ConcurrentHashMap<OrderTab, CachedScopeOrders>()
    private val logisticsCache = ConcurrentHashMap<String, ParsedLogistics>()
    private val detailCache = ConcurrentHashMap<String, com.example.model.OrderDetail>()

    @Volatile
    private var resolvedPendingSpec: StatusQuerySpec? = null

    @Volatile
    private var resolvedShippedSpec: StatusQuerySpec? = null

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

    /**
     * Loads the persisted on-device snapshot for instant cold-start display and hydrates
     * the in-memory logistics map (while intentionally keeping network sync able to refresh).
     */
    suspend fun loadPersistedSnapshot(account: String): PersistedOrderSnapshot? {
        val snapshot = snapshotCache.load(account) ?: return null
        for ((orderId, parsed) in snapshot.logisticsByOrderId) {
            logisticsCache.putIfAbsent(orderId, parsed)
        }
        return snapshot
    }

    private suspend fun persistCurrentSnapshot(account: String) {
        if (scopeCache.isEmpty() && logisticsCache.isEmpty()) return
        snapshotCache.save(
            account = account,
            tabs = HashMap(scopeCache),
            logisticsByOrderId = HashMap(logisticsCache)
        )
    }

    suspend fun saveSessionToken(token: String, cookies: String = "", apiPrefix: String? = null) {
        sessionStore.saveAuthToken(token, cookies, apiPrefix)
    }

    suspend fun saveCredentials(account: String, password: String) {
        sessionStore.saveCredentials(account, password)
        invalidateAllCaches()
        logisticsCache.clear()
        detailCache.clear()
        snapshotCache.clear()
    }

    suspend fun clearAuthToken() {
        sessionStore.clearToken()
        invalidateAllCaches()
    }

    fun invalidateAllCaches() {
        scopeCache.clear()
        resolvedPendingSpec = null
        resolvedShippedSpec = null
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

    suspend fun attemptDirectLogin(): DirectLoginResult? {
        val session = sessionStore.loadSession()
        val result = apiClient.tryDirectLogin(session.account, session.password) ?: return null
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

        val querySpec = when (tab) {
            OrderTab.PENDING_SHIPMENT -> resolvePendingQuerySpec(session)
            OrderTab.RECENT_SHIPPED -> resolveShippedQuerySpec(session)
        }

        val matched = mutableListOf<OrderItem>()
        var activeScopeMatchedCount = 0
        var activeScopeAmount = 0.0
        var fetchedRows = 0
        var sourceCount = 0
        var sourcePages = 0

        fun acceptRow(row: OrderItem): Boolean {
            val matchesTabStatus = when (tab) {
                OrderTab.PENDING_SHIPMENT -> row.isPending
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
                if (acceptRow(row)) {
                    matched.add(row)
                    if (OrderJsonParser.matchesProvinceScope(row.province, activeProvinceScope)) {
                        activeScopeMatchedCount++
                        activeScopeAmount += row.price
                    }
                }
            }

            val totalPagesLabel = if (sourcePages > 0) "$sourcePages" else "?"
            val scopeLabel = if (activeProvinceScope == ProvinceScope.GUANGDONG) "广东省" else "非广东省"
            onProgress(
                ScanProgress(
                    currentPage = pageNo,
                    totalPages = sourcePages,
                    matchedCount = activeScopeMatchedCount,
                    totalAmount = activeScopeAmount,
                    statusText = "正在扫描 $pageNo/$totalPagesLabel 页 · $scopeLabel $activeScopeMatchedCount 单"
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
            return false
        }

        coroutineContext.ensureActive()
        onProgress(ScanProgress(currentPage = 1, statusText = "正在连接订单列表…"))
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
        val scopeLabel = if (activeProvinceScope == ProvinceScope.GUANGDONG) "广东省" else "非广东省"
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
     * Resolves the backend filter query for "已发货" matching userscript ADDRESS_SHIPPED_FILTERS.
     */
    private suspend fun resolveShippedQuerySpec(session: StoredSession): StatusQuerySpec {
        resolvedShippedSpec?.let { return it }
        val candidates = listOf(
            StatusQuerySpec(orderStatus = "3", statusName = ""),
            StatusQuerySpec(orderStatus = "", statusName = "已发货")
        )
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
            if (probe.code == 1 && probe.orders.isNotEmpty() && probe.orders.all { it.isShipped }) {
                resolvedShippedSpec = candidate
                return candidate
            }
        }
        return candidates.first().also { resolvedShippedSpec = it }
    }

    /**
     * Self-calibrates the backend filter parameter for "待发货" (probes order_status=2, status_name=待发货, order_status=1).
     */
    private suspend fun resolvePendingQuerySpec(session: StoredSession): StatusQuerySpec {
        resolvedPendingSpec?.let { return it }

        val candidates = listOf(
            StatusQuerySpec(orderStatus = "2", statusName = ""),
            StatusQuerySpec(orderStatus = "", statusName = "待发货"),
            StatusQuerySpec(orderStatus = "1", statusName = "")
        )

        var emptyMatchedCandidate: StatusQuerySpec? = null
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
            if (probe.code != 1) continue
            if (probe.orders.isNotEmpty() && probe.orders.all { it.isPending }) {
                resolvedPendingSpec = candidate
                return candidate
            }
            if (probe.orders.isEmpty() && emptyMatchedCandidate == null) {
                emptyMatchedCandidate = candidate
            }
        }

        // If all probes returned 0 rows (e.g., genuinely no pending orders right now) or mixed rows,
        // fall back cleanly to the first empty candidate or unfiltered scan with strict client-side filtering.
        val fallback = emptyMatchedCandidate ?: StatusQuerySpec(
            orderStatus = "",
            statusName = "",
            isUnfilteredFallback = true
        )
        resolvedPendingSpec = fallback
        return fallback
    }

    fun getCachedLogisticsSnapshot(): Map<String, List<String>> {
        return logisticsCache.mapValues { it.value.numbers }
    }

    suspend fun enrichMissingLogisticsForOrders(
        orders: List<OrderItem>,
        onOrderResolved: (orderId: String, numbers: List<String>, completed: Int, total: Int) -> Unit
    ) {
        val targets = orders.filter { order ->
            order.id.isNotBlank() &&
                order.listLogisticsNumbers.isEmpty() &&
                !logisticsCache.containsKey(order.id)
        }
        if (targets.isEmpty()) return

        val session = sessionStore.loadSession()
        if (session.token.isBlank() && session.cookies.isBlank()) return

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
                        val parsed = result.getOrNull()
                        val numbers = parsed?.numbers ?: emptyList()
                        if (parsed != null) {
                            logisticsCache[order.id] = parsed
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
        logisticsCache[order.id]?.let { return Result.success(it) }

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
            logisticsCache[order.id] = parsed
            persistCurrentSnapshot(session.account)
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
                    logisticsCache[order.id] = bundle.logistics
                }
            }
            bundle.detail
        }
    }
}
