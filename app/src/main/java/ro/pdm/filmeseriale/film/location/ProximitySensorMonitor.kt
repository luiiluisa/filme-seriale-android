package ro.pdm.filmeseriale.film.location

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

enum class Proximity { UNAVAILABLE, FAR, NEAR }

class ProximitySensorMonitor(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)

    val state = callbackFlow {
        val sensor = manager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (sensor == null) {
            trySend(Proximity.UNAVAILABLE)
            close()
            return@callbackFlow
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val distance = event.values.firstOrNull() ?: return
                trySend(if (distance < sensor.maximumRange) Proximity.NEAR else Proximity.FAR)
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        val registered = manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        trySend(if (registered) Proximity.FAR else Proximity.UNAVAILABLE)
        awaitClose { manager.unregisterListener(listener) }
    }.conflate()
}
