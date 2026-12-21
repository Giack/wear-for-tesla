package dev.giack.teslawear.find

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat

/** Whether this watch can produce a GPS fix and a compass heading. */
data class FindCarHardware(val gps: Boolean, val compass: Boolean)

/**
 * Foreground GPS and compass for the Find my car screen.
 * Coordinates are delivered to the caller and are not logged, stored, or sent anywhere.
 * [stop] removes both listeners. Call it when the screen closes.
 */
class WatchFindCarSession(context: Context) {
    private val appContext = context.applicationContext
    private val sensors = appContext.getSystemService(SensorManager::class.java)
    private val locations = appContext.getSystemService(LocationManager::class.java)
    private var locationListener: LocationListener? = null
    private var sensorListener: SensorEventListener? = null

    fun hardware(): FindCarHardware {
        val providers = locations?.allProviders.orEmpty()
        val gps = LocationManager.GPS_PROVIDER in providers || LocationManager.FUSED_PROVIDER in providers
        return FindCarHardware(gps = gps, compass = rotationSensor() != null)
    }

    fun start(onFix: (latitude: Double, longitude: Double) -> Unit, onHeading: (degrees: Double) -> Unit) {
        stop()
        if (!locationPermitted()) return
        listenForLocation(onFix)
        listenForHeading(onHeading)
    }

    fun stop() {
        val location = locationListener
        val compass = sensorListener
        locationListener = null
        sensorListener = null
        if (location != null) {
            try {
                locations?.removeUpdates(location)
            } catch (_: RuntimeException) {
                // Already removed, or the provider was never registered.
            }
        }
        if (compass != null) sensors?.unregisterListener(compass)
    }

    private fun listenForLocation(onFix: (Double, Double) -> Unit) {
        val manager = locations ?: return
        val provider = preferredProvider() ?: return
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (!location.latitude.isFinite() || !location.longitude.isFinite()) return
                onFix(location.latitude, location.longitude)
            }
        }
        locationListener = listener
        val registered = runCatching {
            manager.requestLocationUpdates(provider, MIN_INTERVAL_MS, MIN_DISTANCE_M, listener, Looper.getMainLooper())
        }.isSuccess
        if (!registered) {
            locationListener = null
            return
        }
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()?.let(listener::onLocationChanged)
    }

    private fun listenForHeading(onHeading: (Double) -> Unit) {
        val manager = sensors ?: return
        val sensor = rotationSensor() ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size < 3) return
                val rotation = FloatArray(9)
                val orientation = FloatArray(3)
                val ready = runCatching {
                    SensorManager.getRotationMatrixFromVector(rotation, event.values)
                    SensorManager.getOrientation(rotation, orientation)
                }.isSuccess
                if (!ready) return
                val heading = Math.toDegrees(orientation[0].toDouble())
                if (!heading.isFinite()) return
                onHeading((heading + 360.0) % 360.0)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorListener = listener
        val registered = manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        if (!registered) sensorListener = null
    }

    private fun preferredProvider(): String? {
        val providers = locations?.allProviders.orEmpty()
        return when {
            LocationManager.GPS_PROVIDER in providers -> LocationManager.GPS_PROVIDER
            LocationManager.FUSED_PROVIDER in providers -> LocationManager.FUSED_PROVIDER
            else -> null
        }
    }

    private fun rotationSensor(): Sensor? =
        sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensors?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

    private fun locationPermitted(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private companion object {
        const val MIN_INTERVAL_MS = 1_000L
        const val MIN_DISTANCE_M = 1f
    }
}
