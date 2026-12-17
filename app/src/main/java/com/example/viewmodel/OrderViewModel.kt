package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuthExpiredException
import com.example.data.OrderApiClient
import com.example.data.OrderRepository
import com.example.data.SessionStore
import com.example.model.AuthStatus
import com.example.model.LogisticsState
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.model.ScanProgress
import com.example.model.TimeFilterState
import com.example.model.TimePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OrdersUiState(
    val selectedTab: OrderTab = OrderTab.PENDING_SHIPMENT,
    val authStatus: AuthStatus = AuthStatus.CHECKING,
    val account: String = "",
    val password: String = "",
    val runSilentWebAuth: Boolean = false,
    val showInteractiveWebLogin: Boolean = false,
    val showAccountSheet: Boolean = false,
    val showCustomTimeSheet: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val scanProgress: ScanProgress = ScanProgress(),
    val rawOrdersByTab: Map<OrderTab, List<OrderItem>> = emptyMap(),
    val timeFiltersByTab: Map<OrderTab, TimeFilterState> = mapOf(
        OrderTab.PENDING_SHIPMENT to TimeFilterState(),
        OrderTab.RECENT_SHIPPED to TimeFilterState()
    ),
    val lastSyncMsByTab: Map<OrderTab, Long> = emptyMap(),
    val filteredOrders: List<OrderItem> = emptyList(),
    val totalFilteredAmount: Double = 0.0,
    val errorMessage: String? = null,
    val logisticsState: LogisticsState = LogisticsState.Idle
) {
    val activeTimeFilter: TimeFilterState
        get() = timeFiltersByTab[selectedTab] ?: TimeFilterState()

    val lastSyncMs: Long?
        get() = lastSyncMsByTab[selectedTab]

    val tabCounts: Map<OrderTab, Int>
        get() = rawOrdersByTab.mapValues { it.value.size }
}

class OrderViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = OrderRepository(
        sessionStore = SessionStore(application.applicationContext),
        apiClient = OrderApiClient()
    )

    private val _uiState = MutableStateFlow(OrdersUiState())
    val uiState: StateFlow<OrdersUiState> = _uiState.asStateFlow()

    private var activeFetchJob: Job? = null
    private var silentAuthTimeoutJob: Job? = null
    private var logisticsJob: Job? = null

    init {
        bootstrapSessionAndLoad()
    }

    private fun bootstrapSessionAndLoad() {
        viewModelScope.launch {
            val session = repository.loadStoredSession()
            _uiState.update {
                it.copy(
                    account = session.account,
                    password = session.password,
                    authStatus = if (session.token.isNotBlank()) AuthStatus.AUTHENTICATED else AuthStatus.LOGGING_IN
                )
            }
            if (session.token.isNotBlank()) {
                loadOrdersForTab(_uiState.value.selectedTab, forceRefresh = false)
            } else {
                startAutoLogin()
            }
        }
    }

    fun selectTab(tab: OrderTab) {
        if (_uiState.value.selectedTab == tab) return
        activeFetchJob?.cancel()
        _uiState.update { state ->
            val raw = state.rawOrdersByTab[tab]
            val filter = state.timeFiltersByTab[tab] ?: TimeFilterState()
            val filtered = raw?.let { TimeFilterUtils.applyTimeFilter(it, filter) } ?: emptyList()
            state.copy(
                selectedTab = tab,
                filteredOrders = filtered,
                totalFilteredAmount = filtered.sumOf { it.price },
                errorMessage = null
            )
        }
        val hasFreshCache = repository.getCachedOrders(tab) != null
        if (!hasFreshCache || _uiState.value.rawOrdersByTab[tab] == null) {
            loadOrdersForTab(tab, forceRefresh = false)
        }
    }

    fun refreshCurrentTab() {
        val currentTab = _uiState.value.selectedTab
        if (_uiState.value.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN) {
            startAutoLogin()
            return
        }
        loadOrdersForTab(currentTab, forceRefresh = true, fromPullToRefresh = true)
    }

    fun retryAfterError() {
        val state = _uiState.value
        if (state.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN) {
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
            repository.saveCredentials(account, password)
            _uiState.update {
                it.copy(
                    account = account.trim(),
                    password = password,
                    showAccountSheet = false,
                    rawOrdersByTab = emptyMap(),
                    filteredOrders = emptyList(),
                    totalFilteredAmount = 0.0,
                    errorMessage = null
                )
            }
            startAutoLogin()
        }
    }

    fun forceRelogin() {
        viewModelScope.launch {
            repository.clearAuthToken()
            _uiState.update {
                it.copy(
                    showAccountSheet = false,
                    errorMessage = null
                )
            }
            startAutoLogin()
        }
    }

    fun onWebViewTokenCaptured(token: String, cookies: String, apiPrefix: String?) {
        silentAuthTimeoutJob?.cancel()
        viewModelScope.launch {
            repository.saveSessionToken(token, cookies, apiPrefix)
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
        _uiState.update { it.copy(logisticsState = LogisticsState.Loading(order)) }
        logisticsJob = viewModelScope.launch {
            val result = repository.fetchLogisticsForOrder(order)
            result.fold(
                onSuccess = { parsed ->
                    _uiState.update {
                        it.copy(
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
                        val relogin = repository.attemptDirectLogin()
                        if (relogin != null) {
                            val retry = repository.fetchLogisticsForOrder(order)
                            retry.fold(
                                onSuccess = { parsed ->
                                    _uiState.update {
                                        it.copy(
                                            logisticsState = LogisticsState.Success(
                                                order = order,
                                                numbers = parsed.numbers,
                                                rawNote = parsed.rawNote
                                            )
                                        )
                                    }
                                },
                                onFailure = { retryErr ->
                                    _uiState.update {
                                        it.copy(
                                            logisticsState = LogisticsState.Error(
                                                order = order,
                                                message = retryErr.message ?: "物流单号读取失败"
                                            )
                                        )
                                    }
                                }
                            )
                            return@launch
                        }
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
        _uiState.update { it.copy(logisticsState = LogisticsState.Idle) }
    }

    private fun startAutoLogin() {
        activeFetchJob?.cancel()
        silentAuthTimeoutJob?.cancel()
        _uiState.update {
            it.copy(
                authStatus = AuthStatus.LOGGING_IN,
                isLoading = true,
                isRefreshing = false,
                errorMessage = null,
                scanProgress = ScanProgress(statusText = "正在自动登录寄信后台…")
            )
        }
        viewModelScope.launch {
            val direct = repository.attemptDirectLogin()
            if (direct != null) {
                _uiState.update {
                    it.copy(
                        authStatus = AuthStatus.AUTHENTICATED,
                        runSilentWebAuth = false
                    )
                }
                loadOrdersForTab(_uiState.value.selectedTab, forceRefresh = true)
            } else {
                // Direct REST route didn't match; invoke silent background WebView auto-login
                _uiState.update {
                    it.copy(
                        runSilentWebAuth = true,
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
                                errorMessage = "自动登录超时（后台可能需要验证码或网络较慢），请点击“网页验证登录”完成一次登录。"
                            )
                        }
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
        activeFetchJob?.cancel()
        activeFetchJob = viewModelScope.launch {
            _uiState.update { state ->
                val hasExistingData = state.rawOrdersByTab[tab] != null
                state.copy(
                    isLoading = !fromPullToRefresh && !hasExistingData,
                    isRefreshing = fromPullToRefresh || (forceRefresh && hasExistingData),
                    errorMessage = null,
                    scanProgress = ScanProgress(statusText = "正在筛选广东省订单…")
                )
            }
            try {
                val cached = repository.fetchGuangdongOrders(
                    tab = tab,
                    forceRefresh = forceRefresh,
                    onProgress = { progress ->
                        if (_uiState.value.selectedTab == tab) {
                            _uiState.update { it.copy(scanProgress = progress) }
                        }
                    }
                )
                _uiState.update { state ->
                    val updatedRaw = state.rawOrdersByTab + (tab to cached.orders)
                    val updatedSync = state.lastSyncMsByTab + (tab to cached.fetchedAtMs)
                    val activeTab = state.selectedTab
                    val activeRaw = updatedRaw[activeTab].orEmpty()
                    val activeFilter = state.timeFiltersByTab[activeTab] ?: TimeFilterState()
                    val filtered = TimeFilterUtils.applyTimeFilter(activeRaw, activeFilter)
                    state.copy(
                        authStatus = AuthStatus.AUTHENTICATED,
                        isLoading = false,
                        isRefreshing = false,
                        rawOrdersByTab = updatedRaw,
                        lastSyncMsByTab = updatedSync,
                        filteredOrders = filtered,
                        totalFilteredAmount = filtered.sumOf { it.price },
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthExpiredException) {
                repository.clearAuthToken()
                startAutoLogin()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = e.message ?: "订单数据加载失败，请检查网络后重试"
                    )
                }
            }
        }
    }

    private fun applyFilterStateForTab(tab: OrderTab, newFilter: TimeFilterState) {
        _uiState.update { state ->
            val updatedFilters = state.timeFiltersByTab + (tab to newFilter)
            val raw = state.rawOrdersByTab[tab].orEmpty()
            val filtered = TimeFilterUtils.applyTimeFilter(raw, newFilter)
            state.copy(
                timeFiltersByTab = updatedFilters,
                filteredOrders = if (state.selectedTab == tab) filtered else state.filteredOrders,
                totalFilteredAmount = if (state.selectedTab == tab) filtered.sumOf { it.price } else state.totalFilteredAmount
            )
        }
    }
}
