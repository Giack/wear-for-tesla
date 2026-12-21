package dev.giack.teslawear.core.find

enum class FindCarPermission { UNKNOWN, GRANTED, DENIED }

/**
 * What the compass screen already knows. Built only from the stored snapshot and from sensors
 * that run while the screen is open. Nothing here wakes the car or leaves the watch.
 */
data class FindCarFacts(
    val fleetEnabled: Boolean,
    val carLatitude: Double? = null,
    val carLongitude: Double? = null,
    val permission: FindCarPermission = FindCarPermission.UNKNOWN,
    /** Null until the watch has been asked whether the sensor exists. */
    val gpsPresent: Boolean? = null,
    val compassPresent: Boolean? = null,
    val userLatitude: Double? = null,
    val userLongitude: Double? = null,
    /** Compass azimuth in degrees clockwise from true north. The watch's 12 o'clock mark is forward. */
    val headingDegrees: Double? = null,
)

sealed interface FindCarView {
    data object BleOnly : FindCarView
    data object NoCarLocation : FindCarView
    data object PermissionDenied : FindCarView
    data object PermissionPending : FindCarView
    data object NoGps : FindCarView
    data object NoCompass : FindCarView
    data object NoSensors : FindCarView
    data object Locating : FindCarView
    data class Pointing(val distanceMeters: Double, val arrowDegrees: Double) : FindCarView
}

/** Which screen to draw. Order is the order the user should hear the reason. */
fun resolveFindCar(facts: FindCarFacts): FindCarView {
    if (!facts.fleetEnabled) return FindCarView.BleOnly
    val car = parkedFix(facts.carLatitude, facts.carLongitude) ?: return FindCarView.NoCarLocation
    when (facts.permission) {
        FindCarPermission.UNKNOWN -> return FindCarView.PermissionPending
        FindCarPermission.DENIED -> return FindCarView.PermissionDenied
        FindCarPermission.GRANTED -> Unit
    }
    if (facts.gpsPresent == false && facts.compassPresent == false) return FindCarView.NoSensors
    if (facts.gpsPresent == false) return FindCarView.NoGps
    if (facts.compassPresent == false) return FindCarView.NoCompass
    val user = userFix(facts.userLatitude, facts.userLongitude)
    val heading = facts.headingDegrees?.takeIf { it.isFinite() }
    if (user == null || heading == null) return FindCarView.Locating
    return FindCarView.Pointing(
        distanceMeters = distanceMeters(user, car),
        arrowDegrees = arrowRotationDegrees(bearingDegrees(user, car), heading),
    )
}

/** True only while a foreground GPS and compass listener should be registered. */
fun shouldTrackUser(facts: FindCarFacts): Boolean {
    if (!facts.fleetEnabled) return false
    if (parkedFix(facts.carLatitude, facts.carLongitude) == null) return false
    if (facts.permission != FindCarPermission.GRANTED) return false
    return facts.gpsPresent == true && facts.compassPresent == true
}
