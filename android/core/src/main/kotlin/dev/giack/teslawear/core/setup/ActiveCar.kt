package dev.giack.teslawear.core.setup

import dev.giack.teslawear.core.BleLink
import dev.giack.teslawear.core.CloudLink
import dev.giack.teslawear.core.CommandRouter
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.fleet.VehicleApi

/**
 * Builds the command path for the active car only. [bleFor] and [cloudFor] are called with that
 * car's VIN, so a command cannot be aimed at another car by accident.
 */
class ActiveCarCommands(
    private val setup: Setup,
    private val bleFor: (vin: String) -> BleLink,
    private val cloudFor: ((vin: String) -> CloudLink?)?,
) {
    fun router(): CommandRouter? {
        val vin = setup.state.car?.vin ?: return null
        val cloud = if (setup.state.fleetEnabled) cloudFor?.invoke(vin) else null
        return CommandRouter(bleFor(vin), cloud)
    }
}

/**
 * Switches the active car and returns the snapshot already stored for it.
 * [api] is the Fleet client the rest of the app uses. This function must not call it: a switch
 * is not a command and not a refresh, so it must not wake a car or read one.
 */
suspend fun selectActiveCar(
    setup: Setup,
    vin: String,
    cached: suspend (vin: String) -> Snapshot?,
    @Suppress("UNUSED_PARAMETER") api: VehicleApi,
): Snapshot? {
    setup.selectCar(vin)
    return cached(vin)
}
