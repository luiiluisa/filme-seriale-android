package ro.pdm.filmeseriale.film.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import ro.pdm.filmeseriale.film.data.FilmLocation

class FilmLocationSource(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    fun hasPermission(): Boolean =
        has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)

    suspend fun current(): FilmLocation? {
        if (!hasPermission()) throw SecurityException("Location permission is required")
        val providers = buildList {
            if (has(Manifest.permission.ACCESS_FINE_LOCATION)) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }
        for (provider in providers) {
            val location = withTimeoutOrNull(10_000) { read(provider) }
            if (location != null) return FilmLocation(location.latitude, location.longitude)
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun read(provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val cancellation = CancellationSignal()
        continuation.invokeOnCancellation { cancellation.cancel() }
        LocationManagerCompat.getCurrentLocation(
            manager, provider, cancellation, ContextCompat.getMainExecutor(context),
        ) { location -> continuation.resume(location) }
    }

    private fun has(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
