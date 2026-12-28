package dev.giack.teslawear.complication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The complication path stays a stored-snapshot read: no new permission, no refresh, no wake. */
class ComplicationPolicyTest {
    private val module = File(".").absoluteFile.let { if (File(it, "src/main").exists()) it else File(it, "wear") }

    @Test fun manifestAddsProvidersWithoutNewPermissions() {
        val xml = module.resolve("src/main/AndroidManifest.xml").readText()
        val permissions = Regex("""uses-permission android:name="android\.permission\.([^"]+)"""")
            .findAll(xml).map { it.groupValues[1] }.toList()
        assertEquals(
            // COARSE is Find my car (approved 2026-12-21). POST_NOTIFICATIONS is the nearby command's (2026-11-30).
            listOf("INTERNET", "BLUETOOTH_SCAN", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "BLUETOOTH_CONNECT", "POST_NOTIFICATIONS"),
            permissions,
        )
        val providers = listOf(
            "LockStatusComplicationService" to "@string/complication_lock_status_label",
            "LockCommandComplicationService" to "@string/complication_command_lock_label",
            "ClimateCommandComplicationService" to "@string/complication_command_climate_label",
            "SentryCommandComplicationService" to "@string/complication_command_sentry_label",
            "ClosuresComplicationService" to "@string/complication_closures_label",
            "FrunkCommandComplicationService" to "@string/complication_command_frunk_label",
            "TrunkCommandComplicationService" to "@string/complication_command_trunk_label",
            "ChargePortCommandComplicationService" to "@string/complication_command_charge_port_label",
            "ChargingCommandComplicationService" to "@string/complication_command_charging_label",
            "ConnectionComplicationService" to "@string/complication_connection_label",
        )
        providers.forEach { (service, label) ->
            val block = xml.substringAfter("android:name=\".complication.$service\"").substringBefore("</service>")
            assertTrue(service, block.contains("android:label=\"$label\""))
            assertTrue(service, block.contains("BIND_COMPLICATION_PROVIDER"))
            assertTrue(service, block.contains("SHORT_TEXT,MONOCHROMATIC_IMAGE,SMALL_IMAGE"))
            assertTrue(service, block.contains("UPDATE_PERIOD_SECONDS\" android:value=\"0\""))
        }
        assertFalse(xml.contains("uses-permission android:name=\"com.google.android.wearable.permission.BIND_COMPLICATION_PROVIDER\""))
    }

    @Test fun batteryComplicationOffersPercentSlotsWithoutABackgroundRead() {
        val xml = module.resolve("src/main/AndroidManifest.xml").readText()
        val block = xml.substringAfter("android:name=\".complication.BatteryComplicationService\"").substringBefore("</service>")
        assertTrue(block.contains("android:label=\"@string/complication_battery_label\""))
        assertTrue(block.contains("android:icon=\"@drawable/ic_plug\""))
        assertTrue(block.contains("BIND_COMPLICATION_PROVIDER"))
        assertTrue(block.contains("SUPPORTED_TYPES\" android:value=\"RANGED_VALUE,SHORT_TEXT,LONG_TEXT\""))
        assertTrue(block.contains("UPDATE_PERIOD_SECONDS\" android:value=\"0\""))
        val root = module.resolve("src/main/kotlin/dev/giack/teslawear/complication")
        val sources = root.resolve("ComplicationServices.kt").readText()
        val content = root.resolve("ComplicationContent.kt").readText()
        assertTrue(sources.contains("ComplicationType.LONG_TEXT"))
        assertTrue(sources.contains("ComplicationType.RANGED_VALUE"))
        assertTrue(sources.contains("ComplicationType.SHORT_TEXT"))
        assertFalse(sources.contains("batteryDataAgeText"))
        assertFalse(content.contains("TimeDifferenceComplicationText"))
        assertFalse(content.contains("CountUpTimeReference"))
        assertFalse(content.contains("complication_battery_range_km"))
        assertFalse(content.contains("complication_battery_charging"))
        // One import, and one call in each provider request path. Battery still uses that single read.
        assertEquals(7, Regex("readComplicationSnapshot").findAll(sources).count())
    }

    @Test fun connectionComplicationReadsOnlyTheStoredSnapshot() {
        val xml = module.resolve("src/main/AndroidManifest.xml").readText()
        val block = xml.substringAfter("android:name=\".complication.ConnectionComplicationService\"").substringBefore("</service>")
        assertTrue(block.contains("android:label=\"@string/complication_connection_label\""))
        assertTrue(block.contains("BIND_COMPLICATION_PROVIDER"))
        assertTrue(block.contains("SHORT_TEXT,MONOCHROMATIC_IMAGE,SMALL_IMAGE"))
        assertTrue(block.contains("UPDATE_PERIOD_SECONDS\" android:value=\"0\""))
        val sources = module.resolve("src/main/kotlin/dev/giack/teslawear/complication/ComplicationServices.kt").readText()
        val connection = sources.substringAfter("class ConnectionComplicationService")
        assertTrue(connection.contains("readComplicationSnapshot"))
        assertFalse(connection.contains("wake"))
        assertFalse(connection.contains("FleetApi"))
        assertFalse(connection.contains("vehicleData"))
        assertFalse(connection.contains("listVehicles"))
    }

    @Test fun complicationSourcesOnlyReadTheStoredSnapshot() {
        val root = module.resolve("src/main/kotlin/dev/giack/teslawear/complication")
        val banned = listOf("wake_up", "wakeUp", "RefreshTrigger", ".refresh(", "FleetApi", "vehicle_data", "vehicleData")
        val hits = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                val code = line.substringBefore("//")
                banned.firstOrNull { code.contains(it) }?.let { "${file.name}:${i + 1} $it" }
            }
        }.toList()
        assertEquals(emptyList<String>(), hits)
        val sources = root.walkTopDown().filter { it.name == "ComplicationServices.kt" }.single().readText()
        assertTrue(sources.contains("readComplicationSnapshot"))
        assertFalse(sources.contains("provisioned()"))
        // One import, and one call in each of the six provider request paths
        // (battery, climate, lock status, closures, connection, and the shared quick-command base).
        assertEquals(7, Regex("readComplicationSnapshot").findAll(sources).count())
    }
}
