package ro.pdm.filmeseriale.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class UserSession(val username: String = "", val token: String = "") {
    val isAuthenticated: Boolean
        get() = username.isNotEmpty() && token.isNotEmpty()
}

class UserPreferencesRepository(private val store: DataStore<Preferences>) {
    private val usernameKey = stringPreferencesKey("username")
    private val tokenKey = stringPreferencesKey("token")
    private val preferences = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val session = preferences.map {
        UserSession(it[usernameKey].orEmpty(), it[tokenKey].orEmpty())
    }.distinctUntilChanged()

    fun lastSync(username: String) = preferences.map { it[syncKey(username)] }
        .distinctUntilChanged()

    suspend fun saveSession(session: UserSession) {
        store.edit {
            it[usernameKey] = session.username
            it[tokenKey] = session.token
        }
    }

    suspend fun clearSession() {
        store.edit {
            it.remove(usernameKey)
            it.remove(tokenKey)
        }
    }

    suspend fun recordSync(username: String) {
        store.edit { it[syncKey(username)] = System.currentTimeMillis() }
    }

    private fun syncKey(username: String) = longPreferencesKey("last_sync:$username")
}
