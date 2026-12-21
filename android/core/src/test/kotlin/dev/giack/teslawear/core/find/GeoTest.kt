package dev.giack.teslawear.core.find

import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeoTest {
    @Test fun oneDegreeOfLongitudeAtTheEquatorIsAbout111KmEast() {
        val meters = distanceMeters(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0))
        assertEquals(111_194.9, meters, 1.0)
        assertEquals(90.0, bearingDegrees(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0)), 0.001)
    }

    @Test fun oneDegreeOfLatitudeIsDueNorth() {
        val meters = distanceMeters(GeoPoint(0.0, 0.0), GeoPoint(1.0, 0.0))
        assertEquals(111_194.9, meters, 1.0)
        assertEquals(0.0, bearingDegrees(GeoPoint(0.0, 0.0), GeoPoint(1.0, 0.0)), 0.001)
    }

    @Test fun southAndWestBearings() {
        assertEquals(180.0, bearingDegrees(GeoPoint(0.0, 0.0), GeoPoint(-1.0, 0.0)), 0.001)
        assertEquals(270.0, bearingDegrees(GeoPoint(0.0, 0.0), GeoPoint(0.0, -1.0)), 0.001)
    }

    @Test fun theShortPathAcrossTheDateLineGoesEast() {
        val from = GeoPoint(0.0, 179.0)
        val to = GeoPoint(0.0, -179.0)
        assertEquals(90.0, bearingDegrees(from, to), 0.05)
        assertTrue(distanceMeters(from, to) < 250_000.0)
    }

    @Test fun theSamePointHasNoDistanceAndNoBearing() {
        val here = GeoPoint(45.4642, 9.1900)
        assertEquals(0.0, distanceMeters(here, here), 0.001)
        assertEquals(0.0, bearingDegrees(here, here), 0.001)
    }

    @Test fun newYorkToLondonIsThePublishedGreatCircle() {
        val meters = distanceMeters(GeoPoint(40.7128, -74.0060), GeoPoint(51.5074, -0.1278))
        assertEquals(5_570_000.0, meters, 20_000.0)
    }

    @Test fun theArrowRotatesClockwiseFromTheWatchHeading() {
        assertEquals(0.0, arrowRotationDegrees(bearingDegrees = 20.0, headingDegrees = 20.0), 0.001)
        assertEquals(90.0, arrowRotationDegrees(bearingDegrees = 90.0, headingDegrees = 0.0), 0.001)
        assertEquals(-90.0, arrowRotationDegrees(bearingDegrees = 0.0, headingDegrees = 90.0), 0.001)
        assertEquals(20.0, arrowRotationDegrees(bearingDegrees = 10.0, headingDegrees = 350.0), 0.001)
        assertEquals(-20.0, arrowRotationDegrees(bearingDegrees = 350.0, headingDegrees = 10.0), 0.001)
        assertEquals(180.0, arrowRotationDegrees(bearingDegrees = 0.0, headingDegrees = 180.0), 0.001)
    }

    @Test fun arrowRotationStaysWithinHalfATurn() {
        val delta = arrowRotationDegrees(bearingDegrees = 10.0, headingDegrees = 200.0)
        assertTrue(delta > -180.0 && delta <= 180.0)
    }

    @Test fun distanceLabelsUseMetersThenOneDecimalKilometer() {
        assertEquals("0 m", distanceSpec(0.0).englishLabel())
        assertEquals("0 m", distanceSpec(-4.0).englishLabel())
        assertEquals("1 m", distanceSpec(0.5).englishLabel())
        assertEquals("120 m", distanceSpec(120.4).englishLabel())
        assertEquals("999 m", distanceSpec(999.4).englishLabel())
        assertEquals("1.0 km", distanceSpec(999.5).englishLabel())
        assertEquals("1.0 km", distanceSpec(1000.0).englishLabel())
        assertEquals("1.4 km", distanceSpec(1400.0).englishLabel())
        assertEquals("1.5 km", distanceSpec(1499.0).englishLabel())
        assertEquals("12.3 km", distanceSpec(12_345.0).englishLabel())
    }

    @Test fun kilometerLabelsFollowTheLocaleDecimalSeparator() {
        val label = distanceSpec(1400.0).label(Locale.ITALY)
        assertEquals("1,4 km", label)
    }

    @Test fun aParkedFixRejectsAMissingOrNullIslandReading() {
        assertEquals(null, parkedFix(null, 9.0))
        assertEquals(null, parkedFix(45.0, null))
        assertEquals(null, parkedFix(0.0, 0.0))
        assertEquals(null, parkedFix(91.0, 9.0))
        assertEquals(null, parkedFix(45.0, 181.0))
        assertEquals(null, parkedFix(Double.NaN, 9.0))
        assertEquals(GeoPoint(45.4642, 9.19), parkedFix(45.4642, 9.19))
    }

    @Test fun theWatchFixAllowsTheGulfOfGuineaButNotANonCoordinate() {
        assertEquals(GeoPoint(0.0, 0.0), userFix(0.0, 0.0))
        assertEquals(null, userFix(Double.POSITIVE_INFINITY, 1.0))
        assertEquals(null, userFix(10.0, -181.0))
    }

    private fun assertEquals(expected: Double, actual: Double, delta: Double) {
        assertTrue(abs(expected - actual) <= delta, "$actual not within $delta of $expected")
    }
}
