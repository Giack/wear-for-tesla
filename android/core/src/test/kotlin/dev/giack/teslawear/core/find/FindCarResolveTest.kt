package dev.giack.teslawear.core.find

import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FindCarResolveTest {
    private val car = FindCarFacts(
        fleetEnabled = true,
        carLatitude = 45.001,
        carLongitude = 9.0,
        permission = FindCarPermission.GRANTED,
        gpsPresent = true,
        compassPresent = true,
        userLatitude = 45.0,
        userLongitude = 9.0,
        headingDegrees = 0.0,
    )

    @Test fun bluetoothModeNeverPointsEvenWithAStoredFix() {
        val view = resolveFindCar(car.copy(fleetEnabled = false))
        assertEquals(FindCarView.BleOnly, view)
        assertFalse(shouldTrackUser(car.copy(fleetEnabled = false)))
    }

    @Test fun aMissingParkedFixAsksForAnExplicitRefreshAndDoesNotTrack() {
        val view = resolveFindCar(car.copy(carLatitude = null, carLongitude = null))
        assertEquals(FindCarView.NoCarLocation, view)
        assertFalse(shouldTrackUser(car.copy(carLatitude = null)))
    }

    @Test fun aZeroZeroFleetReadingIsNotAParkedCar() {
        assertEquals(FindCarView.NoCarLocation, resolveFindCar(car.copy(carLatitude = 0.0, carLongitude = 0.0)))
    }

    @Test fun permissionDeniedIsItsOwnState() {
        val denied = car.copy(permission = FindCarPermission.DENIED)
        assertEquals(FindCarView.PermissionDenied, resolveFindCar(denied))
        assertFalse(shouldTrackUser(denied))
    }

    @Test fun permissionIsPendingUntilTheUserAnswers() {
        val pending = car.copy(permission = FindCarPermission.UNKNOWN)
        assertEquals(FindCarView.PermissionPending, resolveFindCar(pending))
        assertFalse(shouldTrackUser(pending))
    }

    @Test fun missingSensorsAreNamedSeparatelyAndTogether() {
        assertEquals(FindCarView.NoSensors, resolveFindCar(car.copy(gpsPresent = false, compassPresent = false)))
        assertEquals(FindCarView.NoGps, resolveFindCar(car.copy(gpsPresent = false, compassPresent = true)))
        assertEquals(FindCarView.NoCompass, resolveFindCar(car.copy(gpsPresent = true, compassPresent = false)))
        assertFalse(shouldTrackUser(car.copy(gpsPresent = false)))
    }

    @Test fun locatingUntilBothAFixAndAHeadingArrive() {
        assertEquals(FindCarView.Locating, resolveFindCar(car.copy(userLatitude = null, userLongitude = null, headingDegrees = null)))
        assertEquals(FindCarView.Locating, resolveFindCar(car.copy(headingDegrees = null)))
        assertEquals(FindCarView.Locating, resolveFindCar(car.copy(userLatitude = null)))
        assertTrue(shouldTrackUser(car.copy(userLatitude = null, headingDegrees = null)))
    }

    @Test fun sensorsNotProbedYetStayOnLocatingAndDoNotTrack() {
        val unknown = car.copy(gpsPresent = null, compassPresent = null, userLatitude = null, headingDegrees = null)
        assertEquals(FindCarView.Locating, resolveFindCar(unknown))
        assertFalse(shouldTrackUser(unknown))
    }

    @Test fun pointingReportsDistanceAndAnArrowRelativeToTheHeading() {
        val view = resolveFindCar(car) as FindCarView.Pointing
        assertEquals("111 m", distanceSpec(view.distanceMeters).englishLabel())
        assertEquals(0.0, view.arrowDegrees, 1.0)
        val turned = resolveFindCar(car.copy(headingDegrees = 90.0)) as FindCarView.Pointing
        assertEquals(-90.0, turned.arrowDegrees, 1.0)
        assertTrue(shouldTrackUser(car))
    }

    @Test fun aBleReadKeepsTheParkedCoordinates() {
        val parked = Snapshot(latitude = 45.0, longitude = 9.0, updatedAtMs = 1, channel = Channel.CLOUD)
        val ble = Snapshot(batteryPct = 70, updatedAtMs = 2, channel = Channel.BLE)
        val merged = parked.mergedWith(ble)
        assertEquals(45.0, merged.latitude)
        assertEquals(9.0, merged.longitude)
        assertEquals(70, merged.batteryPct)
    }

    @Test fun aNewFleetFixReplacesTheParkedCoordinates() {
        val parked = Snapshot(latitude = 45.0, longitude = 9.0, updatedAtMs = 1, channel = Channel.CLOUD)
        val moved = Snapshot(latitude = 46.0, longitude = 10.0, updatedAtMs = 2, channel = Channel.CLOUD)
        val merged = parked.mergedWith(moved)
        assertEquals(46.0, merged.latitude)
        assertEquals(10.0, merged.longitude)
    }

    @Test fun aPartialCoordinateDoesNotMixOldAndNew() {
        val parked = Snapshot(latitude = 45.0, longitude = 9.0, updatedAtMs = 1, channel = Channel.CLOUD)
        val partial = Snapshot(latitude = 46.0, longitude = null, updatedAtMs = 2, channel = Channel.CLOUD)
        val merged = parked.mergedWith(partial)
        assertEquals(45.0, merged.latitude)
        assertEquals(9.0, merged.longitude)
    }

    private fun assertEquals(expected: Double, actual: Double?, delta: Double) {
        assertTrue(actual != null && kotlin.math.abs(expected - actual) <= delta, "$actual not within $delta of $expected")
    }
}
