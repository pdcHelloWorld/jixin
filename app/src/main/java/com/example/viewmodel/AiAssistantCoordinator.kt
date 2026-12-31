package com.example.viewmodel

import com.example.data.AiPreferencesStore
import com.example.data.AiSanitizerAndQueryEngine
import com.example.data.GeminiApiException
import com.example.data.GeminiDirectClient
import com.example.model.ActiveAiOrderFilter
import com.example.model.AiBriefingState
import com.example.model.AiCallUsageMetadata
import com.example.model.AiConnectionTestState
import com.example.model.AiErrorKind
import com.example.model.AiSettingsState
import com.example.model.AiThinkingLevel
import com.example.model.AnalyticsUiState
import com.example.model.NlOrderQueryResult
import com.example.model.NlOrderQueryUiState
import com.example.model.NlQueryPhase
import com.example.model.OrderItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Gemini 3.5 Flash-Lite settings, Keystore-backed encrypted key lifecycle,
 * local usage statistics, Data Analytics briefings, and hybrid natural-language order search.
 */
class AiAssistantCoordinator(
    private val store: AiPreferencesStore,
    private val client: GeminiDirectClient,
    private val scope: CoroutineScope
) {
    private val _settingsState = MutableStateFlow(AiSettingsState())
    val settingsState: StateFlow<AiSettingsState> = _settingsState.asStateFlow()

    private val _briefingState = MutableStateFlow<AiBriefingState>(AiBriefingState.Idle)
    val briefingState: StateFlow<AiBriefingState> = _briefingState.asStateFlow()

    private val _nlQueryState = MutableStateFlow(NlOrderQueryUiState())
    val nlQueryState: StateFlow<NlOrderQueryUiState> = _nlQueryState.asStateFlow()

    private val _activeOrderFilter = MutableStateFlow<ActiveAiOrderFilter?>(null)
    val activeOrderFilter: StateFlow<ActiveAiOrderFilter?> = _activeOrderFilter.asStateFlow()

    private var testJob: Job? = null
    private var briefingJob: Job? = null
    private var nlQueryJob: Job? = null

    fun loadInitialSettings() {
        scope.launch {
            val snap = store.loadSnapshot()
            _settingsState.update {
                it.copy(
                    isInitialized = true,
                    enabled = snap.enabled,
                    hasApiKey = snap.hasEncryptedKey,
                    maskedKeyPreview = snap.maskedKeyPreview,
                    keyNeedsReentry = snap.keyNeedsReentry,
                    usageStats = snap.usageStats
                )
            }
        }
    }

    fun setAiEnabled(enabled: Boolean) {
        scope.launch {
            store.setEnabled(enabled)
            _settingsState.update {
                it.copy(
                    enabled = enabled,
                    statusNotice = if (enabled && !it.hasApiKey) {
                        "请填写并保存 Google AI Studio API Key 后即可使用 AI 功能"
                    } else {
                        null
                    }
                )
            }
            if (!enabled) {
                cancelAllAiRequests()
                _briefingState.value = AiBriefingState.Idle
                _nlQueryState.value = NlOrderQueryUiState()
                _activeOrderFilter.value = null
            }
        }
    }

    fun saveApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.length < 10) {
            _settingsState.update {
                it.copy(statusNotice = "密钥格式过短，请粘贴完整的 Google AI Studio API Key")
            }
            return
        }
        _settingsState.update { it.copy(isSavingKey = true, statusNotice = null) }
        scope.launch {
            try {
                val preview = store.saveEncryptedApiKey(clean)
                _settingsState.update {
                    it.copy(
                        isSavingKey = false,
                        hasApiKey = true,
                        maskedKeyPreview = preview,
                        keyNeedsReentry = false,
                        testState = AiConnectionTestState.Idle,
                        statusNotice = "API Key 已通过系统 Keystore 加密保存至本机"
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
        cancelAllAiRequests()
        scope.launch {
            store.clearApiKey()
            _settingsState.update {
                it.copy(
                    hasApiKey = false,
                    maskedKeyPreview = "",
                    keyNeedsReentry = false,
                    testState = AiConnectionTestState.Idle,
                    statusNotice = "已清除本地保存的 API Key"
                )
            }
            _briefingState.value = AiBriefingState.Idle
            _nlQueryState.value = NlOrderQueryUiState()
            _activeOrderFilter.value = null
        }
    }

    fun testConnection() {
        testJob?.cancel()
        _settingsState.update {
            it.copy(
                testState = AiConnectionTestState.Testing,
                statusNotice = null
            )
        }
        testJob = scope.launch {
            val apiKey = store.readDecryptedApiKey()
            if (apiKey.isNullOrBlank()) {
                _settingsState.update {
                    it.copy(
                        testState = AiConnectionTestState.Error(
                            message = "请先保存有效的 API Key",
                            kind = AiErrorKind.MISSING_KEY
                        )
                    )
                }
                return@launch
            }
            try {
                val result = client.generateContent(
                    apiKey = apiKey,
                    systemInstruction = "你是一个连通性测试助手。",
                    userPrompt = "请仅回复两个字：正常",
                    thinkingLevel = AiThinkingLevel.MINIMAL,
                    maxOutputTokens = 64
                )
                val updatedStats = store.recordCall(succeeded = true, usage = result.usage)
                _settingsState.update {
                    it.copy(
                        usageStats = updatedStats,
                        testState = AiConnectionTestState.Success(
                            latencyMs = result.latencyMs,
                            totalTokens = result.usage.totalTokens
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiApiException) {
                val updatedStats = if (e.kind != AiErrorKind.MISSING_KEY) {
                    store.recordCall(succeeded = false, usage = e.usage)
                } else {
                    _settingsState.value.usageStats
                }
                _settingsState.update {
                    it.copy(
                        usageStats = updatedStats,
                        testState = AiConnectionTestState.Error(
                            message = e.message,
                            kind = e.kind
                        )
                    )
                }
            } catch (e: Exception) {
                val updatedStats = store.recordCall(succeeded = false, usage = null)
                _settingsState.update {
                    it.copy(
                        usageStats = updatedStats,
                        testState = AiConnectionTestState.Error(
                            message = e.message ?: "直连 Google AI Studio 失败",
                            kind = AiErrorKind.UNKNOWN
                        )
                    )
                }
            }
        }
    }

    fun resetUsageStats() {
        scope.launch {
            val fresh = store.resetUsageStats()
            _settingsState.update {
                it.copy(
                    usageStats = fresh,
                    statusNotice = "本地调用统计已重置"
                )
            }
        }
    }

    fun dismissStatusNotice() {
        _settingsState.update { it.copy(statusNotice = null) }
    }

    fun onAnalyticsScopeChanged(currentAnalytics: AnalyticsUiState) {
        val currentBrief = _briefingState.value
        if (currentBrief is AiBriefingState.Success) {
            val latestSig = AiSanitizerAndQueryEngine.buildAnalyticsScopeSignature(currentAnalytics)
            val stale = latestSig != currentBrief.scopeSignature
            if (stale != currentBrief.isStale) {
                _briefingState.value = currentBrief.copy(isStale = stale)
            }
        }
    }

    fun generateAnalyticsBriefing(analyticsState: AnalyticsUiState) {
        val settings = _settingsState.value
        if (!settings.enabled || !settings.hasApiKey) {
            _briefingState.value = AiBriefingState.Error(
                message = "请先在设置中启用 AI 功能并保存 API Key",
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
            val apiKey = store.readDecryptedApiKey()
            if (apiKey.isNullOrBlank()) {
                _briefingState.value = AiBriefingState.Error(
                    message = "无法读取本地加密密钥，请前往设置重新填写 API Key",
                    kind = AiErrorKind.MISSING_KEY
                )
                return@launch
            }
            val prompt = AiSanitizerAndQueryEngine.buildAnalyticsBriefingPrompt(analyticsState)
            try {
                val res = client.generateContent(
                    apiKey = apiKey,
                    systemInstruction = AiSanitizerAndQueryEngine.ANALYTICS_SYSTEM_INSTRUCTION,
                    userPrompt = prompt,
                    thinkingLevel = AiThinkingLevel.LOW,
                    maxOutputTokens = 1024
                )
                val updatedStats = store.recordCall(succeeded = true, usage = res.usage)
                _settingsState.update { it.copy(usageStats = updatedStats) }
                _briefingState.value = AiBriefingState.Success(
                    markdown = res.text,
                    scopeSignature = scopeSignature,
                    scopeLabel = scopeLabel,
                    generatedAtMs = System.currentTimeMillis(),
                    totalTokens = res.usage.totalTokens,
                    isStale = false
                )
            } catch (e: CancellationException) {
                if (_briefingState.value is AiBriefingState.Loading) {
                    _briefingState.value = AiBriefingState.Idle
                }
                throw e
            } catch (e: GeminiApiException) {
                recordFailureIfDispatched(e.kind, e.usage)
                _briefingState.value = AiBriefingState.Error(
                    message = e.message,
                    kind = e.kind
                )
            } catch (e: Exception) {
                recordFailureIfDispatched(AiErrorKind.UNKNOWN, null)
                _briefingState.value = AiBriefingState.Error(
                    message = e.message ?: "生成经营简报失败，请稍后重试",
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
        if (!settings.enabled || !settings.hasApiKey) {
            _nlQueryState.update {
                it.copy(
                    phase = NlQueryPhase.Error(
                        message = "请先在设置中启用 AI 功能并保存 API Key",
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
            val apiKey = store.readDecryptedApiKey()
            if (apiKey.isNullOrBlank()) {
                _nlQueryState.update {
                    it.copy(
                        phase = NlQueryPhase.Error(
                            message = "无法读取本地加密密钥，请前往设置重新填写 API Key",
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
                val res = client.generateContent(
                    apiKey = apiKey,
                    systemInstruction = AiSanitizerAndQueryEngine.NL_QUERY_SYSTEM_INSTRUCTION,
                    userPrompt = prompt,
                    thinkingLevel = AiThinkingLevel.MINIMAL,
                    maxOutputTokens = 512,
                    jsonOutput = true
                )
                val updatedStats = store.recordCall(succeeded = true, usage = res.usage)
                _settingsState.update { it.copy(usageStats = updatedStats) }

                val parsed = AiSanitizerAndQueryEngine.parseNlQueryResponse(res.text)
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
                recordFailureIfDispatched(e.kind, e.usage)
                _nlQueryState.update {
                    it.copy(
                        phase = NlQueryPhase.Error(
                            message = e.message,
                            kind = e.kind
                        )
                    )
                }
            } catch (e: Exception) {
                recordFailureIfDispatched(AiErrorKind.UNKNOWN, null)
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

    fun applyFilterFromResult(result: NlOrderQueryResult) {
        if (!result.intent.hasFilterCriteria) return
        _activeOrderFilter.value = ActiveAiOrderFilter(
            querySummary = result.originalQuery.take(24),
            intent = result.intent,
            chips = result.filterChips
        )
        _nlQueryState.update { it.copy(isSheetOpen = false) }
    }

    fun clearActiveOrderFilter() {
        _activeOrderFilter.value = null
    }

    private suspend fun recordFailureIfDispatched(kind: AiErrorKind, usage: AiCallUsageMetadata?) {
        if (kind == AiErrorKind.MISSING_KEY || kind == AiErrorKind.EMPTY_DATA) return
        val updatedStats = store.recordCall(succeeded = false, usage = usage)
        _settingsState.update { it.copy(usageStats = updatedStats) }
    }

    private fun cancelAllAiRequests() {
        testJob?.cancel()
        briefingJob?.cancel()
        nlQueryJob?.cancel()
    }
}
