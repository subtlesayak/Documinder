package org.documinder.android.security

import android.content.Context
import android.os.SystemClock
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

private val Context.privacyStore by preferencesDataStore("privacy")

internal data class PrivacyOptions(val lock: Boolean = false, val timeoutMinutes: Int = 1, val protectScreen: Boolean = true)

internal class PrivacySettings(context: Context) {
    private val dataStore = context.privacyStore
    private val lock = booleanPreferencesKey("use_app_lock")
    private val timeout = intPreferencesKey("timeout_minutes")
    private val screenshots = booleanPreferencesKey("protect_screen")
    val options = dataStore.data.map { preferences ->
        PrivacyOptions(preferences[lock] ?: false, preferences[timeout] ?: 1, preferences[screenshots] ?: true)
    }

    private var hasAuthenticated = false
    private var backgroundedAt: Long? = null
    val sessionChanged = MutableStateFlow(0)

    suspend fun set(options: PrivacyOptions) {
        require(options.timeoutMinutes in timeouts)
        dataStore.edit {
            it[lock] = options.lock
            it[timeout] = options.timeoutMinutes
            it[screenshots] = options.protectScreen
        }
    }

    fun authenticated() {
        hasAuthenticated = true
        backgroundedAt = null
        sessionChanged.value++
    }

    fun lockNow() {
        hasAuthenticated = false
        backgroundedAt = null
        sessionChanged.value++
    }

    fun backgrounded() { backgroundedAt = SystemClock.elapsedRealtime() }

    fun enteredForeground() { sessionChanged.value++ }

    fun requiresAuthentication(options: PrivacyOptions): Boolean {
        val background = backgroundedAt
        if (background != null && SystemClock.elapsedRealtime() - background >= options.timeoutMinutes * 60_000L) {
            hasAuthenticated = false
        }
        backgroundedAt = null
        return options.lock && !hasAuthenticated
    }

    companion object { val timeouts = listOf(0, 1, 5, 15) }
}
