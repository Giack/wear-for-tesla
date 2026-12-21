package dev.giack.teslawear.find

import android.Manifest
import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WatchFindCarSessionTest {
    @Test fun startDeliversAFixAndStopRemovesBothListeners() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        val locations = context.getSystemService(LocationManager::class.java)
        val locationShadow = shadowOf(locations)
        locationShadow.setLocationEnabled(true)
        locationShadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val sensors = context.getSystemService(SensorManager::class.java)
        shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))

        val session = WatchFindCarSession(context)
        val hardware = session.hardware()
        assertTrue(hardware.gps)
        assertTrue(hardware.compass)

        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 45.0
            longitude = 9.0
            time = 1
        }
        locationShadow.setLastKnownLocation(LocationManager.GPS_PROVIDER, fix)
        val fixes = mutableListOf<Pair<Double, Double>>()
        session.start({ latitude, longitude -> fixes += latitude to longitude }, {})
        assertFalse(locationShadow.requestLocationUpdateListeners.isEmpty())
        assertFalse(shadowOf(sensors).listeners.isEmpty())
        assertEquals(listOf(45.0 to 9.0), fixes)

        session.stop()
        assertTrue(locationShadow.requestLocationUpdateListeners.isEmpty())
        assertTrue(shadowOf(sensors).listeners.isEmpty())
        session.stop()
    }

    @Test fun withoutPermissionNoListenerIsRegistered() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val locations = context.getSystemService(LocationManager::class.java)
        val sensors = context.getSystemService(SensorManager::class.java)
        shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))
        val session = WatchFindCarSession(context)
        session.start({ _, _ -> error("a denied permission must not deliver a fix") }, { error("no heading") })
        assertTrue(shadowOf(locations).requestLocationUpdateListeners.isEmpty())
        assertTrue(shadowOf(sensors).listeners.isEmpty())
        session.stop()
    }
}
