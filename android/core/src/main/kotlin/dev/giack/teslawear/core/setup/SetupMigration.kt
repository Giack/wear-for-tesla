package dev.giack.teslawear.core.setup

/**
 * The single-car preferences written before the garage existed.
 * [localName] and [vin] are whatever was stored; a missing car is an unfinished setup.
 */
data class LegacySetup(
    val localName: String?,
    val vin: String?,
    val model: String?,
    val paint: String?,
    val wheels: String?,
    val profileSource: String?,
    val bleKey: String?,
    val fleetEnabled: Boolean,
)

/**
 * One stored car becomes the only car in the garage, and stays the active one.
 * Pairing, Fleet mode and the profile are copied. Nothing here talks to the car or to Tesla.
 */
fun migrateLegacySetup(legacy: LegacySetup): SetupState {
    val profile = legacy.profile()
    val ble = runCatching { BleKeyStatus.valueOf(legacy.bleKey ?: BleKeyStatus.NONE.name) }.getOrDefault(BleKeyStatus.NONE)
    val name = legacy.localName
    if (name == null) return SetupState(fleetEnabled = legacy.fleetEnabled, pendingProfile = profile)
    return SetupState(
        cars = listOf(AccountCar(Car(name, legacy.vin), displayName = "", profile = profile, bleKey = ble)),
        activeLocalName = name,
        fleetEnabled = legacy.fleetEnabled,
    )
}

private fun LegacySetup.profile(): CarProfile? {
    val model = model?.let { runCatching { CarModel.valueOf(it) }.getOrNull() } ?: return null
    val source = profileSource?.let { runCatching { ProfileSource.valueOf(it) }.getOrNull() } ?: ProfileSource.USER
    return CarProfile(model, paint.orEmpty(), wheels.orEmpty(), source)
}

/**
 * The single snapshot file becomes that car's slot. A garage that already has slots is left alone,
 * and a snapshot with no active VIN stays in [legacy] until a car exists to own it.
 */
fun migrateLegacySnapshot(legacy: String?, slots: Map<String, String>, activeVin: String?): Map<String, String> {
    if (slots.isNotEmpty() || legacy.isNullOrEmpty() || activeVin.isNullOrBlank()) return slots
    return mapOf(activeVin to legacy)
}

/** Preference and key names that used to be global and are now one per car. */
object VehicleScope {
    const val LEGACY_PINS = "vehicle_keys"
    const val LEGACY_BLE_ADDRESS = "address"

    fun sessionPrefs(transport: String, vin: String) = "sessions_${transport}_$vin"

    fun legacySessionPrefs(transport: String) = "sessions_$transport"

    fun pinsPrefs(vin: String) = "vehicle_keys_$vin"

    fun bleAddressKey(vin: String) = "address_$vin"

    /** Copies [legacy] only when [scoped] has never been written. */
    fun <T> adopt(legacy: Map<String, T>, scoped: Map<String, T>): Map<String, T> =
        if (scoped.isNotEmpty() || legacy.isEmpty()) scoped else legacy
}
