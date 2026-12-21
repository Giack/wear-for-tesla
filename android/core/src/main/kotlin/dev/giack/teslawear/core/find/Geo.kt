package dev.giack.teslawear.core.find

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A latitude/longitude pair in degrees. */
data class GeoPoint(val latitudeDeg: Double, val longitudeDeg: Double)

private const val EARTH_RADIUS_M = 6_371_000.0

/** Great-circle distance in meters (haversine, mean Earth radius). */
fun distanceMeters(from: GeoPoint, to: GeoPoint): Double {
    val phi1 = Math.toRadians(from.latitudeDeg)
    val phi2 = Math.toRadians(to.latitudeDeg)
    val dPhi = Math.toRadians(to.latitudeDeg - from.latitudeDeg)
    val dLambda = Math.toRadians(to.longitudeDeg - from.longitudeDeg)
    val a = sin(dPhi / 2).pow(2) + cos(phi1) * cos(phi2) * sin(dLambda / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return EARTH_RADIUS_M * c
}

/** Initial bearing in degrees clockwise from true north, in `[0, 360)`. The same point bears `0`. */
fun bearingDegrees(from: GeoPoint, to: GeoPoint): Double {
    if (distanceMeters(from, to) < 1.0) return 0.0
    val phi1 = Math.toRadians(from.latitudeDeg)
    val phi2 = Math.toRadians(to.latitudeDeg)
    val dLambda = Math.toRadians(to.longitudeDeg - from.longitudeDeg)
    val y = sin(dLambda) * cos(phi2)
    val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
    return normalizeDegrees(Math.toDegrees(atan2(y, x)))
}

/**
 * Clockwise degrees to rotate an up-pointing arrow so it aims along [bearingDegrees]
 * while the watch's 12 o'clock mark faces [headingDegrees]. Result is in `(-180, 180]`.
 */
fun arrowRotationDegrees(bearingDegrees: Double, headingDegrees: Double): Double {
    var delta = normalizeDegrees(bearingDegrees) - normalizeDegrees(headingDegrees)
    if (delta > 180.0) delta -= 360.0
    if (delta <= -180.0) delta += 360.0
    return delta
}

private fun normalizeDegrees(degrees: Double): Double {
    val wrapped = degrees % 360.0
    return if (wrapped < 0) wrapped + 360.0 else wrapped
}

/** How a distance is shown: whole meters under 1 km, otherwise kilometers to one decimal. */
sealed interface DistanceSpec {
    data class Meters(val meters: Int) : DistanceSpec
    data class Kilometers(val kilometers: Double) : DistanceSpec
}

fun distanceSpec(meters: Double): DistanceSpec {
    val safe = if (meters.isFinite()) meters.coerceAtLeast(0.0) else 0.0
    val rounded = safe.roundToInt()
    return if (rounded < 1000) DistanceSpec.Meters(rounded) else DistanceSpec.Kilometers(rounded / 1000.0)
}

fun DistanceSpec.englishLabel(): String = label(Locale.US)

fun DistanceSpec.label(locale: Locale): String = when (this) {
    is DistanceSpec.Meters -> "$meters m"
    is DistanceSpec.Kilometers -> String.format(locale, "%.1f km", kilometers)
}

/** Fleet `drive_state` fix. `0,0` is Tesla's empty reading, not a parked car. */
fun parkedFix(latitude: Double?, longitude: Double?): GeoPoint? {
    val point = coordinate(latitude, longitude) ?: return null
    if (point.latitudeDeg == 0.0 && point.longitudeDeg == 0.0) return null
    return point
}

/** The watch's own GPS fix. Unlike [parkedFix], `0,0` is a real coordinate. */
fun userFix(latitude: Double?, longitude: Double?): GeoPoint? = coordinate(latitude, longitude)

private fun coordinate(latitude: Double?, longitude: Double?): GeoPoint? {
    if (latitude == null || longitude == null) return null
    if (!latitude.isFinite() || !longitude.isFinite()) return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return GeoPoint(latitude, longitude)
}
