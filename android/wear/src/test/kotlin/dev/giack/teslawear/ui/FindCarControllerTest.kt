package dev.giack.teslawear.ui

import dev.giack.teslawear.R
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.fleet.AuthRequiredException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindCarControllerTest {
    private val parked = Snapshot(
        latitude = 45.001,
        longitude = 9.0,
        updatedAtMs = 1,
        channel = Channel.CLOUD,
    )

    @Test fun openingReadsTheStoredFixAndDoesNotRefreshOrWake() = runTest {
        val triggers = mutableListOf<RefreshTrigger>()
        val controller = controller(fleet = true, stored = parked, refresh = { triggers += it; parked })
        controller.open()
        assertEquals(emptyList<RefreshTrigger>(), triggers)
        assertEquals(FindCarBlock.PERMISSION_PENDING, controller.ui.value.block)
        assertFalse(controller.ui.value.tracking)
        assertFalse(controller.ui.value.showRefresh)
    }

    @Test fun bluetoothModeExplainsItselfAndDoesNotAskForARefresh() = runTest {
        val controller = controller(fleet = false, stored = parked)
        controller.open()
        controller.onPermission(true)
        controller.onHardware(gps = true, compass = true)
        controller.onUserFix(45.0, 9.0)
        controller.onHeading(0.0)
        assertEquals(FindCarBlock.BLE_ONLY, controller.ui.value.block)
        assertEquals(text(R.string.find_car_ble_only), controller.ui.value.message)
        assertFalse(controller.ui.value.showRefresh)
        assertFalse(controller.ui.value.tracking)
        assertNull(controller.ui.value.distance)
    }

    @Test fun aMissingParkedFixOffersRefreshAndStillDoesNotCallIt() = runTest {
        val triggers = mutableListOf<RefreshTrigger>()
        val controller = controller(fleet = true, stored = parked.copy(latitude = null, longitude = null), refresh = {
            triggers += it
            parked
        })
        controller.open()
        assertEquals(FindCarBlock.NO_CAR_LOCATION, controller.ui.value.block)
        assertEquals(text(R.string.find_car_no_location), controller.ui.value.message)
        assertTrue(controller.ui.value.showRefresh)
        assertEquals(emptyList<RefreshTrigger>(), triggers)
    }

    @Test fun aZeroZeroReadingIsTreatedAsNoParkedFix() = runTest {
        val controller = controller(fleet = true, stored = parked.copy(latitude = 0.0, longitude = 0.0))
        controller.open()
        assertEquals(FindCarBlock.NO_CAR_LOCATION, controller.ui.value.block)
    }

    @Test fun refreshIsTheManualReadAndThenPointsOnceSensorsArrive() = runTest {
        val triggers = mutableListOf<RefreshTrigger>()
        var stored: Snapshot? = parked.copy(latitude = null, longitude = null)
        val controller = controller(fleet = true, stored = { stored }, refresh = {
            triggers += it
            stored = parked
            parked
        })
        controller.open()
        controller.refreshNow()
        assertEquals(listOf(RefreshTrigger.MANUAL), triggers)
        assertEquals(FindCarBlock.PERMISSION_PENDING, controller.ui.value.block)
        controller.onPermission(false)
        assertEquals(FindCarBlock.PERMISSION_DENIED, controller.ui.value.block)
        assertEquals(text(R.string.find_car_permission_denied), controller.ui.value.message)
        assertTrue(controller.ui.value.showAllow)
        assertFalse(controller.ui.value.tracking)
        controller.onPermission(true)
        controller.onHardware(gps = false, compass = false)
        assertEquals(FindCarBlock.NO_SENSORS, controller.ui.value.block)
        controller.onHardware(gps = false, compass = true)
        assertEquals(FindCarBlock.NO_GPS, controller.ui.value.block)
        controller.onHardware(gps = true, compass = false)
        assertEquals(FindCarBlock.NO_COMPASS, controller.ui.value.block)
        controller.onHardware(gps = true, compass = true)
        assertEquals(FindCarBlock.LOCATING, controller.ui.value.block)
        assertTrue(controller.ui.value.tracking)
        controller.onUserFix(45.0, 9.0)
        assertEquals(FindCarBlock.LOCATING, controller.ui.value.block)
        controller.onHeading(0.0)
        assertNull(controller.ui.value.block)
        assertEquals(text(R.string.find_car_meters, 111), controller.ui.value.distance)
        assertEquals(0f, controller.ui.value.arrowDegrees!!, 1f)
        assertTrue(controller.ui.value.showRefresh)
        assertTrue(controller.ui.value.tracking)
        controller.onHeading(90.0)
        assertEquals(-90f, controller.ui.value.arrowDegrees!!, 1f)
    }

    @Test fun leavingTheScreenDropsTheWatchFix() = runTest {
        val controller = controller(fleet = true, stored = parked)
        controller.open()
        controller.onPermission(true)
        controller.onHardware(gps = true, compass = true)
        controller.onUserFix(45.0, 9.0)
        controller.onHeading(0.0)
        assertEquals(text(R.string.find_car_meters, 111), controller.ui.value.distance)
        controller.clearUserFix()
        assertEquals(FindCarBlock.LOCATING, controller.ui.value.block)
        assertNull(controller.ui.value.distance)
        assertNull(controller.ui.value.arrowDegrees)
    }

    @Test fun aFailedSignInSurfacesAuthRequiredAfterTheManualRefresh() = runTest {
        val triggers = mutableListOf<RefreshTrigger>()
        val controller = controller(fleet = true, stored = parked, refresh = {
            triggers += it
            throw AuthRequiredException("401")
        })
        controller.open()
        controller.refreshNow()
        assertEquals(listOf(RefreshTrigger.MANUAL), triggers)
        assertTrue(controller.ui.value.authRequired)
        assertFalse(controller.ui.value.refreshing)
    }

    @Test fun aNestedRefreshDoesNotStartASecondRead() = runTest {
        val triggers = mutableListOf<RefreshTrigger>()
        lateinit var controller: FindCarController
        controller = controller(fleet = true, stored = parked, refresh = {
            triggers += it
            controller.refreshNow()
            parked
        })
        controller.open()
        controller.refreshNow()
        assertEquals(listOf(RefreshTrigger.MANUAL), triggers)
        assertFalse(controller.ui.value.refreshing)
    }

    private fun controller(
        fleet: Boolean,
        stored: Snapshot?,
        refresh: suspend (RefreshTrigger) -> Snapshot? = { stored },
    ) = controller(fleet, { stored }, refresh)

    private fun controller(
        fleet: Boolean,
        stored: suspend () -> Snapshot?,
        refresh: suspend (RefreshTrigger) -> Snapshot?,
    ) = FindCarController(fleetEnabled = { fleet }, snapshot = stored, refresh = refresh)
}
