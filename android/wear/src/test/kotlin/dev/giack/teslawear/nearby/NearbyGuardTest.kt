package dev.giack.teslawear.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The nearby command is Bluetooth-only and never wakes the car. These checks read the sources, in the
 * style of HardcodedStringsTest, so a later change cannot route it through the cloud or a wake.
 */
class NearbyGuardTest {
    private val module = File(".").canonicalFile.let { if (File(it, "src/main").exists()) it else File(it, "wear") }
    private val root: File = requireNotNull(module.parentFile)
    private val nearbyDir = module.resolve("src/main/kotlin/dev/giack/teslawear/nearby")

    @Test fun nearbySourcesNeverReachTheCloudOrAWake() {
        val files = nearbyDir.listFiles { f -> f.extension == "kt" }.orEmpty().toList() +
            root.resolve("core/src/main/kotlin/dev/giack/teslawear/core/NearbyCommand.kt")
        assertTrue("nearby sources not found in $nearbyDir", files.size >= 6)
        val hits = files.flatMap { f -> FORBIDDEN.filter { it in f.readText() }.map { "${f.name}: $it" } }
        assertEquals(emptyList<String>(), hits)
    }

    @Test fun sendLocalUsesTheRawExecutorOnly() {
        val body = sendLocalBody()
        val hits = (FORBIDDEN + listOf("waking", "commands.", "probe.")).filter { it in body }
        assertEquals(emptyList<String>(), hits)
        assertTrue("sendLocal must check the domain", "Domain.VCSEC" in body)
        assertTrue("sendLocal must refuse WakeVehicle", "WakeVehicle" in body)
        assertTrue("sendLocal must use the executor", "executor.execute" in body)
    }

    @Test fun theBackgroundWorkerKnowsNothingOfTheNearbyCommand() {
        val worker = module.resolve("src/main/kotlin/dev/giack/teslawear/background/BackgroundRefreshWorker.kt").readText()
        assertTrue(!worker.contains("nearby", ignoreCase = true))
    }

    @Test fun theManifestAsksOnlyForTheApprovedPermissions() {
        val manifest = module.resolve("src/main/AndroidManifest.xml").readText()
        val permissions = Regex("""<uses-permission\s+android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.BLUETOOTH_SCAN",
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.BLUETOOTH_CONNECT",
                "android.permission.POST_NOTIFICATIONS",
            ),
            permissions,
        )
        // Beacon adverts are dropped with neverForLocation, and Teslas advertise that way.
        assertTrue("neverForLocation", !Regex("""usesPermissionFlags""").containsMatchIn(manifest))
        // Wear OS refuses companion associations to third-party apps: nothing may depend on them.
        assertTrue(!manifest.contains("companion", ignoreCase = true))
    }

    @Test fun bothNearbyReceiversArePrivate() {
        val manifest = module.resolve("src/main/AndroidManifest.xml").readText()
        for (name in listOf("NearbyCancelReceiver", "NearbyScanReceiver")) {
            val receiver = Regex("""<receiver\s+android:name="\.nearby\.$name"[^>]*>""").find(manifest)?.value
            assertTrue("$name missing", receiver != null)
            assertTrue("$name must not be exported", receiver!!.contains("""android:exported="false""""))
        }
    }

    @Test fun theSystemScanLooksOnlyForTheKnownCarAndReportsToTheReceiver() {
        val arming = nearbyDir.resolve("NearbyArming.kt").readText()
        val start = arming.substringAfter("override fun startWatching()").substringBefore("\n    }")
        // A filter is what lets the scan run with the screen off; the address keeps it to this car.
        assertTrue("the scan must filter on the car's address", "setDeviceAddress(" in start)
        assertTrue("the scan must report through a PendingIntent", "startScan(" in start && "scanIntent(" in start)
        val intent = arming.substringAfter("private fun scanIntent()").substringBefore("\n    }")
        // Mutable, so the system can add the results; explicit, so nothing else can receive them.
        assertTrue("NearbyScanReceiver::class.java" in intent && "FLAG_MUTABLE" in intent)
        assertTrue(!arming.contains("CompanionDeviceManager"))
    }

    @Test fun removingTheCarForgetsTheNearbyCommandBeforeTheAddress() {
        val app = module.resolve("src/main/kotlin/dev/giack/teslawear/TeslaApp.kt").readText()
        val removeCar = app.substringAfter("suspend fun removeCar()").substringBefore("\n    }")
        val forget = removeCar.indexOf("nearby.forget()")
        assertTrue("removeCar must call nearby.forget()", forget >= 0)
        assertTrue("nearby.forget() must run before forgetKnownCar", forget < removeCar.indexOf("forgetKnownCar"))
        val arming = nearbyDir.resolve("NearbyArming.kt").readText()
        val body = arming.substringAfter("    fun forget()").substringBefore("\n    }")
        assertTrue("NearbyArming.forget must disarm and stop the scan", ".cancel()" in body)
    }

    @Test fun scanErrorsAreLoggedWithoutTheirMessage() {
        // Bluetooth errors can quote the car's address: log the class name only.
        val arming = nearbyDir.resolve("NearbyArming.kt").readText()
        val raw = Regex("""Diag\.w\([^\n]*,\s*(it|e)\)""").findAll(arming).map { it.value }.toList()
        assertEquals(emptyList<String>(), raw)
    }

    @Test fun tappingTheArmedNotificationDoesNotCancel() {
        val arming = nearbyDir.resolve("NearbyArming.kt").readText()
        assertTrue(!arming.contains("setContentIntent(cancelIntent())"))
    }

    private fun sendLocalBody(): String {
        val source = module.resolve("src/main/kotlin/dev/giack/teslawear/ble/AndroidBleLink.kt").readText()
        val start = source.indexOf("override suspend fun sendLocal(")
        assertTrue("sendLocal not found", start >= 0)
        val open = source.indexOf('{', start)
        var depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return source.substring(start, i + 1)
            }
        }
        error("unbalanced sendLocal")
    }

    private companion object {
        val FORBIDDEN = listOf(
            "wakeUp", "wake_up", "wakeIfNear", "CommandRouter", "FleetApi", "WakingRunner", "RefreshTrigger",
            "RKE_ACTION_WAKE_VEHICLE", "StatusRefresher", "refresher", "router", "BackgroundRefreshWorker", "cloudLink",
            // The command was resolved when armed; it is never resolved again when the car appears.
            "ToggleResolver",
        )
    }
}
