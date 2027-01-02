package com.example.viewmodel

import com.example.data.AiGatewayClient
import com.example.data.AiPreferencesStore
import com.example.data.AiSanitizerAndQueryEngine
import com.example.data.AnalyticsAiInsightsEngine
import com.example.data.GeminiApiException
import com.example.data.GeminiDirectClient
import com.example.model.ActiveAiOrderFilter
import com.example.model.AiBriefingState
import com.example.model.AiCallUsageMetadata
import com.example.model.AiConnectionTestState
import com.example.model.AiErrorKind
import com.example.model.AiHubActionType
import com.example.model.AiHubEntry
import com.example.model.AiHubTargetTab
import com.example.model.AiHubUiState
import com.example.model.AiProvider
import com.example.model.AiProviderKeyState
import com.example.model.AiSettingsState
import com.example.model.AiThinkingLevel
import com.example.model.AiUsageStats
import com.example.model.AnalyticsQaMessage
import com.example.model.AnalyticsQaUiState
import com.example.model.AnalyticsUiState
import com.example.model.NlOrderQueryResult
import com.example.model.NlOrderQueryUiState
import com.example.model.NlQueryPhase
import com.example.model.OrderItem
import com.example.model.OrderTab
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

/**
 * Coordinates multi-provider AI settings (Google AI Studio & Qiniu Cloud),
 * Keystore-backed encrypted key lifecycle, local usage statistics with per-provider reset hours,
 * Data Analytics briefings, and the unified AI Hub command engine.
 */
class AiAssistantCoordinator(
    private val store: AiPreferencesStore,
    private val gatewayClient: AiGatewayClient,
    private val scope: CoroutineScope
) {
    constructor(
        store: AiPreferencesStore,
        client: GeminiDirectClient,
        scope: CoroutineScope
    ) : this(
        store = store,
        gatewayClient = AiGatewayClient(geminiClient = client),
        scope = scope
    )

    private val _settingsState = MutableStateFlow(AiSettingsState())
    val settingsState: StateFlow<AiSettingsState> = _settingsState.asStateFlow()

    private val _briefingState = MutableStateFlow<AiBriefingState>(AiBriefingState.Idle)
    val briefingState: StateFlow<AiBriefingState> = _briefingState.asStateFlow()

    private val _analyticsQaState = MutableStateFlow(AnalyticsQaUiState())
    val analyticsQaState: StateFlow<AnalyticsQaUiState> = _analyticsQaState.asStateFlow()

    private val _nlQueryState = MutableStateFlow(NlOrderQueryUiState())
    val nlQueryState: StateFlow<NlOrderQueryUiState> = _nlQueryState.asStateFlow()

    private val _aiHubState = MutableStateFlow(AiHubUiState())
    val aiHubState: StateFlow<AiHubUiState> = _aiHubState.asStateFlow()

    private val _activeOrderFilter = MutableStateFlow<ActiveAiOrderFilter?>(null)
    val activeOrderFilter: StateFlow<ActiveAiOrderFilter?> = _activeOrderFilter.asStateFlow()

    private var testJob: Job? = null
    private var briefingJob: Job? = null
    private var qaJob: Job? = null
    private var nlQueryJob: Job? = null
    private var aiHubJob: Job? = null
    private var qaMessageSeq: Long = 0L
    private var aiHubEntrySeq: Long = 0L

    fun loadInitialSettings() {
        scope.launch {
            val snap = store.loadSnapshot()
            val stableProvider = AiProvider.GOOGLE
            val googleKeyState = snap.providerKeys[stableProvider] ?: AiProviderKeyState(
                hasApiKey = snap.hasEncryptedKey,
                maskedKeyPreview = snap.maskedKeyPreview,
                keyNeedsReentry = snap.keyNeedsReentry
            )
            val googleUsage = snap.providerUsageStats[stableProvider] ?: snap.usageStats
            _settingsState.update {
                it.copy(
                    isInitialized = true,
                    enabled = snap.enabled,
                    selectedProvider = stableProvider,
                    providerKeys = snap.providerKeys,
                    providerUsageStats = snap.providerUsageStats,
                    hasApiKey = googleKeyState.hasApiKey,
                    maskedKeyPreview = googleKeyState.maskedKeyPreview,
                    keyNeedsReentry = googleKeyState.keyNeedsReentry,
                    usageStats = googleUsage
                )
            }
        }
    }

    fun selectProvider(provider: AiProvider) {
        if (_settingsState.value.selectedProvider == provider) return
        testJob?.cancel()
        scope.launch {
            store.setSelectedProvider(provider)
            _settingsState.update { state ->
                val keyState = state.providerKeys[provider] ?: AiProviderKeyState()
                val usage = state.providerUsageStats[provider] ?: AiUsageStats()
                state.copy(
                    selectedProvider = provider,
                    hasApiKey = keyState.hasApiKey,
                    maskedKeyPreview = keyState.maskedKeyPreview,
                    keyNeedsReentry = keyState.keyNeedsReentry,
                    usageStats = usage,
                    testState = AiConnectionTestState.Idle,
                    statusNotice = if (state.enabled && !keyState.hasApiKey) {
                        "已切换至 ${provider.displayName}，请填写并保存 API Key"
                    } else {
                        "已切换至 ${provider.displayName}（${provider.modelId}）"
                    }
                )
            }
        }
    }

    fun setAiEnabled(enabled: Boolean) {
        scope.launch {
            store.setEnabled(enabled)
            _settingsState.update {
                val p = it.selectedProvider
                it.copy(
                    enabled = enabled,
                    statusNotice = if (enabled && !it.hasApiKey) {
                        "请填写并保存 ${p.displayName} API Key 后即可使用 AI 功能"
                    } else {
                        null
                    }
                )
            }
            if (!enabled) {
                cancelAllAiRequests()
                _briefingState.value = AiBriefingState.Idle
                _analyticsQaState.value = AnalyticsQaUiState()
                _nlQueryState.value = NlOrderQueryUiState()
                _aiHubState.value = AiHubUiState()
                _activeOrderFilter.value = null
            }
        }
    }

    fun saveApiKey(rawKey: String) {
        val provider = _settingsState.value.selectedProvider
        val clean = rawKey.trim()
        if (clean.length < 10) {
            _settingsState.update {
                it.copy(statusNotice = "密钥格式过短，请粘贴完整的 ${provider.displayName} API Key")
            }
            return
        }
        _settingsState.update { it.copy(isSavingKey = true, statusNotice = null) }
        scope.launch {
            try {
                val preview = store.saveEncryptedApiKey(clean, provider)
                val updatedKeyState = AiProviderKeyState(
                    hasApiKey = true,
                    maskedKeyPreview = preview,
                    keyNeedsReentry = false
                )
                _settingsState.update { state ->
                    val newMap = state.providerKeys + (provider to updatedKeyState)
                    val isSelected = state.selectedProvider == provider
                    state.copy(
                        isSavingKey = false,
                        providerKeys = newMap,
                        hasApiKey = if (isSelected) true else state.hasApiKey,
                        maskedKeyPreview = if (isSelected) preview else state.maskedKeyPreview,
                        keyNeedsReentry = if (isSelected) false else state.keyNeedsReentry,
                        testState = if (isSelected) AiConnectionTestState.Idle else state.testState,
                        statusNotice = "${provider.displayName} 密钥已通过系统 Keystore 加密保存至本机"
                    )
                }
            } catch (e: Exception) {
                _settingsState.update {
                    it.copy(
                        isSavingKey = false,
                        statusNotice = "加密保存失败：${e.message ?: "系统密钥库暂不可用"}"
                    )
                }
            }
        }
    }

    fun clearApiKey() {
        val provider = _settingsState.value.selectedProvider
        cancelAllAiRequests()
        scope.launch {
            store.clearApiKey(provider)
            val emptyKey = AiProviderKeyState()
            _settingsState.update { state ->
                val newMap = state.providerKeys + (provider to emptyKey)
                val isSelected = state.selectedProvider == provider
                state.copy(
                    providerKeys = newMap,
                    hasApiKey = if (isSelected) false else state.hasApiKey,
                    maskedKeyPreview = if (isSelected) "" else state.maskedKeyPreview,
                    keyNeedsReentry = if (isSelected) false else state.keyNeedsReentry,
                    testState = if (isSelected) AiConnectionTestState.Idle else state.testState,
                    statusNotice = "已清除本地保存的 ${provider.displayName} API Key"
                )
            }
            _briefingState.value = AiBriefingState.Idle
            _analyticsQaState.value = AnalyticsQaUiState()
            _nlQueryState.value = NlOrderQueryUiState()
            _activeOrderFilter.value = null
        }
    }

    fun testConnection() {
        val provider = _settingsState.value.selectedProvider
        testJob?.cancel()
        _settingsState.update {
            it.copy(
                testState = AiConnectionTestState.Testing,
                statusNotice = null
            )
        }
        testJob = scope.launch {
            val apiKey = store.readDecryptedApiKey(provider)
            if (apiKey.isNullOrBlank()) {
                _settingsState.update {
                    it.copy(
                        testState = AiConnectionTestState.Error(
                            message = "请先保存有效的 ${provider.displayName} API Key",
                            kind = AiErrorKind.MISSING_KEY
                        )
                    )
                }
                return@launch
            }
            try {
                val result = gatewayClient.generateContent(
                    provider = provider,
                    apiKey = apiKey,
                    systemInstruction = "你是一个连通性测试助手。",
                    userPrompt = "请仅回复两个字：正常",
                    thinkingLevel = AiThinkingLevel.MINIMAL,
                    maxOutputTokens = 64
                )
                val updatedStats = store.recordCall(
                    succeeded = true,
                    usage = result.usage,
                    provider = provider
                )
                applyUpdatedUsageStats(provider, updatedStats)
                _settingsState.update {
                    it.copy(
                        testState = AiConnectionTestState.Success(
                            latencyMs = result.latencyMs,
                            totalTokens = result.usage.totalTokens
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiApiException) {
                if (e.kind != AiErrorKind.MISSING_KEY) {
                    val updatedStats = store.recordCall(
                        succeeded = false,
                        usage = e.usage,
                        provider = provider
                    )
                    applyUpdatedUsageStats(provider, updatedStats)
                }
                _settingsState.update {
                    it.copy(
                        testState = AiConnectionTestState.Error(
                            message = e.message,
                            kind = e.kind
                        )
                    )
                }
            } catch (e: Exception) {
                val updatedStats = store.recordCall(
                    succeeded = false,
                    usage = null,
                    provider = provider
                )
                applyUpdatedUsageStats(provider, updatedStats)
                _settingsState.update {
                    it.copy(
                        testState = AiConnectionTestState.Error(
                            message = e.message ?: "直连 ${provider.displayName} 失败",
                            kind = AiErrorKind.UNKNOWN
                        )
                    )
                }
            }
        }
    }

    fun resetUsageStats() {
        val provider = _settingsState.value.selectedProvider
        scope.launch {
            val fresh = store.resetUsageStats(provider)
            applyUpdatedUsageStats(provider, fresh)
            _settingsState.update {
                it.copy(statusNotice = "${provider.displayName} 本地调用统计已重置")
            }
        }
    }

    fun dismissStatusNotice() {
        _settingsState.update { it.copy(statusNotice = null) }
    }

    private fun applyUpdatedUsageStats(provider: AiProvider, stats: AiUsageStats) {
        _settingsState.update { state ->
            val map = state.providerUsageStats + (provider to stats)
            state.copy(
                providerUsageStats = map,
                usageStats = if (state.selectedProvider == provider) stats else state.usageStats
            )
        }
    }

    fun onAnalyticsScopeChanged(currentAnalytics: AnalyticsUiState) {
        val latestSig = AiSanitizerAndQueryEngine.buildAnalyticsScopeSignature(currentAnalytics)
        val currentBrief = _briefingState.value
        if (currentBrief is AiBriefingState.Success) {
            val stale = latestSig != currentBrief.scopeSignature
            if (stale != currentBrief.isStale) {
                _briefingState.value = currentBrief.copy(isStale = stale)
            }
        }
        val currentQa = _analyticsQaState.value
        if (currentQa.messages.isNotEmpty() && currentQa.scopeSignature.isNotEmpty()) {
            val qaStale = latestSig != currentQa.scopeSignature
            if (qaStale != currentQa.isStale) {
                _analyticsQaState.value = currentQa.copy(isStale = qaStale)
            }
        }
    }

    fun generateAnalyticsBriefing(
        analyticsState: AnalyticsUiState,
        currentRawOrders: List<OrderItem>,
        previousRawOrders: List<OrderItem>?
    ) {
        val settings = _settingsState.value
        val provider = settings.selectedProvider
        if (!settings.enabled || !settings.hasApiKey) {
            _briefingState.value = AiBriefingState.Error(
                message = "请先在设置中启用 AI 功能并保存 ${provider.displayName} API Key",
                kind = AiErrorKind.MISSING_KEY
            )
            return
        }
        if (analyticsState.summary.orderCount <= 0) {
            _briefingState.value = AiBriefingState.Error(
                message = "当前筛选范围内暂无订单数据，请调整时间或地区后再生成简报",
                kind = AiErrorKind.EMPTY_DATA
            )
            return
        }

        val scopeSignature = AiSanitizerAndQueryEngine.buildAnalyticsScopeSignature(analyticsState)
        val scopeLabel = "${analyticsState.selectedRegion.displayLabel()} · ${analyticsState.selectedTimeRange.label}"
        briefingJob?.cancel()
        _briefingState.value = AiBriefingState.Loading(scopeLabel = scopeLabel)

        briefingJob = scope.launch {
            val apiKey = store.readDecryptedApiKey(provider)
            if (apiKey.isNullOrBlank()) {
                _briefingState.value = AiBriefingState.Error(
                    message = "无法读取本地加密密钥，请前往设置重新填写 ${provider.displayName} API Key",
                    kind = AiErrorKind.MISSING_KEY
                )
                return@launch
            }
            val (snapshot, prompt) = withContext(Dispatchers.Default) {
                val snap = AnalyticsAiInsightsEngine.buildDeepSnapshot(
                    state = analyticsState,
                    currentRawOrders = currentRawOrders,
                    previousRawOrders = previousRawOrders
                )
                val builtPrompt = AnalyticsAiInsightsEngine.buildBriefingUserPrompt(analyticsState, snap)
                snap to builtPrompt
            }
            try {
                val res = gatewayClient.generateContent(
                    provider = provider,
                    apiKey = apiKey,
                    systemInstruction = AnalyticsAiInsightsEngine.ANALYTICS_ATTRIBUTION_SYSTEM_INSTRUCTION,
                    userPrompt = prompt,
                    thinkingLevel = AiThinkingLevel.LOW,
                    maxOutputTokens = 1024
                )
                val updatedStats = store.recordCall(succeeded = true, usage = res.usage, provider = provider)
                applyUpdatedUsageStats(provider, updatedStats)
                _briefingState.value = AiBriefingState.Success(
                    markdown = res.text,
                    scopeSignature = scopeSignature,
                    scopeLabel = scopeLabel,
                    generatedAtMs = System.currentTimeMillis(),
                    totalTokens = res.usage.totalTokens,
                    isStale = false,
                    hasExactMomComparison = snapshot.hasExactPreviousPeriod
                )
            } catch (e: CancellationException) {
                if (_briefingState.value is AiBriefingState.Loading) {
                    _briefingState.value = AiBriefingState.Idle
                }
                throw e
            } catch (e: GeminiApiException) {
                recordFailureIfDispatched(provider, e.kind, e.usage)
                _briefingState.value = AiBriefingState.Error(
                    message = e.message,
                    kind = e.kind
                )
            } catch (e: Exception) {
                recordFailureIfDispatched(provider, AiErrorKind.UNKNOWN, null)
                _briefingState.value = AiBriefingState.Error(
                    message = e.message ?: "生成归因简报失败，请稍后重试",
                    kind = AiErrorKind.UNKNOWN
                )
            }
        }
    }

    fun cancelAnalyticsBriefing() {
        briefingJob?.cancel()
        briefingJob = null
        if (_briefingState.value is AiBriefingState.Loading) {
            _briefingState.value = AiBriefingState.Idle
        }
    }

    fun clearAnalyticsBriefing() {
        briefingJob?.cancel()
        _briefingState.value = AiBriefingState.Idle
    }

    fun updateAnalyticsQaInput(text: String) {
        _analyticsQaState.update { it.copy(inputText = text) }
    }

    fun submitAnalyticsQa(
        analyticsState: AnalyticsUiState,
        currentRawOrders: List<OrderItem>,
        previousRawOrders: List<OrderItem>?,
        questionOverride: String? = null
    ) {
        val rawQuestion = (questionOverride ?: _analyticsQaState.value.inputText).trim()
        if (rawQuestion.isEmpty()) return

        val settings = _settingsState.value
        val provider = settings.selectedProvider
        val scopeSignature = AiSanitizerAndQueryEngine.buildAnalyticsScopeSignature(analyticsState)
        if (!settings.enabled || !settings.hasApiKey) {
            val msgId = ++qaMessageSeq
            _analyticsQaState.update { state ->
                val cleaned = state.messages.filterNot { it.isLoading }
                state.copy(
                    inputText = if (questionOverride == null) "" else state.inputText,
                    messages = cleaned + AnalyticsQaMessage(
                        id = msgId,
                        question = rawQuestion,
                        errorMessage = "请先在设置中启用 AI 功能并保存 ${provider.displayName} API Key"
                    ),
                    scopeSignature = scopeSignature,
                    isStale = false
                )
            }
            return
        }
        if (analyticsState.summary.orderCount <= 0) {
            val msgId = ++qaMessageSeq
            _analyticsQaState.update { state ->
                val cleaned = state.messages.filterNot { it.isLoading }
                state.copy(
                    inputText = if (questionOverride == null) "" else state.inputText,
                    messages = cleaned + AnalyticsQaMessage(
                        id = msgId,
                        question = rawQuestion,
                        errorMessage = "当前筛选范围内暂无订单数据，请调整时间或地区后再追问"
                    ),
                    scopeSignature = scopeSignature,
                    isStale = false
                )
            }
            return
        }

        qaJob?.cancel()
        val msgId = ++qaMessageSeq
        val existingHistory = _analyticsQaState.value.let { current ->
            if (current.scopeSignature == scopeSignature) {
                current.messages.filter { !it.isLoading && !it.answerMarkdown.isNullOrBlank() }
            } else {
                emptyList()
            }
        }
        _analyticsQaState.update { state ->
            val baseMessages = if (state.scopeSignature == scopeSignature) {
                state.messages.filterNot { it.isLoading }
            } else {
                emptyList()
            }
            state.copy(
                inputText = if (questionOverride == null) "" else state.inputText,
                messages = baseMessages + AnalyticsQaMessage(
                    id = msgId,
                    question = rawQuestion,
                    isLoading = true
                ),
                scopeSignature = scopeSignature,
                isStale = false
            )
        }

        qaJob = scope.launch {
            val apiKey = store.readDecryptedApiKey(provider)
            if (apiKey.isNullOrBlank()) {
                updateQaMessage(msgId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = "无法读取本地加密密钥，请前往设置重新填写 ${provider.displayName} API Key"
                    )
                }
                return@launch
            }
            val prompt = withContext(Dispatchers.Default) {
                val snap = AnalyticsAiInsightsEngine.buildDeepSnapshot(
                    state = analyticsState,
                    currentRawOrders = currentRawOrders,
                    previousRawOrders = previousRawOrders
                )
                AnalyticsAiInsightsEngine.buildFollowUpUserPrompt(
                    state = analyticsState,
                    snapshot = snap,
                    history = existingHistory,
                    question = rawQuestion
                )
            }
            try {
                val res = gatewayClient.generateContent(
                    provider = provider,
                    apiKey = apiKey,
                    systemInstruction = AnalyticsAiInsightsEngine.ANALYTICS_FOLLOWUP_SYSTEM_INSTRUCTION,
                    userPrompt = prompt,
                    thinkingLevel = AiThinkingLevel.LOW,
                    maxOutputTokens = 768
                )
                val updatedStats = store.recordCall(succeeded = true, usage = res.usage, provider = provider)
                applyUpdatedUsageStats(provider, updatedStats)
                updateQaMessage(msgId) {
                    it.copy(
                        isLoading = false,
                        answerMarkdown = res.text,
                        errorMessage = null,
                        totalTokens = res.usage.totalTokens
                    )
                }
            } catch (e: CancellationException) {
                _analyticsQaState.update { state ->
                    state.copy(messages = state.messages.filterNot { it.id == msgId && it.isLoading })
                }
                throw e
            } catch (e: GeminiApiException) {
                recordFailureIfDispatched(provider, e.kind, e.usage)
                updateQaMessage(msgId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message
                    )
                }
            } catch (e: Exception) {
                recordFailureIfDispatched(provider, AiErrorKind.UNKNOWN, null)
                updateQaMessage(msgId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "追问分析失败，请稍后重试"
                    )
                }
            }
        }
    }

    fun cancelAnalyticsQa() {
        qaJob?.cancel()
        qaJob = null
        _analyticsQaState.update { state ->
            state.copy(messages = state.messages.filterNot { it.isLoading })
        }
    }

    fun clearAnalyticsQa() {
        qaJob?.cancel()
        qaJob = null
        _analyticsQaState.value = AnalyticsQaUiState()
    }

    private fun updateQaMessage(id: Long, transform: (AnalyticsQaMessage) -> AnalyticsQaMessage) {
        _analyticsQaState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == id) transform(msg) else msg
                }
            )
        }
    }

    // ---------- Legacy NL Query Sheet (kept intact for compatibility) ----------

    fun openNlQuerySheet() {
        _nlQueryState.update { it.copy(isSheetOpen = true) }
    }

    fun dismissNlQuerySheet() {
        _nlQueryState.update { it.copy(isSheetOpen = false) }
    }

    fun updateNlQueryText(text: String) {
        _nlQueryState.update { it.copy(queryText = text) }
    }

    fun submitNlOrderQuery(
        queryOverride: String? = null,
        loadedOrders: List<OrderItem>,
        currentTabLabel: String,
        currentScopeLabel: String
    ) {
        val rawQuery = (queryOverride ?: _nlQueryState.value.queryText).trim()
        if (rawQuery.isEmpty()) return
        _nlQueryState.update { it.copy(queryText = rawQuery) }

        val settings = _settingsState.value
        val provider = settings.selectedProvider
        if (!settings.enabled || !settings.hasApiKey) {
            _nlQueryState.update {
                it.copy(
                    phase = NlQueryPhase.Error(
                        message = "请先在设置中启用 AI 功能并保存 ${provider.displayName} API Key",
                        kind = AiErrorKind.MISSING_KEY
                    )
                )
            }
            return
        }
        if (loadedOrders.isEmpty()) {
            _nlQueryState.update {
                it.copy(
                    phase = NlQueryPhase.Error(
                        message = "当前标签页尚未加载任何订单，请先刷新订单后再提问",
                        kind = AiErrorKind.EMPTY_DATA
                    )
                )
            }
            return
        }

        nlQueryJob?.cancel()
        _nlQueryState.update { it.copy(phase = NlQueryPhase.Loading) }
        nlQueryJob = scope.launch {
            val apiKey = store.readDecryptedApiKey(provider)
            if (apiKey.isNullOrBlank()) {
                _nlQueryState.update {
                    it.copy(
                        phase = NlQueryPhase.Error(
                            message = "无法读取本地加密密钥，请前往设置重新填写 ${provider.displayName} API Key",
                            kind = AiErrorKind.MISSING_KEY
                        )
                    )
                }
                return@launch
            }
            val nowMs = System.currentTimeMillis()
            val prompt = AiSanitizerAndQueryEngine.buildNlOrderQueryPrompt(
                userQuery = rawQuery,
                currentTabLabel = currentTabLabel,
                currentScopeLabel = currentScopeLabel,
                orders = loadedOrders,
                nowMs = nowMs
            )
            try {
                val res = gatewayClient.generateContent(
                    provider = provider,
                    apiKey = apiKey,
                    systemInstruction = AiSanitizerAndQueryEngine.NL_QUERY_SYSTEM_INSTRUCTION,
                    userPrompt = prompt,
                    thinkingLevel = AiThinkingLevel.MINIMAL,
                    maxOutputTokens = 512,
                    jsonOutput = true
                )
                val updatedStats = store.recordCall(succeeded = true, usage = res.usage, provider = provider)
                applyUpdatedUsageStats(provider, updatedStats)

                val parsed = AiSanitizerAndQueryEngine.parseNlQueryResponse(
                    rawText = res.text,
                    rawUserQuery = rawQuery,
                    nowMs = nowMs
                )
                parsed.fold(
                    onSuccess = { payload ->
                        val matched = if (payload.intent.hasFilterCriteria) {
                            AiSanitizerAndQueryEngine.applyIntentLocally(
                                orders = loadedOrders,
                                intent = payload.intent,
                                nowMs = nowMs
                            )
                        } else {
                            emptyList()
                        }
                        val chips = AiSanitizerAndQueryEngine.buildFilterChips(payload.intent)
                        _nlQueryState.update {
                            it.copy(
                                phase = NlQueryPhase.Success(
                                    NlOrderQueryResult(
                                        originalQuery = rawQuery,
                                        answerMarkdown = payload.answerMarkdown,
                                        intent = payload.intent,
                                        filterChips = chips,
                                        matchedCount = matched.size,
                                        matchedTotalAmount = matched.sumOf { o -> o.price },
                                        sourceOrderCount = loadedOrders.size,
                                        generatedAtMs = nowMs,
                                        totalTokens = res.usage.totalTokens
                                    )
                                )
                            )
                        }
                    },
                    onFailure = {
                        _nlQueryState.update {
                            it.copy(
                                phase = NlQueryPhase.Error(
                                    message = "AI 返回的筛选结构无法识别，请换一种更简短的说法重试",
                                    kind = AiErrorKind.BAD_RESPONSE
                                )
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _nlQueryState.update {
                    if (it.phase is NlQueryPhase.Loading) it.copy(phase = NlQueryPhase.Idle) else it
                }
                throw e
            } catch (e: GeminiApiException) {
                recordFailureIfDispatched(provider, e.kind, e.usage)
                _nlQueryState.update {
                    it.copy(
                        phase = NlQueryPhase.Error(
                            message = e.message,
                            kind = e.kind
                        )
                    )
                }
            } catch (e: Exception) {
                recordFailureIfDispatched(provider, AiErrorKind.UNKNOWN, null)
                _nlQueryState.update {
                    it.copy(
                        phase = NlQueryPhase.Error(
                            message = e.message ?: "直连解析失败，请稍后重试",
                            kind = AiErrorKind.UNKNOWN
                        )
                    )
                }
            }
        }
    }

    fun cancelNlOrderQuery() {
        nlQueryJob?.cancel()
        nlQueryJob = null
        _nlQueryState.update {
            if (it.phase is NlQueryPhase.Loading) it.copy(phase = NlQueryPhase.Idle) else it
        }
    }

    // ---------- Unified Center AI Hub ----------

    fun updateAiHubInput(text: String) {
        _aiHubState.update { it.copy(inputText = text) }
    }

    fun submitAiHubCommand(
        queryOverride: String? = null,
        pendingOrders: List<OrderItem>,
        shippedOrders: List<OrderItem>,
        currentTab: OrderTab,
        currentScopeLabel: String,
        defaultPhoneTail: String
    ) {
        val rawQuery = (queryOverride ?: _aiHubState.value.inputText).trim()
        if (rawQuery.isEmpty()) return

        val settings = _settingsState.value
        val provider = settings.selectedProvider
        val entryId = ++aiHubEntrySeq

        if (!settings.enabled || !settings.hasApiKey) {
            _aiHubState.update { state ->
                state.copy(
                    inputText = if (queryOverride == null) "" else state.inputText,
                    entries = state.entries + AiHubEntry(
                        id = entryId,
                        originalQuery = rawQuery,
                        errorMessage = "请先在设置中启用 AI 功能并保存 ${provider.displayName} API Key",
                        provider = provider
                    )
                )
            }
            return
        }

        aiHubJob?.cancel()
        _aiHubState.update { state ->
            state.copy(
                inputText = if (queryOverride == null) "" else state.inputText,
                isBusy = true,
                entries = state.entries.filterNot { it.isLoading } + AiHubEntry(
                    id = entryId,
                    originalQuery = rawQuery,
                    isLoading = true,
                    provider = provider
                )
            )
        }

        val currentTabLabel = when (currentTab) {
            OrderTab.PREPARING -> "准备中"
            OrderTab.PENDING_SHIPMENT -> "待发货"
            OrderTab.RECENT_SHIPPED -> "近两天已发货"
        }
        aiHubJob = scope.launch {
            val apiKey = store.readDecryptedApiKey(provider)
            if (apiKey.isNullOrBlank()) {
                updateHubEntry(entryId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = "无法读取本地加密密钥，请前往设置重新填写 ${provider.displayName} API Key"
                    )
                }
                _aiHubState.update { it.copy(isBusy = false) }
                return@launch
            }

            val nowMs = System.currentTimeMillis()
            val prompt = AiSanitizerAndQueryEngine.buildAiHubCommandPrompt(
                userQuery = rawQuery,
                currentTabLabel = currentTabLabel,
                currentScopeLabel = currentScopeLabel,
                defaultPhoneTail = defaultPhoneTail,
                pendingOrders = pendingOrders,
                shippedOrders = shippedOrders,
                nowMs = nowMs
            )

            try {
                val res = gatewayClient.generateContent(
                    provider = provider,
                    apiKey = apiKey,
                    systemInstruction = AiSanitizerAndQueryEngine.AI_HUB_SYSTEM_INSTRUCTION,
                    userPrompt = prompt,
                    thinkingLevel = AiThinkingLevel.MINIMAL,
                    maxOutputTokens = 640,
                    jsonOutput = true
                )
                val updatedStats = store.recordCall(succeeded = true, usage = res.usage, provider = provider)
                applyUpdatedUsageStats(provider, updatedStats)

                val parsed = AiSanitizerAndQueryEngine.parseAiHubCommandResponse(
                    rawText = res.text,
                    rawUserQuery = rawQuery,
                    nowMs = nowMs
                )
                parsed.fold(
                    onSuccess = { cmd ->
                        val pendingMatches = if (cmd.intent.hasFilterCriteria) {
                            AiSanitizerAndQueryEngine.applyIntentLocally(pendingOrders, cmd.intent, nowMs)
                        } else {
                            pendingOrders
                        }
                        val shippedMatches = if (cmd.intent.hasFilterCriteria) {
                            AiSanitizerAndQueryEngine.applyIntentLocally(shippedOrders, cmd.intent, nowMs)
                        } else {
                            shippedOrders
                        }
                        val activeMatches = when (cmd.actionType) {
                            AiHubActionType.BATCH_TRACK_LOGISTICS -> {
                                when (cmd.targetTab) {
                                    AiHubTargetTab.PENDING_SHIPMENT -> pendingMatches
                                    AiHubTargetTab.BOTH -> (shippedMatches + pendingMatches).distinctBy { it.id.ifBlank { it.orderNo } }
                                    else -> shippedMatches
                                }
                            }
                            AiHubActionType.SEARCH_ORDERS -> {
                                when (cmd.targetTab) {
                                    AiHubTargetTab.PENDING_SHIPMENT -> pendingMatches
                                    AiHubTargetTab.RECENT_SHIPPED -> shippedMatches
                                    AiHubTargetTab.CURRENT -> if (currentTab == OrderTab.PENDING_SHIPMENT) pendingMatches else shippedMatches
                                    AiHubTargetTab.BOTH -> pendingMatches + shippedMatches
                                }
                            }
                            else -> emptyList()
                        }
                        val chips = AiSanitizerAndQueryEngine.buildFilterChips(cmd.intent)
                        updateHubEntry(entryId) {
                            it.copy(
                                isLoading = false,
                                errorMessage = null,
                                actionType = cmd.actionType,
                                targetTab = cmd.targetTab,
                                answerMarkdown = cmd.answerMarkdown,
                                orderIntent = cmd.intent,
                                filterChips = chips,
                                matchedPendingOrders = pendingMatches,
                                matchedShippedOrders = shippedMatches,
                                matchedOrders = activeMatches,
                                matchedTotalAmount = activeMatches.sumOf { o -> o.price },
                                phoneTailOverride = cmd.phoneTailOverride,
                                analyticsRequest = cmd.analyticsRequest,
                                provider = provider,
                                totalTokens = res.usage.totalTokens
                            )
                        }
                    },
                    onFailure = {
                        updateHubEntry(entryId) {
                            it.copy(
                                isLoading = false,
                                errorMessage = "AI 返回的指令结构无法识别，请换一种更简短的说法重试"
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _aiHubState.update { state ->
                    state.copy(
                        isBusy = false,
                        entries = state.entries.filterNot { it.id == entryId && it.isLoading }
                    )
                }
                throw e
            } catch (e: GeminiApiException) {
                recordFailureIfDispatched(provider, e.kind, e.usage)
                updateHubEntry(entryId) {
                    it.copy(isLoading = false, errorMessage = e.message)
                }
            } catch (e: Exception) {
                recordFailureIfDispatched(provider, AiErrorKind.UNKNOWN, null)
                updateHubEntry(entryId) {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "指令解析失败，请稍后重试"
                    )
                }
            } finally {
                _aiHubState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun cancelAiHubCommand() {
        aiHubJob?.cancel()
        aiHubJob = null
        _aiHubState.update { state ->
            state.copy(
                isBusy = false,
                entries = state.entries.filterNot { it.isLoading }
            )
        }
    }

    fun clearAiHubHistory() {
        aiHubJob?.cancel()
        aiHubJob = null
        _aiHubState.value = AiHubUiState()
    }

    private fun updateHubEntry(id: Long, transform: (AiHubEntry) -> AiHubEntry) {
        _aiHubState.update { state ->
            state.copy(
                entries = state.entries.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    fun applyFilterFromResult(result: NlOrderQueryResult) {
        if (!result.intent.hasFilterCriteria) return
        _activeOrderFilter.value = ActiveAiOrderFilter(
            querySummary = result.originalQuery.take(24),
            intent = result.intent,
            chips = result.filterChips
        )
        _nlQueryState.update { it.copy(isSheetOpen = false) }
    }

    fun applyFilterFromHubEntry(entry: AiHubEntry) {
        if (!entry.orderIntent.hasFilterCriteria) return
        _activeOrderFilter.value = ActiveAiOrderFilter(
            querySummary = entry.originalQuery.take(24),
            intent = entry.orderIntent,
            chips = entry.filterChips
        )
    }

    fun clearActiveOrderFilter() {
        _activeOrderFilter.value = null
    }

    private suspend fun recordFailureIfDispatched(
        provider: AiProvider,
        kind: AiErrorKind,
        usage: AiCallUsageMetadata?
    ) {
        if (kind == AiErrorKind.MISSING_KEY || kind == AiErrorKind.EMPTY_DATA) return
        val updatedStats = store.recordCall(succeeded = false, usage = usage, provider = provider)
        applyUpdatedUsageStats(provider, updatedStats)
    }

    private fun cancelAllAiRequests() {
        testJob?.cancel()
        briefingJob?.cancel()
        qaJob?.cancel()
        nlQueryJob?.cancel()
        aiHubJob?.cancel()
    }
}
