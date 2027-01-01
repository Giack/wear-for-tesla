package dev.giack.teslawear.core.setup

import dev.giack.teslawear.core.fleet.FleetVehicle
import dev.giack.teslawear.protocol.BleFraming

enum class BleKeyStatus { NONE, PENDING, PAIRED }

/**
 * One car on the account. The BLE key is the watch's own key; [bleKey] records whether this car has
 * accepted it. Another car keeps its own status.
 */
data class AccountCar(
    val car: Car,
    val displayName: String = "",
    val profile: CarProfile? = null,
    val bleKey: BleKeyStatus = BleKeyStatus.NONE,
)

data class SetupState(
    val cars: List<AccountCar> = emptyList(),
    /** Advertised local name of the car commands, the Tile and complications follow. */
    val activeLocalName: String? = null,
    val fleetEnabled: Boolean = false,
    /**
     * Profile chosen before a car exists (Bluetooth onboarding asks for the picture first).
     * Copied onto the car when one is chosen.
     */
    val pendingProfile: CarProfile? = null,
) {
    val active: AccountCar? get() = cars.firstOrNull { it.car.localName == activeLocalName }
    val car: Car? get() = active?.car
    val profile: CarProfile? get() = active?.profile ?: pendingProfile
    val bleKey: BleKeyStatus get() = active?.bleKey ?: BleKeyStatus.NONE

    /** Name Tesla gave the car. Empty until the account list has been read. */
    val activeName: String get() = active?.displayName?.trim().orEmpty()

    /** True when the garage holds more than one car, so surfaces may need to tell them apart. */
    val hasMultipleCars: Boolean get() = cars.size > 1

    /** Usable: Fleet mode reaches the car by VIN, otherwise a paired BLE key is needed. */
    val isConfigured: Boolean get() = car != null && (bleKey == BleKeyStatus.PAIRED || (fleetEnabled && car?.vin != null))

    /** Fleet is on, cars are known, and the user has not chosen one yet. */
    val needsCarChoice: Boolean get() = fleetEnabled && active == null && cars.any { it.car.vin != null }
}

/** The car the watch drives: found by its advertised local name. Commands also need the VIN (it is part of every signature). */
data class Car(val localName: String, val vin: String? = null) {
    companion object {
        fun fromVin(vin: String) = Car(BleFraming.vehicleLocalName(vin), vin)
    }
}

enum class CarModel { MODEL_3, MODEL_Y }

/** Where the car profile came from: picked by the user, or read through Fleet mode. */
enum class ProfileSource { USER, FLEET }

/** What the car looks like; drives the Car illustration. */
data class CarProfile(val model: CarModel, val paint: String, val wheels: String, val source: ProfileSource)

interface SetupStore {
    fun load(): SetupState?
    fun save(state: SetupState)
}

/** Single source of truth for which car the watch drives and how it reaches it. */
class Setup(private val store: SetupStore) {
    val state: SetupState get() = store.load() ?: SetupState()

    /**
     * Bluetooth onboarding found [car]. A new car starts unpaired; a car already stored keeps the
     * pairing it had. The chosen car becomes the active one.
     */
    fun chooseCar(car: Car) = update { state ->
        state.withCar(car, displayName = state.cars.firstOrNull { it.car.localName == car.localName }?.displayName.orEmpty())
    }

    fun pickProfile(model: CarModel, paint: String, wheels: String) =
        update { it.withProfile(CarProfile(model, paint, wheels, ProfileSource.USER)) }

    fun applyFleetProfile(model: CarModel, paint: String, wheels: String) =
        update { it.withProfile(CarProfile(model, paint, wheels, ProfileSource.FLEET)) }

    /** Turns Fleet mode on and makes [vin] the active car, keeping that car's pairing if it was already stored. */
    fun enableFleet(vin: String) = update {
        it.withCar(Car.fromVin(vin), displayName = it.cars.firstOrNull { car -> car.car.vin == vin }?.displayName.orEmpty())
            .copy(fleetEnabled = true)
    }

    fun disableFleet() = update { it.copy(fleetEnabled = false) }

    fun bleKeyRequested() = updateActiveBle(BleKeyStatus.PENDING)

    fun bleKeyPaired() = updateActiveBle(BleKeyStatus.PAIRED)

    /** Makes [vin] the active car. Pairing, profiles and cached state are left as they are. */
    fun selectCar(vin: String) = update { state ->
        val match = state.cars.firstOrNull { it.car.vin == vin } ?: return@update state
        state.copy(activeLocalName = match.car.localName)
    }

    /**
     * Folds the account's vehicle list into the garage. A car already stored keeps its pairing and
     * profile. The active car stays active. Cars the list does not mention stay, so a paired car is
     * not dropped when the list is short.
     */
    fun mergeFleetList(vehicles: List<FleetVehicle>) = update { state ->
        val listed = vehicles.map { vehicle ->
            val car = Car.fromVin(vehicle.vin)
            val prev = state.cars.firstOrNull { it.car.vin == vehicle.vin || it.car.localName == car.localName }
            AccountCar(
                car = car,
                displayName = vehicle.displayName.ifBlank { prev?.displayName.orEmpty() },
                profile = prev?.profile ?: state.pendingProfile,
                bleKey = prev?.bleKey ?: BleKeyStatus.NONE,
            )
        }
        val listedNames = listed.map { it.car.localName }.toSet()
        val kept = state.cars.filter { it.car.localName !in listedNames }
        val cars = listed + kept
        val active = state.activeLocalName?.takeIf { name -> cars.any { it.car.localName == name } }
            ?: cars.singleOrNull()?.car?.localName
        state.copy(cars = cars, activeLocalName = active, pendingProfile = null)
    }

    fun reset() = store.save(SetupState())

    /** Forgets every car, profile and key status: the next launch starts onboarding again. */
    fun removeCar() = reset()

    /**
     * Migrates an install provisioned by `setup.sh push-watch` (Fleet secrets, optional BLE key that the
     * script imports only after a successful Bluetooth command). Never touches an existing Setup state.
     */
    fun adoptImportedSecrets(vin: String, hasBleKey: Boolean) {
        if (store.load() != null) return
        val car = Car.fromVin(vin)
        store.save(
            SetupState(
                cars = listOf(AccountCar(car, bleKey = if (hasBleKey) BleKeyStatus.PAIRED else BleKeyStatus.NONE)),
                activeLocalName = car.localName,
                fleetEnabled = true,
            ),
        )
    }

    /**
     * Turns Fleet mode on after a successful `setup.sh push-watch` import. A fresh install still
     * adopts the imported car. An existing garage keeps its cars, pairing, profiles and names;
     * [vin] becomes the active car the same way [enableFleet] does. Call this from the import
     * path only: a later [adoptImportedSecrets] on restart must not turn Fleet back on after
     * [disableFleet].
     */
    fun applyImportedFleet(vin: String, hasBleKey: Boolean) {
        if (store.load() == null) {
            adoptImportedSecrets(vin, hasBleKey)
            return
        }
        enableFleet(vin)
    }

    private fun updateActiveBle(status: BleKeyStatus) = update { state ->
        val active = state.active ?: return@update state
        state.copy(cars = state.cars.map { if (it.car.localName == active.car.localName) it.copy(bleKey = status) else it })
    }

    private fun update(change: (SetupState) -> SetupState) = store.save(change(state))
}

private fun SetupState.withCar(car: Car, displayName: String): SetupState {
    val idx = cars.indexOfFirst { it.car.localName == car.localName }
    val cars = if (idx >= 0) {
        cars.toMutableList().also { list ->
            val prev = list[idx]
            list[idx] = prev.copy(car = car, displayName = displayName.ifBlank { prev.displayName }, profile = prev.profile ?: pendingProfile)
        }
    } else {
        cars + AccountCar(car, displayName = displayName, profile = pendingProfile, bleKey = BleKeyStatus.NONE)
    }
    return copy(cars = cars, activeLocalName = car.localName, pendingProfile = null)
}

private fun SetupState.withProfile(profile: CarProfile): SetupState {
    val active = active ?: return copy(pendingProfile = profile)
    return copy(
        cars = cars.map { if (it.car.localName == active.car.localName) it.copy(profile = profile) else it },
        pendingProfile = null,
    )
}
