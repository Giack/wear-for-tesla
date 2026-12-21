package dev.giack.teslawear.find

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Find my car stays on the watch: no wake on open, no background location, listeners are removed. */
class FindCarPolicyTest {
    private val module = File(".").absoluteFile.let { if (File(it, "src/main").exists()) it else File(it, "wear") }

    @Test fun theScreenDoesNotWakeTheCarOrTransmitTheWatchPosition() {
        val files = listOf(
            "ui/FindCarController.kt",
            "ui/FindCarScreen.kt",
            "find/WatchFindCarSession.kt",
        ).map { module.resolve("src/main/kotlin/dev/giack/teslawear/$it") }
        assertTrue(files.all { it.isFile })
        val banned = listOf(
            "wake_up", "wakeUp", "RefreshTrigger.APP_OPEN", "RefreshTrigger.BACKGROUND",
            "RefreshTrigger.TILE_VIEW", "vehicle_data", "vehicleData", "OkHttp", "Diag.",
        )
        val hits = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                val code = line.substringBefore("//")
                banned.firstOrNull { code.contains(it) }?.let { "${file.name}:${index + 1} $it" }
            }
        }
        assertEquals(emptyList<String>(), hits)
        val controller = files.first().readText()
        assertTrue(controller.contains("RefreshTrigger.MANUAL"))
        assertTrue(controller.contains("clearUserFix"))
        val screen = files[1].readText()
        assertTrue(screen.contains("ACCESS_COARSE_LOCATION"))
        assertTrue(screen.contains("ACCESS_FINE_LOCATION"))
        assertTrue(screen.contains("session.stop()"))
        assertFalse(screen.contains("ACCESS_BACKGROUND_LOCATION"))
    }

    @Test fun theManifestHasForegroundLocationOnly() {
        val xml = module.resolve("src/main/AndroidManifest.xml").readText()
        assertTrue(xml.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(xml.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertFalse(xml.contains("ACCESS_BACKGROUND_LOCATION"))
        assertTrue(xml.contains("android.hardware.location.gps\" android:required=\"false\""))
        assertTrue(xml.contains("android.hardware.sensor.compass\" android:required=\"false\""))
    }

    @Test fun stopRemovesTheLocationAndCompassListeners() {
        val stop = module.resolve("src/main/kotlin/dev/giack/teslawear/find/WatchFindCarSession.kt").readText()
            .substringAfter("fun stop()").substringBefore("private fun listenForLocation")
        assertTrue(stop.contains("removeUpdates"))
        assertTrue(stop.contains("unregisterListener"))
    }
}
