package ro.pdm.filmeseriale.auth

import kotlinx.coroutines.flow.first
import retrofit2.http.Body
import retrofit2.http.POST

data class User(val username: String, val password: String)
data class TokenHolder(val token: String)

interface AuthDataSource {
    @POST("api/auth/login")
    suspend fun login(@Body user: User): TokenHolder
}

class AuthRepository(
    private val source: AuthDataSource,
    private val preferences: UserPreferencesRepository,
) {
    val session = preferences.session

    suspend fun currentSession(): UserSession = session.first()

    suspend fun login(username: String, password: String) {
        val name = username.trim()
        val authenticated = source.login(User(name, password))
        preferences.saveSession(UserSession(name, authenticated.token))
    }

    suspend fun logout() = preferences.clearSession()
}
