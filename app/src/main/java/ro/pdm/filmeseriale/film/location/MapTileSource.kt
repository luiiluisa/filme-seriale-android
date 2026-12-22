package ro.pdm.filmeseriale.film.location

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request

class MapTileSource(context: Context) {
    private val client = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "osm_tiles"), 12L * 1024 * 1024))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun tile(zoom: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://tile.openstreetmap.org/$zoom/$x/$y.png")
            .header("User-Agent", "FilmeSeriale-Android/1.0 (PDM coursework)")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body()?.byteStream()?.let(BitmapFactory::decodeStream)
                else null
            }
        } catch (_: IOException) {
            null
        }
    }
}
