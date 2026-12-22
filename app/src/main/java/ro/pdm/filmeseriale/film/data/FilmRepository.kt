package ro.pdm.filmeseriale.film.data

import java.io.IOException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import ro.pdm.filmeseriale.auth.AuthRepository
import ro.pdm.filmeseriale.auth.UserPreferencesRepository
import ro.pdm.filmeseriale.auth.UserSession

data class FilmLocation(val latitude: Double, val longitude: Double)

data class Film(
    val _id: String,
    val title: String,
    val kind: String,
    val rating: Double,
    val releaseDate: String,
    val watched: Boolean,
    val location: FilmLocation? = null,
)

data class FilmInput(
    val title: String,
    val kind: String,
    val rating: Double,
    val releaseDate: String,
    val watched: Boolean,
    val location: FilmLocation? = null,
)

interface FilmService {
    @GET("api/films")
    suspend fun find(@Header("Authorization") authorization: String): List<Film>

    @GET("api/films/{id}")
    suspend fun read(@Path("id") id: String, @Header("Authorization") authorization: String): Film

    @POST("api/films")
    suspend fun create(@Body film: FilmInput, @Header("Authorization") authorization: String): Film

    @PUT("api/films/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Body film: FilmInput,
        @Header("Authorization") authorization: String,
    ): Film

    @DELETE("api/films/{id}")
    suspend fun delete(@Path("id") id: String, @Header("Authorization") authorization: String): Film
}

class FilmRepository(
    private val service: FilmService,
    private val auth: AuthRepository,
    private val updates: FilmUpdates,
    private val cache: FilmDao,
    private val preferences: UserPreferencesRepository,
) {
    private val writes = Mutex()

    fun observe(username: String) = cache.observe(username).map { rows -> rows.map(CachedFilm::toFilm) }

    suspend fun refresh(session: UserSession, onDownloaded: suspend () -> Unit = {}): Int = writes.withLock {
        val films = service.find(session.bearer())
        onDownloaded()
        cache.replace(session.username, films.mapIndexed { index, film ->
            film.toCache(session.username, index.toLong())
        })
        preferences.recordSync(session.username)
        films.size
    }

    suspend fun read(id: String): Film {
        val session = auth.currentSession()
        return try {
            service.read(id, session.bearer())
        } catch (error: IOException) {
            cache.read(session.username, id)?.toFilm() ?: throw error
        }
    }

    suspend fun save(id: String?, film: FilmInput) {
        val session = auth.currentSession()
        writes.withLock {
            val saved = if (id == null) service.create(film, session.bearer())
            else service.update(id, film, session.bearer())
            val position = cache.read(session.username, saved._id)?.position
                ?: ((cache.firstPosition(session.username) ?: 0L) - 1L)
            cache.upsert(listOf(saved.toCache(session.username, position)))
        }
    }

    suspend fun delete(id: String) {
        val session = auth.currentSession()
        writes.withLock {
            service.delete(id, session.bearer())
            cache.delete(session.username, id)
        }
    }

    fun changes(session: UserSession) = updates.observe(session.token)

    private fun UserSession.bearer(): String {
        check(isAuthenticated)
        return "Bearer $token"
    }
}
