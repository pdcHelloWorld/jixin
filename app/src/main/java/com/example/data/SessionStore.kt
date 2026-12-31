package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.model.TrackingChannel
import com.example.model.TrackingSettings
import kotlinx.coroutines.flow.first

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "youxin_session_prefs"
)

data class StoredSession(
    val token: String,
    val cookies: String,
    val apiPrefix: String,
    val account: String,
    val password: String
)

class SessionStore(private val context: Context) {

    private object Keys {
        val TOKEN = stringPreferencesKey("auth_token")
        val COOKIES = stringPreferencesKey("auth_cookies")
        val API_PREFIX = stringPreferencesKey("api_prefix")
        val ACCOUNT = stringPreferencesKey("admin_account")
        val PASSWORD = stringPreferencesKey("admin_password")
        val TRACKING_CHANNEL = stringPreferencesKey("tracking_channel")
        val CHINA_POST_PHONE_TAIL = stringPreferencesKey("china_post_phone_tail")
        val CHECK_BETA_UPDATES = booleanPreferencesKey("check_beta_updates")
    }

    suspend fun loadSession(): StoredSession {
        val prefs = context.sessionDataStore.data.first()
        val savedAccount = prefs[Keys.ACCOUNT].orEmpty().trim()
        val savedPassword = prefs[Keys.PASSWORD].orEmpty()
        return StoredSession(
            token = prefs[Keys.TOKEN].orEmpty().trim(),
            cookies = prefs[Keys.COOKIES].orEmpty().trim(),
            apiPrefix = prefs[Keys.API_PREFIX].orEmpty().trim(),
            account = savedAccount.ifEmpty { BuildConfig.YZW_ADMIN_ACCOUNT },
            password = savedPassword.ifEmpty { BuildConfig.YZW_ADMIN_PASSWORD }
        )
    }

    suspend fun loadTrackingSettings(): TrackingSettings {
        val prefs = context.sessionDataStore.data.first()
        val channel = TrackingChannel.fromStorageKey(prefs[Keys.TRACKING_CHANNEL])
        val savedTail = prefs[Keys.CHINA_POST_PHONE_TAIL].orEmpty().filter { it.isDigit() }.takeLast(4)
        return TrackingSettings(
            channel = channel,
            chinaPostPhoneTail = savedTail.ifBlank { TrackingSettings.DEFAULT_CHINA_POST_PHONE_TAIL }
        )
    }

    suspend fun saveTrackingSettings(channel: TrackingChannel, chinaPostPhoneTail: String) {
        val cleanTail = chinaPostPhoneTail.filter { it.isDigit() }.takeLast(4)
            .ifBlank { TrackingSettings.DEFAULT_CHINA_POST_PHONE_TAIL }
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.TRACKING_CHANNEL] = channel.storageKey
            prefs[Keys.CHINA_POST_PHONE_TAIL] = cleanTail
        }
    }

    suspend fun saveAuthToken(token: String, cookies: String = "", apiPrefix: String? = null) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = token.trim()
            if (cookies.isNotBlank()) {
                prefs[Keys.COOKIES] = cookies.trim()
            } else {
                prefs.remove(Keys.COOKIES)
            }
            if (apiPrefix != null) {
                prefs[Keys.API_PREFIX] = apiPrefix.trim()
            }
        }
    }

    suspend fun clearToken() {
        context.sessionDataStore.edit { prefs ->
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.COOKIES)
            prefs.remove(Keys.API_PREFIX)
        }
    }

    suspend fun saveCredentials(account: String, password: String) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.ACCOUNT] = account.trim()
            prefs[Keys.PASSWORD] = password
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.COOKIES)
            prefs.remove(Keys.API_PREFIX)
        }
    }

    suspend fun loadCheckBetaUpdates(): Boolean {
        val prefs = context.sessionDataStore.data.first()
        return prefs[Keys.CHECK_BETA_UPDATES] ?: false
    }

    suspend fun saveCheckBetaUpdates(enabled: Boolean) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.CHECK_BETA_UPDATES] = enabled
        }
    }
}
