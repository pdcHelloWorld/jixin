package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiCallUsageMetadata
import com.example.model.AiProvider
import com.example.model.AiProviderKeyState
import com.example.model.AiUsageStats
import com.example.util.BeijingTime
import kotlinx.coroutines.flow.first

private val Context.aiDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "youxin_ai_prefs"
)

/**
 * Pure-JVM calculator for local AI usage statistics using Beijing Time (UTC+8)
 * with configurable daily rollover hour (Google AI Studio: 16:00, Qiniu Cloud: 00:00).
 */
object AiUsageStatsCalculator {

    const val DAILY_RESET_HOUR_BEIJING = 16
    const val QINIU_DAILY_RESET_HOUR_BEIJING = 0

    fun currentDayKey(
        nowMs: Long,
        resetHourBeijing: Int = DAILY_RESET_HOUR_BEIJING
    ): String {
        val offsetMs = resetHourBeijing.coerceIn(0, 23) * BeijingTime.HOUR_MS
        return BeijingTime.formatYmd(nowMs - offsetMs)
    }

    fun normalizeForToday(
        current: AiUsageStats,
        nowMs: Long,
        resetHourBeijing: Int = DAILY_RESET_HOUR_BEIJING
    ): AiUsageStats {
        val todayKey = currentDayKey(nowMs, resetHourBeijing)
        return if (current.todayDateKey == todayKey) {
            current
        } else {
            current.copy(
                todayDateKey = todayKey,
                todayCalls = 0
            )
        }
    }

    fun recordCall(
        current: AiUsageStats,
        nowMs: Long,
        succeeded: Boolean,
        usage: AiCallUsageMetadata?,
        resetHourBeijing: Int = DAILY_RESET_HOUR_BEIJING
    ): AiUsageStats {
        val normalized = normalizeForToday(current, nowMs, resetHourBeijing)
        return normalized.copy(
            todayCalls = normalized.todayCalls + 1,
            totalCalls = normalized.totalCalls + 1,
            totalInputTokens = normalized.totalInputTokens + (usage?.inputTokens?.toLong() ?: 0L).coerceAtLeast(0L),
            totalOutputTokens = normalized.totalOutputTokens + (usage?.outputTokens?.toLong() ?: 0L).coerceAtLeast(0L),
            lastCallAtMs = nowMs,
            lastCallSucceeded = succeeded
        )
    }
}

data class StoredAiSnapshot(
    val enabled: Boolean,
    val selectedProvider: AiProvider,
    val providerKeys: Map<AiProvider, AiProviderKeyState>,
    val providerUsageStats: Map<AiProvider, AiUsageStats>
) {
    val activeKeyState: AiProviderKeyState
        get() = providerKeys[selectedProvider] ?: AiProviderKeyState()
    val activeUsageStats: AiUsageStats
        get() = providerUsageStats[selectedProvider] ?: AiUsageStats()
    val hasEncryptedKey: Boolean
        get() = activeKeyState.hasApiKey
    val maskedKeyPreview: String
        get() = activeKeyState.maskedKeyPreview
    val keyNeedsReentry: Boolean
        get() = activeKeyState.keyNeedsReentry
    val usageStats: AiUsageStats
        get() = activeUsageStats
}

class AiPreferencesStore(private val context: Context) {

    private data class ProviderPrefsKeys(
        val keyCiphertext: Preferences.Key<String>,
        val keyIv: Preferences.Key<String>,
        val keyPreview: Preferences.Key<String>,
        val todayDateKey: Preferences.Key<String>,
        val todayCalls: Preferences.Key<Int>,
        val totalCalls: Preferences.Key<Int>,
        val totalInputTokens: Preferences.Key<Long>,
        val totalOutputTokens: Preferences.Key<Long>,
        val lastCallAtMs: Preferences.Key<Long>,
        val lastCallSucceeded: Preferences.Key<Boolean>
    )

    private object Keys {
        val ENABLED = booleanPreferencesKey("ai_enabled")
        val SELECTED_PROVIDER = stringPreferencesKey("ai_selected_provider")

        // Preserve legacy Google keys verbatim so existing users keep their saved Gemini key
        val GOOGLE = ProviderPrefsKeys(
            keyCiphertext = stringPreferencesKey("ai_key_ciphertext"),
            keyIv = stringPreferencesKey("ai_key_iv"),
            keyPreview = stringPreferencesKey("ai_key_preview"),
            todayDateKey = stringPreferencesKey("ai_today_date_key"),
            todayCalls = intPreferencesKey("ai_today_calls"),
            totalCalls = intPreferencesKey("ai_total_calls"),
            totalInputTokens = longPreferencesKey("ai_total_input_tokens"),
            totalOutputTokens = longPreferencesKey("ai_total_output_tokens"),
            lastCallAtMs = longPreferencesKey("ai_last_call_at_ms"),
            lastCallSucceeded = booleanPreferencesKey("ai_last_call_succeeded")
        )

        val QINIU = ProviderPrefsKeys(
            keyCiphertext = stringPreferencesKey("ai_qiniu_key_ciphertext"),
            keyIv = stringPreferencesKey("ai_qiniu_key_iv"),
            keyPreview = stringPreferencesKey("ai_qiniu_key_preview"),
            todayDateKey = stringPreferencesKey("ai_qiniu_today_date_key"),
            todayCalls = intPreferencesKey("ai_qiniu_today_calls"),
            totalCalls = intPreferencesKey("ai_qiniu_total_calls"),
            totalInputTokens = longPreferencesKey("ai_qiniu_total_input_tokens"),
            totalOutputTokens = longPreferencesKey("ai_qiniu_total_output_tokens"),
            lastCallAtMs = longPreferencesKey("ai_qiniu_last_call_at_ms"),
            lastCallSucceeded = booleanPreferencesKey("ai_qiniu_last_call_succeeded")
        )

        fun forProvider(provider: AiProvider): ProviderPrefsKeys = when (provider) {
            AiProvider.GOOGLE -> GOOGLE
            AiProvider.QINIU -> QINIU
        }
    }

    suspend fun loadSnapshot(nowMs: Long = System.currentTimeMillis()): StoredAiSnapshot {
        val prefs = context.aiDataStore.data.first()
        val selectedProvider = AiProvider.fromId(prefs[Keys.SELECTED_PROVIDER])
        val providerKeys = AiProvider.entries.associateWith { provider ->
            val k = Keys.forProvider(provider)
            val ciphertext = prefs[k.keyCiphertext].orEmpty()
            val iv = prefs[k.keyIv].orEmpty()
            val hasCipher = ciphertext.isNotBlank() && iv.isNotBlank()
            val needsReentry = hasCipher && AiKeyCrypto.decrypt(ciphertext, iv, provider).isNullOrBlank()
            AiProviderKeyState(
                hasApiKey = hasCipher && !needsReentry,
                maskedKeyPreview = if (hasCipher) prefs[k.keyPreview].orEmpty() else "",
                keyNeedsReentry = needsReentry
            )
        }
        val providerUsageStats = AiProvider.entries.associateWith { provider ->
            val rawStats = readUsageStats(prefs, provider)
            AiUsageStatsCalculator.normalizeForToday(
                current = rawStats,
                nowMs = nowMs,
                resetHourBeijing = provider.resetHourBeijing
            )
        }
        return StoredAiSnapshot(
            enabled = prefs[Keys.ENABLED] ?: false,
            selectedProvider = selectedProvider,
            providerKeys = providerKeys,
            providerUsageStats = providerUsageStats
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.ENABLED] = enabled
        }
    }

    suspend fun setSelectedProvider(provider: AiProvider) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.SELECTED_PROVIDER] = provider.id
        }
    }

    suspend fun saveEncryptedApiKey(
        rawKey: String,
        provider: AiProvider = AiProvider.GOOGLE
    ): String {
        val clean = rawKey.trim()
        val encrypted = AiKeyCrypto.encrypt(clean, provider)
        val preview = AiKeyCrypto.maskApiKey(clean)
        val k = Keys.forProvider(provider)
        context.aiDataStore.edit { prefs ->
            prefs[k.keyCiphertext] = encrypted.ciphertextBase64
            prefs[k.keyIv] = encrypted.ivBase64
            prefs[k.keyPreview] = preview
        }
        return preview
    }

    suspend fun readDecryptedApiKey(provider: AiProvider = AiProvider.GOOGLE): String? {
        val prefs = context.aiDataStore.data.first()
        val k = Keys.forProvider(provider)
        val ciphertext = prefs[k.keyCiphertext].orEmpty()
        val iv = prefs[k.keyIv].orEmpty()
        return AiKeyCrypto.decrypt(ciphertext, iv, provider)?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun clearApiKey(provider: AiProvider = AiProvider.GOOGLE) {
        val k = Keys.forProvider(provider)
        context.aiDataStore.edit { prefs ->
            prefs.remove(k.keyCiphertext)
            prefs.remove(k.keyIv)
            prefs.remove(k.keyPreview)
        }
        AiKeyCrypto.deleteKeyEntry(provider)
    }

    suspend fun recordCall(
        succeeded: Boolean,
        usage: AiCallUsageMetadata?,
        provider: AiProvider = AiProvider.GOOGLE,
        nowMs: Long = System.currentTimeMillis()
    ): AiUsageStats {
        val k = Keys.forProvider(provider)
        var updated = AiUsageStats()
        context.aiDataStore.edit { prefs ->
            val current = readUsageStats(prefs, provider)
            updated = AiUsageStatsCalculator.recordCall(
                current = current,
                nowMs = nowMs,
                succeeded = succeeded,
                usage = usage,
                resetHourBeijing = provider.resetHourBeijing
            )
            prefs[k.todayDateKey] = updated.todayDateKey
            prefs[k.todayCalls] = updated.todayCalls
            prefs[k.totalCalls] = updated.totalCalls
            prefs[k.totalInputTokens] = updated.totalInputTokens
            prefs[k.totalOutputTokens] = updated.totalOutputTokens
            updated.lastCallAtMs?.let { prefs[k.lastCallAtMs] = it }
            updated.lastCallSucceeded?.let { prefs[k.lastCallSucceeded] = it }
        }
        return updated
    }

    suspend fun resetUsageStats(provider: AiProvider = AiProvider.GOOGLE): AiUsageStats {
        val k = Keys.forProvider(provider)
        val fresh = AiUsageStats(
            todayDateKey = AiUsageStatsCalculator.currentDayKey(
                nowMs = System.currentTimeMillis(),
                resetHourBeijing = provider.resetHourBeijing
            )
        )
        context.aiDataStore.edit { prefs ->
            prefs[k.todayDateKey] = fresh.todayDateKey
            prefs[k.todayCalls] = 0
            prefs[k.totalCalls] = 0
            prefs[k.totalInputTokens] = 0L
            prefs[k.totalOutputTokens] = 0L
            prefs.remove(k.lastCallAtMs)
            prefs.remove(k.lastCallSucceeded)
        }
        return fresh
    }

    private fun readUsageStats(prefs: Preferences, provider: AiProvider): AiUsageStats {
        val k = Keys.forProvider(provider)
        return AiUsageStats(
            todayDateKey = prefs[k.todayDateKey].orEmpty(),
            todayCalls = prefs[k.todayCalls] ?: 0,
            totalCalls = prefs[k.totalCalls] ?: 0,
            totalInputTokens = prefs[k.totalInputTokens] ?: 0L,
            totalOutputTokens = prefs[k.totalOutputTokens] ?: 0L,
            lastCallAtMs = prefs[k.lastCallAtMs],
            lastCallSucceeded = prefs[k.lastCallSucceeded]
        )
    }
}
