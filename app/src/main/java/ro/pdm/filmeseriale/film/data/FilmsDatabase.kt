package ro.pdm.filmeseriale.film.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "films", primaryKeys = ["username", "id"])
data class CachedFilm(
    val username: String,
    val id: String,
    val title: String,
    val kind: String,
    val rating: Double,
    val releaseDate: String,
    val watched: Boolean,
    val position: Long,
    @Embedded(prefix = "location_") val location: FilmLocation?,
) {
    fun toFilm() = Film(id, title, kind, rating, releaseDate, watched, location)
}

fun Film.toCache(username: String, position: Long) =
    CachedFilm(username, _id, title, kind, rating, releaseDate, watched, position, location)

@Dao
interface FilmDao {
    @Query("SELECT * FROM films WHERE username = :username ORDER BY position, id")
    fun observe(username: String): Flow<List<CachedFilm>>

    @Query("SELECT * FROM films WHERE username = :username AND id = :id")
    suspend fun read(username: String, id: String): CachedFilm?

    @Query("SELECT MIN(position) FROM films WHERE username = :username")
    suspend fun firstPosition(username: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<CachedFilm>)

    @Query("DELETE FROM films WHERE username = :username AND id = :id")
    suspend fun delete(username: String, id: String)

    @Query("DELETE FROM films WHERE username = :username")
    suspend fun clear(username: String)

    @Transaction
    suspend fun replace(username: String, rows: List<CachedFilm>) {
        clear(username)
        upsert(rows)
    }
}

@Database(entities = [CachedFilm::class], version = 2, exportSchema = false)
abstract class FilmsDatabase : RoomDatabase() {
    abstract fun filmDao(): FilmDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE films ADD COLUMN location_latitude REAL")
                db.execSQL("ALTER TABLE films ADD COLUMN location_longitude REAL")
            }
        }
    }
}
