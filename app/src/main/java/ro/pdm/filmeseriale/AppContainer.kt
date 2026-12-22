package ro.pdm.filmeseriale

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import okhttp3.OkHttpClient
import ro.pdm.filmeseriale.auth.AuthDataSource
import ro.pdm.filmeseriale.auth.AuthRepository
import ro.pdm.filmeseriale.auth.UserPreferencesRepository
import ro.pdm.filmeseriale.film.data.FilmRepository
import ro.pdm.filmeseriale.film.data.FilmsDatabase
import ro.pdm.filmeseriale.film.data.FilmService
import ro.pdm.filmeseriale.film.data.FilmUpdates
import ro.pdm.filmeseriale.film.location.FilmLocationSource
import ro.pdm.filmeseriale.film.location.MapTileSource
import ro.pdm.filmeseriale.sync.FilmSyncScheduler
import ro.pdm.filmeseriale.sync.NetworkMonitor

private val Context.userPreferences by preferencesDataStore("user_preferences")

object AppContainer {
    private lateinit var context: Context

    fun initialize(context: Context) {
        this.context = context.applicationContext
    }

    private val retrofit = Retrofit.Builder()
        .baseUrl("http://10.0.2.2:3304/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val preferences by lazy { UserPreferencesRepository(context.userPreferences) }
    val authRepository by lazy { AuthRepository(retrofit.create(AuthDataSource::class.java), preferences) }
    val networkMonitor by lazy { NetworkMonitor(context) }
    val filmLocationSource by lazy { FilmLocationSource(context) }
    val mapTileSource by lazy { MapTileSource(context) }
    val syncScheduler by lazy { FilmSyncScheduler(context) }
    private val database by lazy {
        Room.databaseBuilder(context, FilmsDatabase::class.java, "films.db")
            .addMigrations(FilmsDatabase.MIGRATION_1_2)
            .build()
    }
    val filmRepository by lazy {
        FilmRepository(
            retrofit.create(FilmService::class.java),
            authRepository,
            FilmUpdates(OkHttpClient(), "ws://10.0.2.2:3304/"),
            database.filmDao(),
            preferences,
        )
    }
}

suspend fun <T> request(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

fun Throwable.requestMessage(): String = when {
    this is HttpException && code() == 401 -> "Autentificarea a eșuat sau sesiunea a expirat."
    this is HttpException && code() == 404 -> "Titlul nu a fost găsit."
    this is HttpException && code() == 400 -> "Serverul a respins datele trimise."
    this is java.io.IOException -> "Nu se poate conecta la server. Verifică dacă serverul rulează."
    else -> "Cererea nu a putut fi finalizată."
}

