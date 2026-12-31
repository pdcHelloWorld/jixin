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
import com.example.model.AiUsageStats
import com.example.util.BeijingTime
import kotlinx.coroutines.flow.first

private val Context.aiDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "youxin_ai_prefs"
)

/**
 * Pure-JVM calculator for local AI usage statistics using Beijing Time (UTC+8) 16:00 daily rollover.
 */
object AiUsageStatsCalculator {

    const val DAILY_RESET_HOUR_BEIJING = 16
    private const val DAILY_RESET_OFFSET_MS = DAILY_RESET_HOUR_BEIJING * BeijingTime.HOUR_MS

    fun currentDayKey(nowMs: Long): String {
        return BeijingTime.formatYmd(nowMs - DAILY_RESET_OFFSET_MS)
    }

    fun normalizeForToday(current: AiUsageStats, nowMs: Long): AiUsageStats {
        val todayKey = currentDayKey(nowMs)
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
        usage: AiCallUsageMetadata?
    ): AiUsageStats {
        val normalized = normalizeForToday(current, nowMs)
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
    val hasEncryptedKey: Boolean,
    val maskedKeyPreview: String,
    val keyNeedsReentry: Boolean,
    val usageStats: AiUsageStats
)

class AiPreferencesStore(private val context: Context) {

    private object Keys {
        val ENABLED = booleanPreferencesKey("ai_enabled")
        val KEY_CIPHERTEXT = stringPreferencesKey("ai_key_ciphertext")
        val KEY_IV = stringPreferencesKey("ai_key_iv")
        val KEY_PREVIEW = stringPreferencesKey("ai_key_preview")
        val TODAY_DATE_KEY = stringPreferencesKey("ai_today_date_key")
        val TODAY_CALLS = intPreferencesKey("ai_today_calls")
        val TOTAL_CALLS = intPreferencesKey("ai_total_calls")
        val TOTAL_INPUT_TOKENS = longPreferencesKey("ai_total_input_tokens")
        val TOTAL_OUTPUT_TOKENS = longPreferencesKey("ai_total_output_tokens")
        val LAST_CALL_AT_MS = longPreferencesKey("ai_last_call_at_ms")
        val LAST_CALL_SUCCEEDED = booleanPreferencesKey("ai_last_call_succeeded")
    }

    suspend fun loadSnapshot(nowMs: Long = System.currentTimeMillis()): StoredAiSnapshot {
        val prefs = context.aiDataStore.data.first()
        val ciphertext = prefs[Keys.KEY_CIPHERTEXT].orEmpty()
        val iv = prefs[Keys.KEY_IV].orEmpty()
        val hasCipher = ciphertext.isNotBlank() && iv.isNotBlank()
        val needsReentry = hasCipher && AiKeyCrypto.decrypt(ciphertext, iv).isNullOrBlank()
        val rawStats = readUsageStats(prefs)
        val normalizedStats = AiUsageStatsCalculator.normalizeForToday(rawStats, nowMs)
        return StoredAiSnapshot(
            enabled = prefs[Keys.ENABLED] ?: false,
            hasEncryptedKey = hasCipher && !needsReentry,
            maskedKeyPreview = if (hasCipher) prefs[Keys.KEY_PREVIEW].orEmpty() else "",
            keyNeedsReentry = needsReentry,
            usageStats = normalizedStats
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.ENABLED] = enabled
        }
    }

    suspend fun saveEncryptedApiKey(rawKey: String): String {
        val clean = rawKey.trim()
        val encrypted = AiKeyCrypto.encrypt(clean)
        val preview = AiKeyCrypto.maskApiKey(clean)
        context.aiDataStore.edit { prefs ->
            prefs[Keys.KEY_CIPHERTEXT] = encrypted.ciphertextBase64
            prefs[Keys.KEY_IV] = encrypted.ivBase64
            prefs[Keys.KEY_PREVIEW] = preview
        }
        return preview
    }

    suspend fun readDecryptedApiKey(): String? {
        val prefs = context.aiDataStore.data.first()
        val ciphertext = prefs[Keys.KEY_CIPHERTEXT].orEmpty()
        val iv = prefs[Keys.KEY_IV].orEmpty()
        return AiKeyCrypto.decrypt(ciphertext, iv)?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun clearApiKey() {
        context.aiDataStore.edit { prefs ->
            prefs.remove(Keys.KEY_CIPHERTEXT)
            prefs.remove(Keys.KEY_IV)
            prefs.remove(Keys.KEY_PREVIEW)
        }
        AiKeyCrypto.deleteKeyEntry()
    }

    suspend fun recordCall(
        succeeded: Boolean,
        usage: AiCallUsageMetadata?,
        nowMs: Long = System.currentTimeMillis()
    ): AiUsageStats {
        var updated = AiUsageStats()
        context.aiDataStore.edit { prefs ->
            val current = readUsageStats(prefs)
            updated = AiUsageStatsCalculator.recordCall(
                current = current,
                nowMs = nowMs,
                succeeded = succeeded,
                usage = usage
            )
            prefs[Keys.TODAY_DATE_KEY] = updated.todayDateKey
            prefs[Keys.TODAY_CALLS] = updated.todayCalls
            prefs[Keys.TOTAL_CALLS] = updated.totalCalls
            prefs[Keys.TOTAL_INPUT_TOKENS] = updated.totalInputTokens
            prefs[Keys.TOTAL_OUTPUT_TOKENS] = updated.totalOutputTokens
            updated.lastCallAtMs?.let { prefs[Keys.LAST_CALL_AT_MS] = it }
            updated.lastCallSucceeded?.let { prefs[Keys.LAST_CALL_SUCCEEDED] = it }
        }
        return updated
    }

    suspend fun resetUsageStats(): AiUsageStats {
        val fresh = AiUsageStats(
            todayDateKey = AiUsageStatsCalculator.currentDayKey(System.currentTimeMillis())
        )
        context.aiDataStore.edit { prefs ->
            prefs[Keys.TODAY_DATE_KEY] = fresh.todayDateKey
            prefs[Keys.TODAY_CALLS] = 0
            prefs[Keys.TOTAL_CALLS] = 0
            prefs[Keys.TOTAL_INPUT_TOKENS] = 0L
            prefs[Keys.TOTAL_OUTPUT_TOKENS] = 0L
            prefs.remove(Keys.LAST_CALL_AT_MS)
            prefs.remove(Keys.LAST_CALL_SUCCEEDED)
        }
        return fresh
    }

    private fun readUsageStats(prefs: Preferences): AiUsageStats {
        return AiUsageStats(
            todayDateKey = prefs[Keys.TODAY_DATE_KEY].orEmpty(),
            todayCalls = prefs[Keys.TODAY_CALLS] ?: 0,
            totalCalls = prefs[Keys.TOTAL_CALLS] ?: 0,
            totalInputTokens = prefs[Keys.TOTAL_INPUT_TOKENS] ?: 0L,
            totalOutputTokens = prefs[Keys.TOTAL_OUTPUT_TOKENS] ?: 0L,
            lastCallAtMs = prefs[Keys.LAST_CALL_AT_MS],
            lastCallSucceeded = prefs[Keys.LAST_CALL_SUCCEEDED]
        )
    }
}
