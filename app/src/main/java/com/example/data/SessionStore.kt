package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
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

    suspend fun saveAuthToken(token: String, cookies: String = "", apiPrefix: String? = null) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = token.trim()
            if (cookies.isNotBlank()) {
                prefs[Keys.COOKIES] = cookies.trim()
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
        }
    }

    suspend fun saveCredentials(account: String, password: String) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.ACCOUNT] = account.trim()
            prefs[Keys.PASSWORD] = password
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.COOKIES)
        }
    }
}
