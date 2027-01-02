package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AiPreferencesStore
import com.example.data.AiSanitizerAndQueryEngine
import com.example.data.AppUpdateManager
import com.example.data.AuthExpiredException
import com.example.data.ChangelogRepository
import com.example.data.GeminiDirectClient
import com.example.data.OrderApiClient
import com.example.data.OrderJsonParser
import com.example.data.OrderRepository
import com.example.data.OrderSnapshotCache
import com.example.data.SessionStore
import com.example.model.ActiveAiOrderFilter
import com.example.model.AiBriefingState
import com.example.model.AiSettingsState
import com.example.model.AnalyticsPartyRole
import com.example.model.AnalyticsQaUiState
import com.example.model.AnalyticsRankSortMetric
import com.example.model.AnalyticsRegionFilter
import com.example.model.AnalyticsTimePreset
import com.example.model.AnalyticsTrendMetric
import com.example.model.AnalyticsUiState
import com.example.model.AnchorOrderCandidate
import com.example.model.AppUpdateState
import com.example.model.NlOrderQueryResult
import com.example.model.NlOrderQueryUiState
import com.example.model.AuthStatus
import com.example.model.BatchQueryOutcome
import com.example.model.BatchTimePreset
import com.example.model.BatchTrackingTab
import com.example.model.ChangelogUiState
import com.example.model.ChinaProvinces
import com.example.model.GitHubReleaseInfo
import com.example.model.InlineTrackingState
import com.example.model.LogisticsState
import com.example.model.OrderDetailUiState
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.ProvinceScope
import com.example.model.ScanProgress
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import com.example.model.TrackingSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

data class OrdersUiState(
    val selectedTab: OrderTab = OrderTab.PENDING_SHIPMENT,
    val selectedProvinceScope: ProvinceScope = ProvinceScope.GUANGDONG,
    val authStatus: AuthStatus = AuthStatus.CHECKING,
    val account: String = "",
    val password: String = "",
    val runSilentWebAuth: Boolean = false,
    val silentWebAuthNonce: Int = 0,
    val rejectedAuthTokens: Set<String> = emptySet(),
    val showInteractiveWebLogin: Boolean = false,
    val showAccountSheet: Boolean = false,
    val showCustomTimeSheet: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val scanProgress: ScanProgress = ScanProgress(),
    val searchQuery: String = "",
    val isSearchingLogistics: Boolean = false,
    val logisticsSearchStatus: String = "",
    val resolvedLogisticsByOrderId: Map<String, List<String>> = emptyMap(),
    val rawOrdersByTab: Map<OrderTab, List<OrderItem>> = emptyMap(),
    val timeFiltersByTab: Map<OrderTab, TimeFilterState> = mapOf(
        OrderTab.PREPARING to TimeFilterState(),
        OrderTab.PENDING_SHIPMENT to TimeFilterState(),
        OrderTab.RECENT_SHIPPED to TimeFilterState()
    ),
    val lastSyncMsByTab: Map<OrderTab, Long> = emptyMap(),
    val scrollToTopEpochByTab: Map<OrderTab, Long> = emptyMap(),
    val filteredOrders: List<OrderItem> = emptyList(),
    val totalFilteredAmount: Double = 0.0,
    val errorMessage: String? = null,
    val logisticsState: LogisticsState = LogisticsState.Idle,
    val inlineTrackingState: InlineTrackingState = InlineTrackingState.Idle,
    val activeSilentEngineRequest: ActiveSilentEngineRequest? = null,
    val orderDetailState: OrderDetailUiState = OrderDetailUiState.Closed,
    val trackingPhoneTail: String = TrackingSettings.DEFAULT_CHINA_POST_PHONE_TAIL,
    val batchPhoneTailOverride: String? = null,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
    val preferUpdateMirror: Boolean = true,
    val checkBetaUpdates: Boolean = false,
    val isShippedSelectionMode: Boolean = false,
    val selectedShippedOrderKeys: Set<String> = emptySet(),
    val shippedSelectionAnchorKey: String? = null
) {
    val effectiveBatchPhoneTail: String
        get() = batchPhoneTailOverride?.takeIf { it.length == 4 } ?: trackingPhoneTail
    val selectedShippedCount: Int
        get() = selectedShippedOrderKeys.size

    val hasAvailableUpdate: Boolean
        get() = appUpdateState is AppUpdateState.Available ||
            appUpdateState is AppUpdateState.Downloading ||
            appUpdateState is AppUpdateState.ReadyToInstall

    val activeTimeFilter: TimeFilterState
        get() = timeFiltersByTab[selectedTab] ?: TimeFilterState()

    val lastSyncMs: Long?
        get() = lastSyncMsByTab[selectedTab]

    val averageOrderPrice: Double
        get() = if (filteredOrders.isNotEmpty()) totalFilteredAmount / filteredOrders.size else 0.0

    val tabCounts: Map<OrderTab, Int> by lazy {
        rawOrdersByTab.mapValues { (_, orders) ->
            orders.count { OrderJsonParser.matchesProvinceScope(it.province, selectedProvinceScope) }
        }
    }

    val provinceCountsForCurrentTab: Map<ProvinceScope, Int> by lazy {
        val orders = rawOrdersByTab[selectedTab] ?: return@lazy emptyMap()
        var gdCount = 0
        var nonGdCount = 0
        for (item in orders) {
            if (OrderJsonParser.isGuangdongOrGuangxiProvince(item.province)) {
                gdCount++
            } else {
                nonGdCount++
            }
        }
        mapOf(
            ProvinceScope.GUANGDONG to gdCount,
            ProvinceScope.NON_GUANGDONG to nonGdCount
        )
    }
}

class OrderViewModel(application: Application) : AndroidViewModel(application) {

    private val apiClient = OrderApiClient()

    private val repository = OrderRepository(
        sessionStore = SessionStore(application.applicationContext),
        apiClient = apiClient,
        snapshotCache = OrderSnapshotCache(application.applicationContext)
    )

    val appUpdateManager = AppUpdateManager(
        context = application.applicationContext,
        baseClient = apiClient.baseClient
    )

    private val sharedTraceCache = TrackingTraceCache()
    private val engineNonceCounter = AtomicInteger(0)

    private val _uiState = MutableStateFlow(OrdersUiState())
    val uiState: StateFlow<OrdersUiState> = _uiState.asStateFlow()

    private val batchCoordinator = BatchTrackingCoordinator(
        repository = repository,
        sharedTraceCache = sharedTraceCache,
        scope = viewModelScope,
        allocateEngineNonce = { engineNonceCounter.incrementAndGet() },
        onDispatchEngineRequest = { request ->
            _uiState.update { current ->
                if (request == null && current.activeSilentEngineRequest?.source != SilentQuerySource.BATCH_QUEUE) {
                    current
                } else {
                    current.copy(activeSilentEngineRequest = request)
                }
            }
        },
        onLogisticsDiscovered = { snapshot ->
            _uiState.update { current ->
                current.copy(
                    resolvedLogisticsByOrderId = current.resolvedLogisticsByOrderId + snapshot
                )
            }
        },
        onAuthExpired = {
            handleAuthExpired()
        }
    )
    val batchUiState: StateFlow<BatchTrackingUiState> = batchCoordinator.uiState

    private val analyticsCoordinator = DataAnalyticsCoordinator(
        repository = repository,
        scope = viewModelScope,
        onAuthExpired = {
            handleAuthExpired()
        }
    )
    val analyticsUiState: StateFlow<AnalyticsUiState> = analyticsCoordinator.uiState

    private val changelogRepository = ChangelogRepository(application.applicationContext)
    private val _changelogUiState = MutableStateFlow(ChangelogUiState())
    val changelogUiState: StateFlow<ChangelogUiState> = _changelogUiState.asStateFlow()

    private val aiCoordinator = AiAssistantCoordinator(
        store = AiPreferencesStore(application.applicationContext),
        gatewayClient = com.example.data.AiGatewayClient(
            geminiClient = GeminiDirectClient(apiClient.baseClient),
            qiniuClient = com.example.data.QiniuChatClient(apiClient.baseClient)
        ),
        scope = viewModelScope
    )
    val aiSettingsState: StateFlow<AiSettingsState> = aiCoordinator.settingsState
    val aiBriefingState: StateFlow<AiBriefingState> = aiCoordinator.briefingState
    val analyticsQaState: StateFlow<AnalyticsQaUiState> = aiCoordinator.analyticsQaState
    val nlQueryState: StateFlow<NlOrderQueryUiState> = aiCoordinator.nlQueryState
    val aiHubState: StateFlow<com.example.model.AiHubUiState> = aiCoordinator.aiHubState
    val activeAiOrderFilter: StateFlow<ActiveAiOrderFilter?> = aiCoordinator.activeOrderFilter

    private var activeFetchJob: Job? = null
    private var activeFetchGeneration: Long = 0L
    private var loginJob: Job? = null
    private var prefetchJob: Job? = null
    private var silentAuthTimeoutJob: Job? = null
    private var logisticsJob: Job? = null
    private var orderDetailJob: Job? = null
    private var logisticsSearchJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var changelogSyncJob: Job? = null

    private val rejectedAuthTokens = LinkedHashSet<String>()
    private var consecutiveAuthRetries: Int = 0
    private val silentAuthNonceCounter = AtomicInteger(0)

    private val trackingLikeRegex = Regex("""[A-Za-z0-9]{3,}""")

    init {
        aiCoordinator.loadInitialSettings()
        viewModelScope.launch {
            analyticsUiState.collect { state ->
                aiCoordinator.onAnalyticsScopeChanged(state)
            }
        }
        viewModelScope.launch {
            aiCoordinator.activeOrderFilter.collect { aiFilter ->
                _uiState.update { state ->
                    val raw = state.rawOrdersByTab[state.selectedTab].orEmpty()
                    val filtered = applyFilters(
                        orders = raw,
                        provinceScope = state.selectedProvinceScope,
                        timeFilter = state.activeTimeFilter,
                        searchQuery = state.searchQuery,
                        resolvedLogistics = state.resolvedLogisticsByOrderId,
                        aiOrderFilter = aiFilter
                    )
                    state.copy(
                        filteredOrders = filtered,
                        totalFilteredAmount = filtered.sumOf { it.price }
                    )
                }
            }
        }
        bootstrapSessionAndLoad()
    }

    private fun bootstrapSessionAndLoad() {
        viewModelScope.launch {
            val session = repository.loadStoredSession()
            val savedPhoneTail = repository.loadTrackingPhoneTail()
            val savedCheckBeta = repository.loadCheckBetaUpdates()
            val snapshot = repository.loadPersistedSnapshot(session.account)
            val snapshotRawByTab = snapshot?.tabs?.mapValues { it.value.orders }.orEmpty()
            val snapshotSyncByTab = snapshot?.tabs?.mapValues { it.value.fetchedAtMs }.orEmpty()
            val snapshotLogistics = snapshot?.logisticsByOrderId?.mapValues { it.value.numbers }.orEmpty()

            _uiState.update { state ->
                val activeRaw = snapshotRawByTab[state.selectedTab].orEmpty()
                val hasWarmActiveTab = snapshotRawByTab.containsKey(state.selectedTab)
                val filtered = applyFilters(
                    orders = activeRaw,
                    provinceScope = state.selectedProvinceScope,
                    timeFilter = state.activeTimeFilter,
                    searchQuery = state.searchQuery,
                    resolvedLogistics = snapshotLogistics
                )
                state.copy(
                    account = session.account,
                    password = session.password,
                    trackingPhoneTail = savedPhoneTail,
                    checkBetaUpdates = savedCheckBeta,
                    authStatus = if (session.token.isNotBlank()) AuthStatus.AUTHENTICATED else AuthStatus.LOGGING_IN,
                    rawOrdersByTab = snapshotRawByTab,
                    lastSyncMsByTab = snapshotSyncByTab,
                    resolvedLogisticsByOrderId = snapshotLogistics,
                    filteredOrders = filtered,
                    totalFilteredAmount = filtered.sumOf { it.price },
                    isLoading = !hasWarmActiveTab,
                    isRefreshing = hasWarmActiveTab
                )
            }

            checkForAppUpdate(manual = false)

            if (session.token.isNotBlank()) {
                loadOrdersForTab(_uiState.value.selectedTab, forceRefresh = true)
            } else {
                startAutoLogin()
            }
        }
    }

    fun onAppForegrounded() {
        repository.evictStaleConnections()
        val state = _uiState.value
        if (state.isShippedSelectionMode) return
        if (state.authStatus != AuthStatus.AUTHENTICATED) return
        if (state.isLoading || state.isRefreshing) return
        val lastSync = state.lastSyncMs ?: 0L
        if (System.currentTimeMillis() - lastSync >= OrderRepository.CACHE_TTL_MS) {
            loadOrdersForTab(state.selectedTab, forceRefresh = true, fromPullToRefresh = true)
        }
    }

    fun selectProvinceScope(scope: ProvinceScope) {
        if (_uiState.value.selectedProvinceScope == scope) return
        logisticsSearchJob?.cancel()
        _uiState.update { state ->
            val raw = state.rawOrdersByTab[state.selectedTab].orEmpty()
            val filtered = applyFilters(
                orders = raw,
                provinceScope = scope,
                timeFilter = state.activeTimeFilter,
                searchQuery = state.searchQuery,
                resolvedLogistics = state.resolvedLogisticsByOrderId
            )
            state.copy(
                selectedProvinceScope = scope,
                filteredOrders = filtered,
                totalFilteredAmount = filtered.sumOf { it.price },
                isSearchingLogistics = false,
                logisticsSearchStatus = "",
                isShippedSelectionMode = false,
                selectedShippedOrderKeys = emptySet(),
                shippedSelectionAnchorKey = null
            )
        }
        val state = _uiState.value
        batchCoordinator.syncProvinceScope(scope)
        if (state.searchQuery.isNotBlank()) {
            maybeEnrichLogisticsForSearch(state.searchQuery, state.selectedTab, scope)
        }
    }

    fun prepareBatchTrackingScreen() {
        batchCoordinator.syncProvinceScope(_uiState.value.selectedProvinceScope)
    }

    fun selectBatchTimePreset(preset: BatchTimePreset) = batchCoordinator.selectTimePreset(preset)

    fun applyBatchCustomTimeRange(startMs: Long?, endMs: Long?) =
        batchCoordinator.applyCustomTimeRange(startMs, endMs)

    fun dismissBatchCustomTimeSheet() = batchCoordinator.dismissCustomTimeSheet()

    fun openBatchAnchorOrderSheet() = batchCoordinator.openAnchorOrderSheet()

    fun dismissBatchAnchorOrderSheet() = batchCoordinator.dismissAnchorOrderSheet()

    fun updateBatchAnchorSearchQuery(query: String) = batchCoordinator.updateAnchorSearchQuery(query)

    fun searchBatchAnchorOrders(query: String) = batchCoordinator.searchAnchorOrders(query)

    fun selectBatchAnchorOrder(candidate: AnchorOrderCandidate) = batchCoordinator.selectAnchorOrder(candidate)

    fun reloadBatchCurrentRange() = batchCoordinator.reloadCurrentRange()

    fun selectBatchTab(tab: BatchTrackingTab) = batchCoordinator.selectTab(tab)

    fun startOrResumeBatchQuery() = batchCoordinator.startBatchQuery(retryAll = false)

    fun retryAllBatchQuery() = batchCoordinator.startBatchQuery(retryAll = true)

    fun retryFailedAndNoTraceBatch() = batchCoordinator.retryFailedAndNoTrace()

    fun querySingleBatchItem(itemId: String) = batchCoordinator.querySingleItem(itemId)

    fun pauseBatchQuery() = batchCoordinator.pauseBatchQuery()

    fun enterShippedSelection(order: OrderItem) {
        if (_uiState.value.selectedTab != OrderTab.RECENT_SHIPPED) return
        activeFetchGeneration++
        activeFetchJob?.cancel()
        prefetchJob?.cancel()
        val key = orderSelectionKey(order)
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                isRefreshing = false,
                scanProgress = ScanProgress(),
                isShippedSelectionMode = true,
                selectedShippedOrderKeys = state.selectedShippedOrderKeys + key,
                shippedSelectionAnchorKey = key
            )
        }
    }

    fun toggleShippedOrderSelection(order: OrderItem) {
        val key = orderSelectionKey(order)
        _uiState.update { state ->
            if (!state.isShippedSelectionMode) return@update state
            val alreadySelected = key in state.selectedShippedOrderKeys
            val nextKeys = if (alreadySelected) {
                state.selectedShippedOrderKeys - key
            } else {
                state.selectedShippedOrderKeys + key
            }
            val nextAnchor = if (!alreadySelected) {
                key
            } else if (state.shippedSelectionAnchorKey == key) {
                nextKeys.lastOrNull()
            } else {
                state.shippedSelectionAnchorKey
            }
            state.copy(
                selectedShippedOrderKeys = nextKeys,
                shippedSelectionAnchorKey = nextAnchor
            )
        }
    }

    fun selectShippedRangeTo(targetKey: String) {
        _uiState.update { state ->
            if (!state.isShippedSelectionMode || state.selectedTab != OrderTab.RECENT_SHIPPED) {
                return@update state
            }
            val orderedKeys = state.filteredOrders.map(::orderSelectionKey)
            val anchor = state.shippedSelectionAnchorKey ?: state.selectedShippedOrderKeys.lastOrNull()
            val rangeKeys = computeOrderSelectionRange(orderedKeys, anchor, targetKey)
            if (rangeKeys.isEmpty()) return@update state
            state.copy(
                selectedShippedOrderKeys = state.selectedShippedOrderKeys + rangeKeys,
                shippedSelectionAnchorKey = targetKey
            )
        }
    }

    fun toggleSelectAllVisibleShipped() {
        _uiState.update { state ->
            if (!state.isShippedSelectionMode || state.selectedTab != OrderTab.RECENT_SHIPPED) {
                return@update state
            }
            val visibleKeys = state.filteredOrders.map(::orderSelectionKey).toSet()
            if (visibleKeys.isEmpty()) return@update state
            val allSelected = visibleKeys.all { it in state.selectedShippedOrderKeys }
            val nextKeys = if (allSelected) {
                emptySet()
            } else {
                visibleKeys
            }
            val nextAnchor = if (allSelected) {
                null
            } else {
                state.shippedSelectionAnchorKey?.takeIf { it in visibleKeys }
                    ?: state.filteredOrders.firstOrNull()?.let(::orderSelectionKey)
            }
            state.copy(
                selectedShippedOrderKeys = nextKeys,
                shippedSelectionAnchorKey = nextAnchor
            )
        }
    }

    fun exitShippedSelection() {
        _uiState.update { state ->
            if (!state.isShippedSelectionMode && state.selectedShippedOrderKeys.isEmpty()) {
                return@update state
            }
            state.copy(
                isShippedSelectionMode = false,
                selectedShippedOrderKeys = emptySet(),
                shippedSelectionAnchorKey = null
            )
        }
    }

    fun launchBatchTrackingForSelectedOrders(): Boolean {
        val state = _uiState.value
        if (state.selectedShippedOrderKeys.isEmpty()) return false
        val selectedOrders = state.filteredOrders.filter { order ->
            orderSelectionKey(order) in state.selectedShippedOrderKeys
        }
        if (selectedOrders.isEmpty()) return false
        val scope = state.selectedProvinceScope
        exitShippedSelection()
        batchCoordinator.startBatchFromSelectedOrders(
            selectedOrders = selectedOrders,
            provinceScope = scope
        )
        return true
    }

    fun ensureAnalyticsLoaded() = analyticsCoordinator.ensureLoaded()

    fun reloadAnalytics() = analyticsCoordinator.reloadCurrentRange()

    fun selectAnalyticsTimePreset(preset: AnalyticsTimePreset) =
        analyticsCoordinator.selectTimePreset(preset)

    fun applyAnalyticsCustomTimeRange(startMs: Long?, endMs: Long?) =
        analyticsCoordinator.applyCustomTimeRange(startMs, endMs)

    fun dismissAnalyticsCustomTimeSheet() = analyticsCoordinator.dismissCustomTimeSheet()

    fun selectAnalyticsRegionFilter(filter: AnalyticsRegionFilter) =
        analyticsCoordinator.selectRegionFilter(filter)

    fun openAnalyticsProvincePicker() = analyticsCoordinator.openProvincePicker()

    fun dismissAnalyticsProvincePicker() = analyticsCoordinator.dismissProvincePicker()

    fun selectAnalyticsTrendMetric(metric: AnalyticsTrendMetric) =
        analyticsCoordinator.setTrendMetric(metric)

    fun selectAnalyticsTrendBucket(index: Int?) =
        analyticsCoordinator.selectTrendBucket(index)

    fun selectAnalyticsStatusSlice(statusName: String?) =
        analyticsCoordinator.selectStatusSlice(statusName)

    fun selectAnalyticsProvinceSortMetric(metric: AnalyticsRankSortMetric) =
        analyticsCoordinator.selectProvinceSortMetric(metric)

    fun drillDownAnalyticsProvince(provinceName: String) =
        analyticsCoordinator.drillDownProvince(provinceName)

    fun selectAnalyticsPartyRole(role: AnalyticsPartyRole) =
        analyticsCoordinator.selectPartyRole(role)

    fun selectAnalyticsPartySortMetric(metric: AnalyticsRankSortMetric) =
        analyticsCoordinator.selectPartySortMetric(metric)

    fun setAiEnabled(enabled: Boolean) = aiCoordinator.setAiEnabled(enabled)

    fun selectAiProvider(provider: com.example.model.AiProvider) = aiCoordinator.selectProvider(provider)

    fun saveAiApiKey(rawKey: String) = aiCoordinator.saveApiKey(rawKey)

    fun clearAiApiKey() = aiCoordinator.clearApiKey()

    fun testAiConnection() = aiCoordinator.testConnection()

    fun resetAiUsageStats() = aiCoordinator.resetUsageStats()

    fun updateAiHubInput(text: String) = aiCoordinator.updateAiHubInput(text)

    fun submitAiHubCommand(queryOverride: String? = null) {
        val state = _uiState.value
        val scopeLabel = if (state.selectedProvinceScope == ProvinceScope.GUANGDONG) "广东和广西" else "非广东和广西"
        val pendingOrders = state.rawOrdersByTab[OrderTab.PENDING_SHIPMENT].orEmpty()
        val shippedOrders = state.rawOrdersByTab[OrderTab.RECENT_SHIPPED].orEmpty()
        aiCoordinator.submitAiHubCommand(
            queryOverride = queryOverride,
            pendingOrders = pendingOrders,
            shippedOrders = shippedOrders,
            currentTab = state.selectedTab,
            currentScopeLabel = scopeLabel,
            defaultPhoneTail = state.trackingPhoneTail
        )
    }

    fun cancelAiHubCommand() = aiCoordinator.cancelAiHubCommand()

    fun clearAiHubHistory() = aiCoordinator.clearAiHubHistory()

    fun applyAiHubOrderFilter(entry: com.example.model.AiHubEntry, targetTab: OrderTab) {
        aiCoordinator.applyFilterFromHubEntry(entry)
        selectTab(targetTab)
    }

    fun launchBatchTrackingFromAiHub(
        orders: List<OrderItem>,
        phoneTailOverride: String?
    ): Boolean {
        if (orders.isEmpty()) return false
        val validTail = phoneTailOverride?.filter { it.isDigit() }?.takeIf { it.length == 4 }
        val scope = _uiState.value.selectedProvinceScope
        _uiState.update { it.copy(batchPhoneTailOverride = validTail) }
        batchCoordinator.startBatchFromSelectedOrders(
            selectedOrders = orders,
            provinceScope = scope
        )
        return true
    }

    fun clearBatchPhoneTailOverride() {
        if (_uiState.value.batchPhoneTailOverride != null) {
            _uiState.update { it.copy(batchPhoneTailOverride = null) }
        }
    }

    fun prepareAnalyticsFromAiHub(request: com.example.model.AiHubAnalyticsRequest) {
        val regionFilter = when (request.regionScope) {
            com.example.model.NlProvinceScopeIntent.ALL -> AnalyticsRegionFilter.All
            com.example.model.NlProvinceScopeIntent.GUANGDONG_GUANGXI -> AnalyticsRegionFilter.Guangdong
            com.example.model.NlProvinceScopeIntent.NON_GUANGDONG_GUANGXI -> AnalyticsRegionFilter.NonGuangdong
            com.example.model.NlProvinceScopeIntent.SPECIFIC -> {
                if (request.specificProvinces.isNotEmpty()) {
                    AnalyticsRegionFilter.SpecificProvinces(
                        request.specificProvinces.map { ChinaProvinces.normalize(it) }.toSet()
                    )
                } else {
                    analyticsUiState.value.selectedRegion
                }
            }
            com.example.model.NlProvinceScopeIntent.KEEP -> analyticsUiState.value.selectedRegion
        }
        analyticsCoordinator.selectRegionFilter(regionFilter)
        analyticsCoordinator.selectTimePreset(request.preset)
    }

    fun generateAnalyticsAiBriefing() {
        val state = analyticsUiState.value
        aiCoordinator.generateAnalyticsBriefing(
            analyticsState = state,
            currentRawOrders = analyticsCoordinator.getCurrentRawOrdersForAi(),
            previousRawOrders = analyticsCoordinator.getPreviousPeriodRawOrdersForAi(state.selectedTimeRange)
        )
    }

    fun cancelAnalyticsAiBriefing() = aiCoordinator.cancelAnalyticsBriefing()

    fun updateAnalyticsQaInput(text: String) = aiCoordinator.updateAnalyticsQaInput(text)

    fun submitAnalyticsQa(questionOverride: String? = null) {
        val state = analyticsUiState.value
        aiCoordinator.submitAnalyticsQa(
            analyticsState = state,
            currentRawOrders = analyticsCoordinator.getCurrentRawOrdersForAi(),
            previousRawOrders = analyticsCoordinator.getPreviousPeriodRawOrdersForAi(state.selectedTimeRange),
            questionOverride = questionOverride
        )
    }

    fun cancelAnalyticsQa() = aiCoordinator.cancelAnalyticsQa()

    fun clearAnalyticsQa() = aiCoordinator.clearAnalyticsQa()

    fun openAiOrderQuerySheet() = aiCoordinator.openNlQuerySheet()

    fun dismissAiOrderQuerySheet() = aiCoordinator.dismissNlQuerySheet()

    fun updateAiOrderQueryText(text: String) = aiCoordinator.updateNlQueryText(text)

    fun submitAiOrderQuery(queryOverride: String? = null) {
        val state = _uiState.value
        val tabLabel = when (state.selectedTab) {
            OrderTab.PREPARING -> "准备中"
            OrderTab.PENDING_SHIPMENT -> "待发货"
            OrderTab.RECENT_SHIPPED -> "近两天已发货"
        }
        val scopeLabel = if (state.selectedProvinceScope == ProvinceScope.GUANGDONG) "广东和广西" else "非广东和广西"
        val loadedOrders = state.rawOrdersByTab[state.selectedTab].orEmpty()
        aiCoordinator.submitNlOrderQuery(
            queryOverride = queryOverride,
            loadedOrders = loadedOrders,
            currentTabLabel = tabLabel,
            currentScopeLabel = scopeLabel
        )
    }

    fun cancelAiOrderQuery() = aiCoordinator.cancelNlOrderQuery()

    fun applyAiOrderFilterFromResult(result: NlOrderQueryResult) = aiCoordinator.applyFilterFromResult(result)

    fun clearActiveAiOrderFilter() = aiCoordinator.clearActiveOrderFilter()

    fun onSilentEngineProgress(nonce: Int, message: String) {
        val active = _uiState.value.activeSilentEngineRequest ?: return
        if (active.nonce != nonce) return
        when (active.source) {
            SilentQuerySource.SINGLE_SHEET -> {
                _uiState.update { state ->
                    if (state.activeSilentEngineRequest?.nonce != nonce) return@update state
                    state.copy(
                        inlineTrackingState = InlineTrackingState.Loading(
                            trackingNumber = active.trackingNumber,
                            statusText = message
                        )
                    )
                }
            }
            SilentQuerySource.BATCH_QUEUE -> batchCoordinator.onWorkerProgress(nonce, message)
        }
    }

    fun onSilentEngineOutcome(nonce: Int, outcome: BatchQueryOutcome) {
        val active = _uiState.value.activeSilentEngineRequest ?: return
        if (active.nonce != nonce) return
        if (outcome is BatchQueryOutcome.HasTrace) {
            sharedTraceCache.put(outcome.result)
        }
        when (active.source) {
            SilentQuerySource.SINGLE_SHEET -> {
                val nextInline = when (outcome) {
                    is BatchQueryOutcome.HasTrace -> InlineTrackingState.Success(outcome.result)
                    is BatchQueryOutcome.NoTrace -> InlineTrackingState.Error(
                        trackingNumber = active.trackingNumber,
                        message = outcome.reason,
                        suggestManualPage = true
                    )
                    is BatchQueryOutcome.Abnormal -> InlineTrackingState.Error(
                        trackingNumber = active.trackingNumber,
                        message = outcome.reason,
                        suggestManualPage = true
                    )
                }
                _uiState.update { state ->
                    if (state.activeSilentEngineRequest?.nonce != nonce) return@update state
                    state.copy(
                        inlineTrackingState = nextInline,
                        activeSilentEngineRequest = null
                    )
                }
            }
            SilentQuerySource.BATCH_QUEUE -> batchCoordinator.onWorkerOutcome(nonce, outcome)
        }
    }

    fun startSingleSilentTracking(trackingNo: String, forceRefresh: Boolean) {
        val cleanNo = trackingNo.trim()
        if (cleanNo.isBlank()) return
        if (!forceRefresh) {
            val cached = sharedTraceCache.getFresh(cleanNo)
            if (cached != null) {
                _uiState.update { state ->
                    val clearedReq = if (state.activeSilentEngineRequest?.source == SilentQuerySource.SINGLE_SHEET) {
                        null
                    } else {
                        state.activeSilentEngineRequest
                    }
                    state.copy(
                        activeSilentEngineRequest = clearedReq,
                        inlineTrackingState = InlineTrackingState.Success(cached)
                    )
                }
                return
            }
        }
        batchCoordinator.pauseBatchQuery()
        val nonce = engineNonceCounter.incrementAndGet()
        _uiState.update {
            it.copy(
                activeSilentEngineRequest = ActiveSilentEngineRequest(
                    nonce = nonce,
                    trackingNumber = cleanNo,
                    forceFullReload = forceRefresh,
                    source = SilentQuerySource.SINGLE_SHEET
                ),
                inlineTrackingState = InlineTrackingState.Loading(
                    trackingNumber = cleanNo,
                    statusText = "正在静默查询中国邮政实时轨迹…"
                )
            )
        }
    }

    fun cancelSingleSilentTracking() {
        _uiState.update { state ->
            val nextReq = if (state.activeSilentEngineRequest?.source == SilentQuerySource.SINGLE_SHEET) {
                null
            } else {
                state.activeSilentEngineRequest
            }
            state.copy(activeSilentEngineRequest = nextReq)
        }
    }

    fun selectTab(tab: OrderTab) {
        if (_uiState.value.selectedTab == tab) return
        activeFetchGeneration++
        activeFetchJob?.cancel()
        prefetchJob?.cancel()
        logisticsSearchJob?.cancel()
        val hasFreshCache = repository.getCachedOrders(tab) != null
        val willFetch = !hasFreshCache || _uiState.value.rawOrdersByTab[tab] == null
        _uiState.update { state ->
            val raw = state.rawOrdersByTab[tab]
            val filter = state.timeFiltersByTab[tab] ?: TimeFilterState()
            val filtered = raw?.let {
                applyFilters(
                    orders = it,
                    provinceScope = state.selectedProvinceScope,
                    timeFilter = filter,
                    searchQuery = state.searchQuery,
                    resolvedLogistics = state.resolvedLogisticsByOrderId
                )
            } ?: emptyList()
            state.copy(
                selectedTab = tab,
                filteredOrders = filtered,
                totalFilteredAmount = filtered.sumOf { it.price },
                // Crucial: clear loading/refreshing flags when switching to a cached tab while a previous fetch was running
                isLoading = if (willFetch) state.isLoading else false,
                isRefreshing = if (willFetch) state.isRefreshing else false,
                scanProgress = if (willFetch) state.scanProgress else ScanProgress(),
                isSearchingLogistics = false,
                logisticsSearchStatus = "",
                errorMessage = null,
                isShippedSelectionMode = if (tab != OrderTab.RECENT_SHIPPED) false else state.isShippedSelectionMode,
                selectedShippedOrderKeys = if (tab != OrderTab.RECENT_SHIPPED) emptySet() else state.selectedShippedOrderKeys,
                shippedSelectionAnchorKey = if (tab != OrderTab.RECENT_SHIPPED) null else state.shippedSelectionAnchorKey
            )
        }
        if (willFetch) {
            loadOrdersForTab(tab, forceRefresh = false)
        } else {
            val state = _uiState.value
            maybeEnrichLogisticsForSearch(state.searchQuery, tab, state.selectedProvinceScope)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            val raw = state.rawOrdersByTab[state.selectedTab].orEmpty()
            val filtered = applyFilters(
                orders = raw,
                provinceScope = state.selectedProvinceScope,
                timeFilter = state.activeTimeFilter,
                searchQuery = query,
                resolvedLogistics = state.resolvedLogisticsByOrderId
            )
            val pruneSelection = state.isShippedSelectionMode && state.selectedTab == OrderTab.RECENT_SHIPPED
            val prunedKeys = if (pruneSelection) {
                val visible = filtered.mapTo(HashSet()) { orderSelectionKey(it) }
                state.selectedShippedOrderKeys.intersect(visible)
            } else {
                state.selectedShippedOrderKeys
            }
            state.copy(
                searchQuery = query,
                filteredOrders = filtered,
                totalFilteredAmount = filtered.sumOf { it.price },
                isSearchingLogistics = if (query.isBlank()) false else state.isSearchingLogistics,
                logisticsSearchStatus = if (query.isBlank()) "" else state.logisticsSearchStatus,
                selectedShippedOrderKeys = prunedKeys,
                shippedSelectionAnchorKey = if (pruneSelection) {
                    state.shippedSelectionAnchorKey?.takeIf { it in prunedKeys } ?: prunedKeys.lastOrNull()
                } else {
                    state.shippedSelectionAnchorKey
                }
            )
        }
        val state = _uiState.value
        maybeEnrichLogisticsForSearch(query, state.selectedTab, state.selectedProvinceScope)
    }

    fun clearSearchQuery() {
        logisticsSearchJob?.cancel()
        updateSearchQuery("")
    }

    private fun maybeEnrichLogisticsForSearch(
        query: String,
        tab: OrderTab,
        provinceScope: ProvinceScope
    ) {
        logisticsSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 3 || !trackingLikeRegex.containsMatchIn(trimmed)) {
            _uiState.update { it.copy(isSearchingLogistics = false, logisticsSearchStatus = "") }
            return
        }

        val state = _uiState.value
        val scopedRaw = state.rawOrdersByTab[tab].orEmpty().filter {
            OrderJsonParser.matchesProvinceScope(it.province, provinceScope)
        }
        val candidates = TimeFilterUtils.applyTimeFilter(
            scopedRaw,
            state.timeFiltersByTab[tab] ?: TimeFilterState()
        )
        val needsEnrich = candidates.any { order ->
            order.id.isNotBlank() &&
                order.listLogisticsNumbers.isEmpty() &&
                !state.resolvedLogisticsByOrderId.containsKey(order.id)
        }
        if (!needsEnrich) {
            _uiState.update { it.copy(isSearchingLogistics = false, logisticsSearchStatus = "") }
            return
        }

        logisticsSearchJob = viewModelScope.launch {
            delay(320L)
            _uiState.update {
                it.copy(
                    isSearchingLogistics = true,
                    logisticsSearchStatus = "正在检索物流号…"
                )
            }
            try {
                repository.enrichMissingLogisticsForOrders(candidates) { orderId, numbers, done, total ->
                    _uiState.update { current ->
                        val updatedResolved = if (numbers.isNotEmpty() || !current.resolvedLogisticsByOrderId.containsKey(orderId)) {
                            current.resolvedLogisticsByOrderId + (orderId to numbers)
                        } else {
                            current.resolvedLogisticsByOrderId
                        }
                        val activeRaw = current.rawOrdersByTab[current.selectedTab].orEmpty()
                        val filtered = applyFilters(
                            orders = activeRaw,
                            provinceScope = current.selectedProvinceScope,
                            timeFilter = current.activeTimeFilter,
                            searchQuery = current.searchQuery,
                            resolvedLogistics = updatedResolved
                        )
                        current.copy(
                            resolvedLogisticsByOrderId = updatedResolved,
                            filteredOrders = filtered,
                            totalFilteredAmount = filtered.sumOf { it.price },
                            logisticsSearchStatus = "正在检索物流号 $done/$total"
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                handleAuthExpired()
            } catch (_: Exception) {
                // Keep any matched results already discovered
            } finally {
                _uiState.update {
                    it.copy(
                        isSearchingLogistics = false,
                        logisticsSearchStatus = ""
                    )
                }
            }
        }
    }

    fun refreshCurrentTab() {
        if (_uiState.value.isShippedSelectionMode) return
        repository.evictStaleConnections()
        val currentTab = _uiState.value.selectedTab
        if (_uiState.value.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN) {
            consecutiveAuthRetries = 0
            startAutoLogin()
            return
        }
        loadOrdersForTab(currentTab, forceRefresh = true, fromPullToRefresh = true)
    }

    fun retryAfterError() {
        val state = _uiState.value
        if (state.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN) {
            consecutiveAuthRetries = 0
            startAutoLogin()
        } else {
            loadOrdersForTab(state.selectedTab, forceRefresh = true)
        }
    }

    fun selectTimePreset(preset: TimePreset) {
        if (preset == TimePreset.CUSTOM) {
            _uiState.update { it.copy(showCustomTimeSheet = true) }
            return
        }
        val tab = _uiState.value.selectedTab
        val newFilter = TimeFilterState(preset = preset)
        applyFilterStateForTab(tab, newFilter)
    }

    fun applyCustomTimeRange(startMs: Long?, endMs: Long?) {
        val tab = _uiState.value.selectedTab
        val newFilter = if (startMs == null && endMs == null) {
            TimeFilterState(preset = TimePreset.ALL)
        } else {
            val normalizedStart = if (startMs != null && endMs != null && startMs > endMs) endMs else startMs
            val normalizedEnd = if (startMs != null && endMs != null && startMs > endMs) startMs else endMs
            TimeFilterState(
                preset = TimePreset.CUSTOM,
                customStartMs = normalizedStart,
                customEndMs = normalizedEnd
            )
        }
        _uiState.update { it.copy(showCustomTimeSheet = false) }
        applyFilterStateForTab(tab, newFilter)
    }

    fun resetTimeFilter() {
        applyFilterStateForTab(_uiState.value.selectedTab, TimeFilterState(preset = TimePreset.ALL))
    }

    fun dismissCustomTimeSheet() {
        _uiState.update { it.copy(showCustomTimeSheet = false) }
    }

    fun openAccountSheet() {
        _uiState.update { it.copy(showAccountSheet = true) }
    }

    fun dismissAccountSheet() {
        _uiState.update { it.copy(showAccountSheet = false) }
    }

    fun openInteractiveWebLogin() {
        silentAuthTimeoutJob?.cancel()
        _uiState.update {
            it.copy(
                runSilentWebAuth = false,
                showInteractiveWebLogin = true,
                showAccountSheet = false
            )
        }
    }

    fun dismissInteractiveWebLogin() {
        _uiState.update { it.copy(showInteractiveWebLogin = false) }
    }

    fun updateCredentialsAndRelogin(account: String, password: String) {
        viewModelScope.launch {
            prefetchJob?.cancel()
            batchCoordinator.pauseBatchQuery()
            analyticsCoordinator.resetOnAccountSwitch()
            sharedTraceCache.clear()
            repository.saveCredentials(account, password)
            rejectedAuthTokens.clear()
            consecutiveAuthRetries = 0
            _uiState.update {
                it.copy(
                    account = account.trim(),
                    password = password,
                    rejectedAuthTokens = emptySet(),
                    showAccountSheet = false,
                    rawOrdersByTab = emptyMap(),
                    lastSyncMsByTab = emptyMap(),
                    resolvedLogisticsByOrderId = emptyMap(),
                    filteredOrders = emptyList(),
                    totalFilteredAmount = 0.0,
                    errorMessage = null,
                    inlineTrackingState = InlineTrackingState.Idle,
                    activeSilentEngineRequest = null,
                    orderDetailState = OrderDetailUiState.Closed,
                    isShippedSelectionMode = false,
                    selectedShippedOrderKeys = emptySet(),
                    shippedSelectionAnchorKey = null
                )
            }
            startAutoLogin()
        }
    }

    fun updateTrackingPhoneTail(rawTail: String) {
        val digits = rawTail.filter { it.isDigit() }.takeLast(4)
        if (digits.length != 4) return
        viewModelScope.launch {
            val saved = repository.saveTrackingPhoneTail(digits)
            if (saved != _uiState.value.trackingPhoneTail) {
                sharedTraceCache.clear()
            }
            _uiState.update { it.copy(trackingPhoneTail = saved) }
        }
    }

    fun setPreferUpdateMirror(prefer: Boolean) {
        _uiState.update { it.copy(preferUpdateMirror = prefer) }
    }

    fun setCheckBetaUpdates(enabled: Boolean) {
        _uiState.update { state ->
            val currentUpdate = state.appUpdateState
            val clearedBetaUpdate = !enabled && (
                (currentUpdate is AppUpdateState.Available && currentUpdate.release.isBeta) ||
                    (currentUpdate is AppUpdateState.ReadyToInstall && currentUpdate.release.isBeta)
                )
            state.copy(
                checkBetaUpdates = enabled,
                appUpdateState = if (clearedBetaUpdate) AppUpdateState.Idle else currentUpdate
            )
        }
        viewModelScope.launch {
            repository.saveCheckBetaUpdates(enabled)
        }
    }

    fun ensureChangelogLoaded() {
        val current = _changelogUiState.value
        if (current.hasLoadedOnce) {
            if (!current.isRefreshing && current.releases.isNotEmpty() &&
                current.syncSource != com.example.model.ChangelogSyncSource.GITHUB
            ) {
                reloadChangelog()
            }
            return
        }
        _changelogUiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            val initial = changelogRepository.loadInitialSnapshot()
            _changelogUiState.update {
                it.copy(
                    releases = initial.releases,
                    isLoading = false,
                    hasLoadedOnce = true,
                    syncSource = initial.source,
                    lastSyncedAtMs = initial.syncedAtMs,
                    errorMessage = null
                )
            }
            reloadChangelog()
        }
    }

    fun reloadChangelog() {
        if (_changelogUiState.value.isRefreshing) return
        changelogSyncJob?.cancel()
        _changelogUiState.update { it.copy(isRefreshing = true, errorMessage = null) }
        changelogSyncJob = viewModelScope.launch {
            val result = changelogRepository.syncFromGitHub()
            result.fold(
                onSuccess = { snapshot ->
                    _changelogUiState.update {
                        it.copy(
                            releases = snapshot.releases,
                            isLoading = false,
                            isRefreshing = false,
                            hasLoadedOnce = true,
                            syncSource = snapshot.source,
                            lastSyncedAtMs = snapshot.syncedAtMs,
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err ->
                    _changelogUiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = err.message ?: "暂时无法连接 GitHub 获取时间线"
                        )
                    }
                }
            )
        }
    }

    fun checkForAppUpdate(manual: Boolean = true) {
        val current = _uiState.value.appUpdateState
        if (current is AppUpdateState.Downloading) return
        updateCheckJob?.cancel()
        if (manual) {
            _uiState.update { it.copy(appUpdateState = AppUpdateState.Checking) }
        }
        val includeBeta = _uiState.value.checkBetaUpdates
        updateCheckJob = viewModelScope.launch {
            val result = appUpdateManager.checkLatestRelease(
                currentVersionName = BuildConfig.VERSION_NAME,
                includeBeta = includeBeta
            )
            result.fold(
                onSuccess = { outcome ->
                    when (outcome) {
                        is AppUpdateManager.CheckOutcome.UpdateAvailable -> {
                            _uiState.update { it.copy(appUpdateState = AppUpdateState.Available(outcome.release)) }
                        }
                        is AppUpdateManager.CheckOutcome.AlreadyLatest -> {
                            if (manual) {
                                _uiState.update {
                                    it.copy(
                                        appUpdateState = AppUpdateState.UpToDate(
                                            currentVersion = BuildConfig.VERSION_NAME,
                                            latestTag = outcome.latestTag,
                                            includeBeta = includeBeta
                                        )
                                    )
                                }
                            }
                        }
                        is AppUpdateManager.CheckOutcome.NoReleasesYet -> {
                            if (manual) {
                                _uiState.update {
                                    it.copy(appUpdateState = AppUpdateState.Error(outcome.message))
                                }
                            }
                        }
                    }
                },
                onFailure = { err ->
                    if (manual) {
                        _uiState.update {
                            it.copy(
                                appUpdateState = AppUpdateState.Error(
                                    message = err.message ?: "检查更新失败，请检查网络连接后重试"
                                )
                            )
                        }
                    }
                }
            )
        }
    }

    fun startAppUpdateDownload(release: GitHubReleaseInfo) {
        updateDownloadJob?.cancel()
        val preferMirror = _uiState.value.preferUpdateMirror
        _uiState.update {
            it.copy(
                appUpdateState = AppUpdateState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    progress = 0f,
                    viaMirror = preferMirror
                )
            )
        }
        updateDownloadJob = viewModelScope.launch {
            val downloadResult = appUpdateManager.downloadApk(
                release = release,
                preferMirror = preferMirror,
                onProgress = { downloaded, total, progress, viaMirror ->
                    _uiState.update { state ->
                        if (state.appUpdateState is AppUpdateState.Downloading) {
                            state.copy(
                                appUpdateState = AppUpdateState.Downloading(
                                    release = release,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    progress = progress,
                                    viaMirror = viaMirror
                                )
                            )
                        } else {
                            state
                        }
                    }
                }
            )
            downloadResult.fold(
                onSuccess = { apkFile ->
                    val status = appUpdateManager.launchApkInstaller(apkFile.absolutePath)
                    when (status) {
                        AppUpdateManager.InstallLaunchStatus.LAUNCHED -> {
                            _uiState.update {
                                it.copy(
                                    appUpdateState = AppUpdateState.ReadyToInstall(
                                        release = release,
                                        apkPath = apkFile.absolutePath,
                                        needsUnknownSourcesPermission = false
                                    )
                                )
                            }
                        }
                        AppUpdateManager.InstallLaunchStatus.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                            _uiState.update {
                                it.copy(
                                    appUpdateState = AppUpdateState.ReadyToInstall(
                                        release = release,
                                        apkPath = apkFile.absolutePath,
                                        needsUnknownSourcesPermission = true
                                    )
                                )
                            }
                        }
                        AppUpdateManager.InstallLaunchStatus.FILE_MISSING,
                        AppUpdateManager.InstallLaunchStatus.FAILED -> {
                            _uiState.update {
                                it.copy(
                                    appUpdateState = AppUpdateState.Error(
                                        message = "无法拉起系统安装器，请重试或通过浏览器下载安装",
                                        release = release
                                    )
                                )
                            }
                        }
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) return@fold
                    _uiState.update {
                        it.copy(
                            appUpdateState = AppUpdateState.Error(
                                message = err.message ?: "安装包下载失败，可切换下载线路或重试",
                                release = release
                            )
                        )
                    }
                }
            )
        }
    }

    fun cancelAppUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        val current = _uiState.value.appUpdateState
        if (current is AppUpdateState.Downloading) {
            _uiState.update { it.copy(appUpdateState = AppUpdateState.Available(current.release)) }
        }
    }

    fun installDownloadedUpdate(): AppUpdateManager.InstallLaunchStatus {
        val current = _uiState.value.appUpdateState as? AppUpdateState.ReadyToInstall
            ?: return AppUpdateManager.InstallLaunchStatus.FILE_MISSING
        val status = appUpdateManager.launchApkInstaller(current.apkPath)
        when (status) {
            AppUpdateManager.InstallLaunchStatus.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                _uiState.update {
                    it.copy(appUpdateState = current.copy(needsUnknownSourcesPermission = true))
                }
            }
            AppUpdateManager.InstallLaunchStatus.LAUNCHED -> {
                _uiState.update {
                    it.copy(appUpdateState = current.copy(needsUnknownSourcesPermission = false))
                }
            }
            AppUpdateManager.InstallLaunchStatus.FILE_MISSING -> {
                _uiState.update {
                    it.copy(appUpdateState = AppUpdateState.Available(current.release))
                }
            }
            AppUpdateManager.InstallLaunchStatus.FAILED -> {
                _uiState.update {
                    it.copy(
                        appUpdateState = AppUpdateState.Error(
                            message = "拉起系统安装器失败，请重试",
                            release = current.release
                        )
                    )
                }
            }
        }
        return status
    }

    fun onReturnedFromInstallPermissionSettings() {
        val current = _uiState.value.appUpdateState as? AppUpdateState.ReadyToInstall ?: return
        if (current.needsUnknownSourcesPermission && appUpdateManager.canRequestPackageInstalls()) {
            installDownloadedUpdate()
        }
    }

    fun onWebViewTokenCaptured(token: String, cookies: String, apiPrefix: String?) {
        val cleanToken = token.trim()
        if (cleanToken.length < 6 || cleanToken in rejectedAuthTokens) {
            return
        }
        val fromInteractive = _uiState.value.showInteractiveWebLogin
        if (fromInteractive) {
            consecutiveAuthRetries = 0
        }
        silentAuthTimeoutJob?.cancel()
        viewModelScope.launch {
            repository.saveSessionToken(cleanToken, cookies, apiPrefix)
            _uiState.update {
                it.copy(
                    authStatus = AuthStatus.AUTHENTICATED,
                    runSilentWebAuth = false,
                    showInteractiveWebLogin = false,
                    errorMessage = null
                )
            }
            loadOrdersForTab(_uiState.value.selectedTab, forceRefresh = true)
        }
    }

    fun onSilentWebViewCrash() {
        silentAuthTimeoutJob?.cancel()
        _uiState.update {
            it.copy(
                runSilentWebAuth = false,
                authStatus = AuthStatus.NEEDS_MANUAL_LOGIN,
                isLoading = false,
                isRefreshing = false,
                errorMessage = "后台自动登录组件异常中断，请点击“重新加载”或使用“网页验证登录”。"
            )
        }
    }

    fun onInteractiveWebViewCrash() {
        _uiState.update {
            it.copy(
                showInteractiveWebLogin = false,
                authStatus = AuthStatus.NEEDS_MANUAL_LOGIN,
                isLoading = false,
                isRefreshing = false,
                errorMessage = "内置网页渲染进程已重置，请重新点击“网页验证登录”或“重新加载”。"
            )
        }
    }

    fun viewLogistics(order: OrderItem) {
        if (!order.isShipped) return
        logisticsJob?.cancel()
        _uiState.update { state ->
            val nextReq = if (state.activeSilentEngineRequest?.source == SilentQuerySource.SINGLE_SHEET) {
                null
            } else {
                state.activeSilentEngineRequest
            }
            state.copy(
                logisticsState = LogisticsState.Loading(order),
                inlineTrackingState = InlineTrackingState.Idle,
                activeSilentEngineRequest = nextReq
            )
        }
        logisticsJob = viewModelScope.launch {
            val result = repository.fetchLogisticsForOrder(order)
            result.fold(
                onSuccess = { parsed ->
                    _uiState.update { state ->
                        val updatedResolved = if (order.id.isNotBlank()) {
                            state.resolvedLogisticsByOrderId + (order.id to parsed.numbers)
                        } else {
                            state.resolvedLogisticsByOrderId
                        }
                        state.copy(
                            resolvedLogisticsByOrderId = updatedResolved,
                            logisticsState = LogisticsState.Success(
                                order = order,
                                numbers = parsed.numbers,
                                rawNote = parsed.rawNote
                            )
                        )
                    }
                },
                onFailure = { error ->
                    if (error is AuthExpiredException) {
                        val failedToken = repository.loadStoredSession().token
                        recordRejectedToken(failedToken)
                        val relogin = repository.attemptDirectLogin(rejectedAuthTokens.toSet())
                        if (relogin != null) {
                            val retry = repository.fetchLogisticsForOrder(order)
                            retry.fold(
                                onSuccess = { parsed ->
                                    _uiState.update { state ->
                                        val updatedResolved = if (order.id.isNotBlank()) {
                                            state.resolvedLogisticsByOrderId + (order.id to parsed.numbers)
                                        } else {
                                            state.resolvedLogisticsByOrderId
                                        }
                                        state.copy(
                                            resolvedLogisticsByOrderId = updatedResolved,
                                            logisticsState = LogisticsState.Success(
                                                order = order,
                                                numbers = parsed.numbers,
                                                rawNote = parsed.rawNote
                                            )
                                        )
                                    }
                                },
                                onFailure = { retryErr ->
                                    if (retryErr is AuthExpiredException) {
                                        _uiState.update {
                                            it.copy(
                                                logisticsState = LogisticsState.Error(
                                                    order = order,
                                                    message = "后台登录状态已过期，正在自动重新登录，请稍后重试"
                                                )
                                            )
                                        }
                                        handleAuthExpired()
                                    } else {
                                        _uiState.update {
                                            it.copy(
                                                logisticsState = LogisticsState.Error(
                                                    order = order,
                                                    message = retryErr.message ?: "物流单号读取失败"
                                                )
                                            )
                                        }
                                    }
                                }
                            )
                            return@launch
                        }
                        _uiState.update {
                            it.copy(
                                logisticsState = LogisticsState.Error(
                                    order = order,
                                    message = "后台登录状态已过期，正在自动重新登录，请稍后重试"
                                )
                            )
                        }
                        handleAuthExpired()
                        return@launch
                    }
                    _uiState.update {
                        it.copy(
                            logisticsState = LogisticsState.Error(
                                order = order,
                                message = error.message ?: "物流单号读取失败，请重试"
                            )
                        )
                    }
                }
            )
        }
    }

    fun dismissLogisticsSheet() {
        logisticsJob?.cancel()
        _uiState.update { state ->
            val nextReq = if (state.activeSilentEngineRequest?.source == SilentQuerySource.SINGLE_SHEET) {
                null
            } else {
                state.activeSilentEngineRequest
            }
            state.copy(
                logisticsState = LogisticsState.Idle,
                inlineTrackingState = InlineTrackingState.Idle,
                activeSilentEngineRequest = nextReq
            )
        }
    }

    fun openOrderDetail(order: OrderItem) {
        orderDetailJob?.cancel()
        val cached = repository.getCachedOrderDetail(order.id)
        if (cached != null) {
            _uiState.update {
                it.copy(
                    orderDetailState = OrderDetailUiState.Success(
                        previewOrder = order,
                        detail = cached,
                        isRefreshing = false
                    )
                )
            }
            return
        }
        _uiState.update {
            it.copy(orderDetailState = OrderDetailUiState.Loading(previewOrder = order))
        }
        fetchOrderDetailInternal(order = order, forceRefresh = false)
    }

    fun refreshOrderDetail() {
        val current = _uiState.value.orderDetailState
        val order = when (current) {
            is OrderDetailUiState.Success -> current.previewOrder
            is OrderDetailUiState.Error -> current.previewOrder
            is OrderDetailUiState.Loading -> current.previewOrder
            OrderDetailUiState.Closed -> return
        }
        orderDetailJob?.cancel()
        _uiState.update { state ->
            val nextState = when (val cur = state.orderDetailState) {
                is OrderDetailUiState.Success -> cur.copy(isRefreshing = true)
                else -> OrderDetailUiState.Loading(previewOrder = order)
            }
            state.copy(orderDetailState = nextState)
        }
        fetchOrderDetailInternal(order = order, forceRefresh = true)
    }

    fun dismissOrderDetail() {
        orderDetailJob?.cancel()
        _uiState.update { it.copy(orderDetailState = OrderDetailUiState.Closed) }
    }

    private fun fetchOrderDetailInternal(order: OrderItem, forceRefresh: Boolean) {
        orderDetailJob = viewModelScope.launch {
            val result = repository.fetchFullOrderDetail(order = order, forceRefresh = forceRefresh)
            result.fold(
                onSuccess = { detail ->
                    _uiState.update { state ->
                        if (state.orderDetailState is OrderDetailUiState.Closed) return@update state
                        val logisticsSnapshot = repository.getCachedLogisticsSnapshot()
                        val backfilled = backfillOrderTypeFromDetail(state, detail)
                        backfilled.copy(
                            resolvedLogisticsByOrderId = backfilled.resolvedLogisticsByOrderId + logisticsSnapshot,
                            orderDetailState = OrderDetailUiState.Success(
                                previewOrder = order,
                                detail = detail,
                                isRefreshing = false
                            )
                        )
                    }
                },
                onFailure = { error ->
                    if (error is AuthExpiredException) {
                        val failedToken = repository.loadStoredSession().token
                        recordRejectedToken(failedToken)
                        val relogin = repository.attemptDirectLogin(rejectedAuthTokens.toSet())
                        if (relogin != null) {
                            val retry = repository.fetchFullOrderDetail(order = order, forceRefresh = true)
                            retry.fold(
                                onSuccess = { detail ->
                                    _uiState.update { state ->
                                        if (state.orderDetailState is OrderDetailUiState.Closed) return@update state
                                        val logisticsSnapshot = repository.getCachedLogisticsSnapshot()
                                        val backfilled = backfillOrderTypeFromDetail(state, detail)
                                        backfilled.copy(
                                            resolvedLogisticsByOrderId = backfilled.resolvedLogisticsByOrderId + logisticsSnapshot,
                                            orderDetailState = OrderDetailUiState.Success(
                                                previewOrder = order,
                                                detail = detail,
                                                isRefreshing = false
                                            )
                                        )
                                    }
                                },
                                onFailure = { retryErr ->
                                    if (retryErr is AuthExpiredException) {
                                        _uiState.update { state ->
                                            if (state.orderDetailState is OrderDetailUiState.Closed) return@update state
                                            state.copy(
                                                orderDetailState = OrderDetailUiState.Error(
                                                    previewOrder = order,
                                                    message = "后台登录状态已过期，正在自动重新登录，请稍后重试"
                                                )
                                            )
                                        }
                                        handleAuthExpired()
                                    } else {
                                        _uiState.update { state ->
                                            if (state.orderDetailState is OrderDetailUiState.Closed) return@update state
                                            state.copy(
                                                orderDetailState = OrderDetailUiState.Error(
                                                    previewOrder = order,
                                                    message = retryErr.message ?: "订单详情读取失败，请重试"
                                                )
                                            )
                                        }
                                    }
                                }
                            )
                            return@launch
                        }
                        _uiState.update { state ->
                            if (state.orderDetailState is OrderDetailUiState.Closed) return@update state
                            state.copy(
                                orderDetailState = OrderDetailUiState.Error(
                                    previewOrder = order,
                                    message = "后台登录状态已过期，正在自动重新登录，请稍后重试"
                                )
                            )
                        }
                        handleAuthExpired()
                        return@launch
                    }
                    _uiState.update { state ->
                        if (state.orderDetailState is OrderDetailUiState.Closed) return@update state
                        val cur = state.orderDetailState
                        if (cur is OrderDetailUiState.Success) {
                            state.copy(orderDetailState = cur.copy(isRefreshing = false))
                        } else {
                            state.copy(
                                orderDetailState = OrderDetailUiState.Error(
                                    previewOrder = order,
                                    message = error.message ?: "订单详情读取失败，请检查网络后重试"
                                )
                            )
                        }
                    }
                }
            )
        }
    }

    private fun recordRejectedToken(rawToken: String?) {
        val clean = rawToken.orEmpty().trim()
        if (clean.length < 6) return
        if (rejectedAuthTokens.size >= 16) {
            rejectedAuthTokens.firstOrNull()?.let { rejectedAuthTokens.remove(it) }
        }
        if (rejectedAuthTokens.add(clean)) {
            _uiState.update { it.copy(rejectedAuthTokens = rejectedAuthTokens.toSet()) }
        }
    }

    private fun handleAuthExpired() {
        val currentState = _uiState.value
        if (loginJob?.isActive == true || currentState.runSilentWebAuth || currentState.showInteractiveWebLogin) {
            return
        }
        activeFetchGeneration++
        activeFetchJob?.cancel()
        prefetchJob?.cancel()
        silentAuthTimeoutJob?.cancel()

        loginJob = viewModelScope.launch {
            val expiredToken = repository.loadStoredSession().token
            recordRejectedToken(expiredToken)
            repository.clearAuthToken()
            consecutiveAuthRetries++
            if (consecutiveAuthRetries > MAX_CONSECUTIVE_AUTO_LOGIN_RETRIES) {
                _uiState.update {
                    it.copy(
                        authStatus = AuthStatus.NEEDS_MANUAL_LOGIN,
                        runSilentWebAuth = false,
                        isLoading = false,
                        isRefreshing = false,
                        scanProgress = ScanProgress(),
                        errorMessage = "后台登录态连续失效（可能已在其他设备登录或需要验证码），已自动清理旧会话。请点击“重新加载”或“网页验证登录”。"
                    )
                }
                return@launch
            }
            startAutoLoginInternal(skipDirectLogin = consecutiveAuthRetries >= 2)
        }
    }

    private fun startAutoLogin(skipDirectLogin: Boolean = false) {
        activeFetchGeneration++
        activeFetchJob?.cancel()
        loginJob?.cancel()
        prefetchJob?.cancel()
        silentAuthTimeoutJob?.cancel()
        loginJob = viewModelScope.launch {
            startAutoLoginInternal(skipDirectLogin = skipDirectLogin)
        }
    }

    private suspend fun startAutoLoginInternal(skipDirectLogin: Boolean) {
        _uiState.update { state ->
            val hasWarmData = state.rawOrdersByTab[state.selectedTab] != null
            state.copy(
                authStatus = AuthStatus.LOGGING_IN,
                isLoading = !hasWarmData,
                isRefreshing = hasWarmData,
                errorMessage = null,
                scanProgress = ScanProgress(statusText = "正在自动登录寄信后台…")
            )
        }
        val direct = if (skipDirectLogin) {
            null
        } else {
            repository.attemptDirectLogin(rejectedAuthTokens.toSet())
        }
        if (direct != null) {
            _uiState.update {
                it.copy(
                    authStatus = AuthStatus.AUTHENTICATED,
                    runSilentWebAuth = false
                )
            }
            loadOrdersForTab(_uiState.value.selectedTab, forceRefresh = true)
        } else {
            val nextNonce = silentAuthNonceCounter.incrementAndGet()
            _uiState.update {
                it.copy(
                    runSilentWebAuth = true,
                    silentWebAuthNonce = nextNonce,
                    rejectedAuthTokens = rejectedAuthTokens.toSet(),
                    scanProgress = ScanProgress(statusText = "正在通过后台门户自动验证登录…")
                )
            }
            silentAuthTimeoutJob = viewModelScope.launch {
                delay(18_000L)
                if (_uiState.value.runSilentWebAuth && _uiState.value.authStatus != AuthStatus.AUTHENTICATED) {
                    _uiState.update {
                        it.copy(
                            runSilentWebAuth = false,
                            authStatus = AuthStatus.NEEDS_MANUAL_LOGIN,
                            isLoading = false,
                            isRefreshing = false,
                            scanProgress = ScanProgress(),
                            errorMessage = "自动登录超时（后台可能需要验证码或网络较慢），请点击“网页验证登录”完成一次登录。"
                        )
                    }
                }
            }
        }
    }

    private fun loadOrdersForTab(
        tab: OrderTab,
        forceRefresh: Boolean,
        fromPullToRefresh: Boolean = false
    ) {
        val generation = ++activeFetchGeneration
        activeFetchJob?.cancel()
        prefetchJob?.cancel()
        activeFetchJob = viewModelScope.launch {
            val activeProvince = _uiState.value.selectedProvinceScope
            val scopeLabel = if (activeProvince == ProvinceScope.GUANGDONG) "广东和广西" else "非广东和广西"
            _uiState.update { state ->
                val hasExistingData = state.rawOrdersByTab[tab] != null
                state.copy(
                    isLoading = !fromPullToRefresh && !hasExistingData,
                    isRefreshing = fromPullToRefresh || (forceRefresh && hasExistingData),
                    errorMessage = null,
                    scanProgress = ScanProgress(statusText = "正在筛选${scopeLabel}订单…")
                )
            }
            try {
                val cached = repository.fetchOrdersForTab(
                    tab = tab,
                    activeProvinceScope = activeProvince,
                    forceRefresh = forceRefresh,
                    onProgress = { progress ->
                        if (activeFetchGeneration == generation && _uiState.value.selectedTab == tab) {
                            _uiState.update { it.copy(scanProgress = progress) }
                        }
                    }
                )
                if (activeFetchGeneration != generation) return@launch
                consecutiveAuthRetries = 0
                val cachedLogistics = repository.getCachedLogisticsSnapshot()
                _uiState.update { state ->
                    val updatedRaw = state.rawOrdersByTab + (tab to cached.orders)
                    val updatedSync = state.lastSyncMsByTab + (tab to cached.fetchedAtMs)
                    val mergedLogistics = state.resolvedLogisticsByOrderId + cachedLogistics
                    val activeTab = state.selectedTab
                    val activeRaw = updatedRaw[activeTab].orEmpty()
                    val activeFilter = state.timeFiltersByTab[activeTab] ?: TimeFilterState()
                    val filtered = applyFilters(
                        orders = activeRaw,
                        provinceScope = state.selectedProvinceScope,
                        timeFilter = activeFilter,
                        searchQuery = state.searchQuery,
                        resolvedLogistics = mergedLogistics
                    )
                    val updatedScrollEpochs = if (forceRefresh) {
                        nextScrollEpochs(state.scrollToTopEpochByTab, *OrderTab.entries.toTypedArray())
                    } else {
                        nextScrollEpochs(state.scrollToTopEpochByTab, tab)
                    }
                    state.copy(
                        authStatus = AuthStatus.AUTHENTICATED,
                        isLoading = false,
                        isRefreshing = false,
                        scanProgress = ScanProgress(),
                        resolvedLogisticsByOrderId = mergedLogistics,
                        rawOrdersByTab = updatedRaw,
                        lastSyncMsByTab = updatedSync,
                        scrollToTopEpochByTab = updatedScrollEpochs,
                        filteredOrders = filtered,
                        totalFilteredAmount = filtered.sumOf { it.price },
                        errorMessage = null,
                        isShippedSelectionMode = if (tab == OrderTab.RECENT_SHIPPED) false else state.isShippedSelectionMode,
                        selectedShippedOrderKeys = if (tab == OrderTab.RECENT_SHIPPED) emptySet() else state.selectedShippedOrderKeys,
                        shippedSelectionAnchorKey = if (tab == OrderTab.RECENT_SHIPPED) null else state.shippedSelectionAnchorKey
                    )
                }
                val current = _uiState.value
                if (current.searchQuery.isNotBlank()) {
                    maybeEnrichLogisticsForSearch(current.searchQuery, tab, current.selectedProvinceScope)
                }
                scheduleBackgroundPrefetchOtherTabs(
                    completedTab = tab,
                    forceRefreshOther = forceRefresh
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                if (activeFetchGeneration != generation) return@launch
                handleAuthExpired()
            } catch (e: Exception) {
                if (activeFetchGeneration != generation) return@launch
                _uiState.update { state ->
                    val hasWarmData = state.rawOrdersByTab[tab] != null
                    state.copy(
                        isLoading = false,
                        isRefreshing = false,
                        scanProgress = ScanProgress(),
                        errorMessage = if (hasWarmData) null else (e.message ?: "订单数据加载失败，请检查网络后重试")
                    )
                }
            }
        }
    }

    /**
     * Silently prefetches the inactive OrderTabs at low priority right after the active tab syncs
     * so switching across 准备中 / 待发货 / 已发货 is instantaneous with zero spinner wait.
     * When [forceRefreshOther] is true (e.g. manual or foreground auto-refresh), forces a fresh
     * sync of inactive tabs and jumps their scroll positions to the newest order as well.
     */
    private fun scheduleBackgroundPrefetchOtherTabs(
        completedTab: OrderTab,
        forceRefreshOther: Boolean = false
    ) {
        val tabsToPrefetch = OrderTab.entries.filter { candidate ->
            candidate != completedTab && (
                forceRefreshOther ||
                    repository.getCachedOrders(candidate, maxAgeMs = OrderRepository.PREFETCH_SKIP_TTL_MS) == null
                )
        }
        if (tabsToPrefetch.isEmpty()) {
            return
        }
        if (_uiState.value.isShippedSelectionMode) {
            return
        }
        if (batchUiState.value.isPreparingOrders || batchUiState.value.isBatchRunning) {
            return
        }
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            delay(600L)
            for (otherTab in tabsToPrefetch) {
                if (_uiState.value.isShippedSelectionMode) return@launch
                if (_uiState.value.authStatus != AuthStatus.AUTHENTICATED) return@launch
                if (batchUiState.value.isPreparingOrders || batchUiState.value.isBatchRunning) return@launch
                try {
                    val activeProvince = _uiState.value.selectedProvinceScope
                    val cached = repository.fetchOrdersForTab(
                        tab = otherTab,
                        activeProvinceScope = activeProvince,
                        forceRefresh = forceRefreshOther,
                        onProgress = {}
                    )
                    val cachedLogistics = repository.getCachedLogisticsSnapshot()
                    _uiState.update { state ->
                        val updatedRaw = state.rawOrdersByTab + (otherTab to cached.orders)
                        val updatedSync = state.lastSyncMsByTab + (otherTab to cached.fetchedAtMs)
                        val mergedLogistics = state.resolvedLogisticsByOrderId + cachedLogistics
                        val activeTab = state.selectedTab
                        val filtered = if (activeTab == otherTab) {
                            applyFilters(
                                orders = cached.orders,
                                provinceScope = state.selectedProvinceScope,
                                timeFilter = state.activeTimeFilter,
                                searchQuery = state.searchQuery,
                                resolvedLogistics = mergedLogistics
                            )
                        } else {
                            state.filteredOrders
                        }
                        state.copy(
                            rawOrdersByTab = updatedRaw,
                            lastSyncMsByTab = updatedSync,
                            scrollToTopEpochByTab = nextScrollEpochs(state.scrollToTopEpochByTab, otherTab),
                            resolvedLogisticsByOrderId = mergedLogistics,
                            filteredOrders = filtered,
                            totalFilteredAmount = if (activeTab == otherTab) filtered.sumOf { it.price } else state.totalFilteredAmount
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Silent best-effort prefetch: never surface errors for background tab warm-up
                }
            }
        }
    }

    private fun nextScrollEpochs(
        current: Map<OrderTab, Long>,
        vararg tabs: OrderTab
    ): Map<OrderTab, Long> {
        val next = LinkedHashMap(current)
        for (tab in tabs) {
            next[tab] = (next[tab] ?: 0L) + 1L
        }
        return next
    }

    private fun applyFilterStateForTab(tab: OrderTab, newFilter: TimeFilterState) {
        _uiState.update { state ->
            val updatedFilters = state.timeFiltersByTab + (tab to newFilter)
            val raw = state.rawOrdersByTab[tab].orEmpty()
            val filtered = applyFilters(
                orders = raw,
                provinceScope = state.selectedProvinceScope,
                timeFilter = newFilter,
                searchQuery = state.searchQuery,
                resolvedLogistics = state.resolvedLogisticsByOrderId
            )
            val pruneSelection = state.isShippedSelectionMode &&
                tab == OrderTab.RECENT_SHIPPED &&
                state.selectedTab == tab
            val prunedKeys = if (pruneSelection) {
                val visible = filtered.mapTo(HashSet()) { orderSelectionKey(it) }
                state.selectedShippedOrderKeys.intersect(visible)
            } else {
                state.selectedShippedOrderKeys
            }
            state.copy(
                timeFiltersByTab = updatedFilters,
                filteredOrders = if (state.selectedTab == tab) filtered else state.filteredOrders,
                totalFilteredAmount = if (state.selectedTab == tab) filtered.sumOf { it.price } else state.totalFilteredAmount,
                selectedShippedOrderKeys = prunedKeys,
                shippedSelectionAnchorKey = if (pruneSelection) {
                    state.shippedSelectionAnchorKey?.takeIf { it in prunedKeys } ?: prunedKeys.lastOrNull()
                } else {
                    state.shippedSelectionAnchorKey
                }
            )
        }
        val state = _uiState.value
        if (state.searchQuery.isNotBlank()) {
            maybeEnrichLogisticsForSearch(state.searchQuery, tab, state.selectedProvinceScope)
        }
    }

    private fun backfillOrderTypeFromDetail(
        state: OrdersUiState,
        detail: com.example.model.OrderDetail
    ): OrdersUiState {
        val targetId = detail.id.trim()
        if (targetId.isBlank()) return state
        val resolvedType = detail.orderType.trim()
        val resolvedLabel = OrderJsonParser.resolveOrderTypeBadgeLabel(resolvedType, detail.orderName)
        if (resolvedType.isBlank() && resolvedLabel.isBlank()) return state

        var changed = false
        val updatedRaw = state.rawOrdersByTab.mapValues { (_, list) ->
            list.map { item ->
                if (item.id == targetId && (item.orderType.isBlank() || item.orderTypeLabel.isBlank())) {
                    changed = true
                    item.copy(
                        orderType = item.orderType.ifBlank { resolvedType },
                        orderTypeLabel = item.orderTypeLabel.ifBlank { resolvedLabel }
                    )
                } else {
                    item
                }
            }
        }
        if (!changed) return state
        val updatedFiltered = state.filteredOrders.map { item ->
            if (item.id == targetId && (item.orderType.isBlank() || item.orderTypeLabel.isBlank())) {
                item.copy(
                    orderType = item.orderType.ifBlank { resolvedType },
                    orderTypeLabel = item.orderTypeLabel.ifBlank { resolvedLabel }
                )
            } else {
                item
            }
        }
        return state.copy(
            rawOrdersByTab = updatedRaw,
            filteredOrders = updatedFiltered
        )
    }

    private fun applyFilters(
        orders: List<OrderItem>,
        provinceScope: ProvinceScope,
        timeFilter: TimeFilterState,
        searchQuery: String,
        resolvedLogistics: Map<String, List<String>>,
        aiOrderFilter: ActiveAiOrderFilter? = aiCoordinator.activeOrderFilter.value
    ): List<OrderItem> = filterOrders(
        orders = orders,
        provinceScope = provinceScope,
        timeFilter = timeFilter,
        searchQuery = searchQuery,
        resolvedLogistics = resolvedLogistics,
        aiOrderFilter = aiOrderFilter
    )

    companion object {
        private const val MAX_CONSECUTIVE_AUTO_LOGIN_RETRIES = 2

        fun filterOrders(
            orders: List<OrderItem>,
            provinceScope: ProvinceScope,
            timeFilter: TimeFilterState,
            searchQuery: String,
            resolvedLogistics: Map<String, List<String>>,
            aiOrderFilter: ActiveAiOrderFilter? = null
        ): List<OrderItem> {
            val baseOrders = if (aiOrderFilter != null) {
                val preFiltered = if (aiOrderFilter.intent.provinceScope == com.example.model.NlProvinceScopeIntent.KEEP) {
                    val provFiltered = orders.filter {
                        OrderJsonParser.matchesProvinceScope(it.province, provinceScope)
                    }
                    if (aiOrderFilter.intent.dateRange == com.example.model.NlDateRangeIntent.NONE &&
                        !aiOrderFilter.intent.hasExplicitTimeBounds
                    ) {
                        TimeFilterUtils.applyTimeFilter(provFiltered, timeFilter)
                    } else {
                        provFiltered
                    }
                } else {
                    orders
                }
                AiSanitizerAndQueryEngine.applyIntentLocally(
                    orders = preFiltered,
                    intent = aiOrderFilter.intent
                )
            } else {
                val provinceFiltered = orders.filter {
                    OrderJsonParser.matchesProvinceScope(it.province, provinceScope)
                }
                TimeFilterUtils.applyTimeFilter(provinceFiltered, timeFilter)
            }

            val q = searchQuery.trim()
            if (q.isEmpty()) return baseOrders

            return baseOrders.filter { order ->
                order.senderName.contains(q, ignoreCase = true) ||
                    order.receiverName.contains(q, ignoreCase = true) ||
                    order.listLogisticsNumbers.any { it.contains(q, ignoreCase = true) } ||
                    order.listLogisticsRawNote.contains(q, ignoreCase = true) ||
                    resolvedLogistics[order.id].orEmpty().any { it.contains(q, ignoreCase = true) } ||
                    order.orderNo.contains(q, ignoreCase = true)
            }
        }
    }
}
