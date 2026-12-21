package dev.giack.teslawear.ui

import dev.giack.teslawear.R
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.find.DistanceSpec
import dev.giack.teslawear.core.find.FindCarFacts
import dev.giack.teslawear.core.find.FindCarPermission
import dev.giack.teslawear.core.find.FindCarView
import dev.giack.teslawear.core.find.distanceSpec
import dev.giack.teslawear.core.find.resolveFindCar
import dev.giack.teslawear.core.find.shouldTrackUser
import dev.giack.teslawear.core.fleet.AuthRequiredException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class FindCarBlock {
    BLE_ONLY,
    NO_CAR_LOCATION,
    PERMISSION_DENIED,
    PERMISSION_PENDING,
    NO_GPS,
    NO_COMPASS,
    NO_SENSORS,
    LOCATING,
}

/** What the compass screen draws. The watch's own position is never part of this. */
data class FindCarUi(
    val block: FindCarBlock? = null,
    val message: UiText? = null,
    val distance: UiText? = null,
    val arrowDegrees: Float? = null,
    val refreshing: Boolean = false,
    val authRequired: Boolean = false,
    val showRefresh: Boolean = false,
    val showAllow: Boolean = false,
    /** Foreground GPS and compass listeners should be registered. */
    val tracking: Boolean = false,
)

/**
 * Compass screen state. [open] only reads the stored snapshot: it does not refresh and does not wake the car.
 * [refreshNow] is the home screen's manual refresh, and the only call here that may wake the car.
 */
class FindCarController(
    private val fleetEnabled: () -> Boolean,
    private val snapshot: suspend () -> Snapshot?,
    private val refresh: suspend (RefreshTrigger) -> Snapshot?,
) {
    private val _ui = MutableStateFlow(FindCarUi())
    val ui: StateFlow<FindCarUi> = _ui

    private var permission = FindCarPermission.UNKNOWN
    private var gpsPresent: Boolean? = null
    private var compassPresent: Boolean? = null
    private var userLatitude: Double? = null
    private var userLongitude: Double? = null
    private var headingDegrees: Double? = null
    private var carLatitude: Double? = null
    private var carLongitude: Double? = null
    private var refreshing = false
    private var authRequired = false

    suspend fun open() {
        rememberCar(snapshot())
        publish()
    }

    fun onPermission(granted: Boolean) {
        permission = if (granted) FindCarPermission.GRANTED else FindCarPermission.DENIED
        publish()
    }

    fun onHardware(gps: Boolean, compass: Boolean) {
        gpsPresent = gps
        compassPresent = compass
        publish()
    }

    /** Watch GPS. Kept in memory for this screen only. */
    fun onUserFix(latitude: Double, longitude: Double) {
        userLatitude = latitude
        userLongitude = longitude
        publish()
    }

    fun onHeading(degrees: Double) {
        headingDegrees = degrees
        publish()
    }

    /** Forget the watch's position and heading. Called when the screen closes. */
    fun clearUserFix() {
        userLatitude = null
        userLongitude = null
        headingDegrees = null
        publish()
    }

    suspend fun refreshNow() {
        if (refreshing) return
        refreshing = true
        publish()
        val fresh = try {
            refresh(RefreshTrigger.MANUAL)
        } catch (_: AuthRequiredException) {
            authRequired = true
            refreshing = false
            publish()
            return
        }
        rememberCar(fresh ?: snapshot())
        refreshing = false
        publish()
    }

    private fun rememberCar(stored: Snapshot?) {
        carLatitude = stored?.latitude
        carLongitude = stored?.longitude
    }

    private fun facts() = FindCarFacts(
        fleetEnabled = fleetEnabled(),
        carLatitude = carLatitude,
        carLongitude = carLongitude,
        permission = permission,
        gpsPresent = gpsPresent,
        compassPresent = compassPresent,
        userLatitude = userLatitude,
        userLongitude = userLongitude,
        headingDegrees = headingDegrees,
    )

    private fun publish() {
        val facts = facts()
        _ui.value = findCarUi(resolveFindCar(facts), refreshing, authRequired, shouldTrackUser(facts))
    }
}

internal fun findCarUi(
    view: FindCarView,
    refreshing: Boolean,
    authRequired: Boolean,
    tracking: Boolean,
): FindCarUi {
    val progress = if (refreshing) text(R.string.home_refreshing) else null
    val base = when (view) {
        FindCarView.BleOnly -> FindCarUi(
            block = FindCarBlock.BLE_ONLY,
            message = text(R.string.find_car_ble_only),
        )
        FindCarView.NoCarLocation -> FindCarUi(
            block = FindCarBlock.NO_CAR_LOCATION,
            message = progress ?: text(R.string.find_car_no_location),
            showRefresh = !refreshing,
        )
        FindCarView.PermissionDenied -> FindCarUi(
            block = FindCarBlock.PERMISSION_DENIED,
            message = text(R.string.find_car_permission_denied),
            showAllow = true,
        )
        FindCarView.PermissionPending -> FindCarUi(
            block = FindCarBlock.PERMISSION_PENDING,
            message = text(R.string.find_car_permission_pending),
        )
        FindCarView.NoGps -> FindCarUi(
            block = FindCarBlock.NO_GPS,
            message = text(R.string.find_car_no_gps),
        )
        FindCarView.NoCompass -> FindCarUi(
            block = FindCarBlock.NO_COMPASS,
            message = text(R.string.find_car_no_compass),
        )
        FindCarView.NoSensors -> FindCarUi(
            block = FindCarBlock.NO_SENSORS,
            message = text(R.string.find_car_no_sensors),
        )
        FindCarView.Locating -> FindCarUi(
            block = FindCarBlock.LOCATING,
            message = progress ?: text(R.string.find_car_locating),
        )
        is FindCarView.Pointing -> FindCarUi(
            distance = distanceText(view.distanceMeters),
            arrowDegrees = view.arrowDegrees.toFloat(),
            message = progress,
            showRefresh = !refreshing,
        )
    }
    return base.copy(refreshing = refreshing, authRequired = authRequired, tracking = tracking)
}

internal fun distanceText(meters: Double): UiText = when (val spec = distanceSpec(meters)) {
    is DistanceSpec.Meters -> text(R.string.find_car_meters, spec.meters)
    is DistanceSpec.Kilometers -> text(R.string.find_car_kilometers, spec.kilometers)
}
