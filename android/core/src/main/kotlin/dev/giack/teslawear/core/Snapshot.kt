package dev.giack.teslawear.core

import dev.giack.teslawear.core.fleet.FleetCarConfig
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.VehicleCommand
import kotlin.math.abs

enum class Channel { BLE, CLOUD }

/** Last known vehicle status. Null fields are unknown. */
data class Snapshot(
    val batteryPct: Int? = null,
    val rangeKm: Int? = null,
    val locked: Boolean? = null,
    val climateOn: Boolean? = null,
    val insideTempC: Float? = null,
    val outsideTempC: Float? = null,
    val setTempC: Float? = null,
    /** Max Defrost is on. Null when the car has not reported defrost. */
    val maxDefrostOn: Boolean? = null,
    /** Steering wheel heater is on. Null when unknown or the car has none. */
    val steeringWheelHeater: Boolean? = null,
    /**
     * False when a climate read omitted the heater field (this car has none).
     * Null when climate has not been read yet, so the control stays available.
     */
    val steeringWheelHeaterSupported: Boolean? = null,
    /** Driver seat heater 0–3. Null when unknown or not installed. */
    val seatHeaterLeft: Int? = null,
    /** Passenger seat heater 0–3. Null when unknown or not installed. */
    val seatHeaterRight: Int? = null,
    val autoSeatClimateLeft: Boolean? = null,
    val autoSeatClimateRight: Boolean? = null,
    /** False when a climate read omitted both front seat heater fields. Null until climate is read. */
    val seatHeatersSupported: Boolean? = null,
    /** True when a climate read reported auto seat climate. Null until then. */
    val autoSeatClimateSupported: Boolean? = null,
    /** Driver ventilated seat level 0–3. Null when unknown or not installed. */
    val seatCoolerLeft: Int? = null,
    /** Passenger ventilated seat level 0–3. Null when unknown or not installed. */
    val seatCoolerRight: Int? = null,
    /** True only when a climate read reported front seat ventilation fields. */
    val seatCoolersSupported: Boolean? = null,
    /** Cabin Overheat Protection mode. Null when unknown or not allowed. */
    val cabinOverheatProtection: CabinOverheatMode? = null,
    /** False when the car says Cabin Overheat Protection is unavailable. Null until known. */
    val cabinOverheatSupported: Boolean? = null,
    /** False when the car does not support fan-only Cabin Overheat Protection. Null until known. */
    val cabinOverheatFanOnlySupported: Boolean? = null,
    val climateKeeper: ClimateKeeperMode? = null,
    val chargePortOpen: Boolean? = null,
    val charging: Boolean? = null,
    /** The charge limit the car is set to, in percent. */
    val chargeLimitPct: Int? = null,
    /**
     * When the car expected to reach [chargeLimitPct], from the minutes it reported while charging.
     * An absolute time, so an older reading still points at the same moment. Null when not charging.
     */
    val chargeDoneAtMs: Long? = null,
    /** Charging current the car is set to request, in amps. Null when it has not reported one. */
    val chargingAmps: Int? = null,
    /** Highest charging current the car will accept, in amps, when it reported one. */
    val chargingAmpsMax: Int? = null,
    /** Sentry mode is armed (any state other than off). Null when the car has not reported it. */
    val sentryOn: Boolean? = null,
    val windowsOpen: Boolean? = null,
    val trunkOpen: Boolean? = null,
    val frunkOpen: Boolean? = null,
    /** Last Fleet `drive_state` fix. Null when the car has not reported a position. Never the watch's position. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** The car was asleep at the last check: the other fields date from before it fell asleep. */
    val asleep: Boolean? = null,
    val updatedAtMs: Long,
    /** Last time the car was asked, asleep answers included (those keep [updatedAtMs]); null if never. */
    val checkedAtMs: Long? = null,
    /**
     * When a wake or a command last succeeded. Opening the app treats data from before this as stale
     * for two minutes, without waking the car. Cleared once a later read is trusted.
     */
    val actedAtMs: Long? = null,
    /**
     * State change still waiting to show up in a read (`unlock`, `temp:21.5`, …). Null when nothing is pending.
     * Kept across reads that still show the old value, so a stale `vehicle_data` cannot undo the command.
     */
    val pendingCommand: String? = null,
    val channel: Channel,
    /**
     * Last observed link: Bluetooth, Fleet online, asleep, or offline. Null on snapshots saved
     * before this field existed; [connectionStatus] then falls back to [channel] and [asleep].
     */
    val connection: ConnectionStatus? = null,
    /** Configuration read through Fleet mode; not persisted (the Setup state keeps the car profile). */
    val carConfig: FleetCarConfig? = null,
) {
    /** Fields known in [newer] replace ours; unknown ones keep the previous value. */
    fun mergedWith(newer: Snapshot): Snapshot = Snapshot(
        batteryPct = newer.batteryPct ?: batteryPct,
        rangeKm = newer.rangeKm ?: rangeKm,
        locked = newer.locked ?: locked,
        climateOn = newer.climateOn ?: climateOn,
        insideTempC = newer.insideTempC ?: insideTempC,
        outsideTempC = newer.outsideTempC ?: outsideTempC,
        setTempC = newer.setTempC ?: setTempC,
        maxDefrostOn = newer.maxDefrostOn ?: maxDefrostOn,
        steeringWheelHeater = if (newer.steeringWheelHeaterSupported == false) null
            else newer.steeringWheelHeater ?: steeringWheelHeater,
        steeringWheelHeaterSupported = newer.steeringWheelHeaterSupported ?: steeringWheelHeaterSupported,
        seatHeaterLeft = if (newer.seatHeatersSupported == false) null else newer.seatHeaterLeft ?: seatHeaterLeft,
        seatHeaterRight = if (newer.seatHeatersSupported == false) null else newer.seatHeaterRight ?: seatHeaterRight,
        autoSeatClimateLeft = newer.autoSeatClimateLeft ?: autoSeatClimateLeft,
        autoSeatClimateRight = newer.autoSeatClimateRight ?: autoSeatClimateRight,
        seatHeatersSupported = newer.seatHeatersSupported ?: seatHeatersSupported,
        autoSeatClimateSupported = newer.autoSeatClimateSupported ?: autoSeatClimateSupported,
        seatCoolerLeft = if (newer.seatCoolersSupported == false) null else newer.seatCoolerLeft ?: seatCoolerLeft,
        seatCoolerRight = if (newer.seatCoolersSupported == false) null else newer.seatCoolerRight ?: seatCoolerRight,
        seatCoolersSupported = newer.seatCoolersSupported ?: seatCoolersSupported,
        cabinOverheatProtection = if (newer.cabinOverheatSupported == false) null
            else newer.cabinOverheatProtection ?: cabinOverheatProtection,
        cabinOverheatSupported = newer.cabinOverheatSupported ?: cabinOverheatSupported,
        cabinOverheatFanOnlySupported = newer.cabinOverheatFanOnlySupported ?: cabinOverheatFanOnlySupported,
        climateKeeper = newer.climateKeeper ?: climateKeeper,
        chargePortOpen = newer.chargePortOpen ?: chargePortOpen,
        charging = newer.charging ?: charging,
        chargeLimitPct = newer.chargeLimitPct ?: chargeLimitPct,
        // A car that stopped charging has no finish time; one still charging keeps the last estimate.
        chargeDoneAtMs = if (newer.charging == false) null else newer.chargeDoneAtMs ?: chargeDoneAtMs,
        chargingAmps = newer.chargingAmps ?: chargingAmps,
        chargingAmpsMax = newer.chargingAmpsMax ?: chargingAmpsMax,
        sentryOn = newer.sentryOn ?: sentryOn,
        windowsOpen = newer.windowsOpen ?: windowsOpen,
        trunkOpen = newer.trunkOpen ?: trunkOpen,
        frunkOpen = newer.frunkOpen ?: frunkOpen,
        // A Bluetooth read has no fix. Keep the parked pair, and never mix a new latitude with an old longitude.
        latitude = if (newer.latitude != null && newer.longitude != null) newer.latitude else latitude,
        longitude = if (newer.latitude != null && newer.longitude != null) newer.longitude else longitude,
        asleep = newer.asleep ?: asleep,
        updatedAtMs = newer.updatedAtMs,
        checkedAtMs = newer.checkedAtMs ?: checkedAtMs,
        actedAtMs = newer.actedAtMs ?: actedAtMs,
        pendingCommand = newer.pendingCommand ?: pendingCommand,
        channel = newer.channel,
        connection = newer.connection ?: connection,
    )

    /** When the car was last heard from, data or an asleep answer. */
    val lastCheckMs: Long get() = maxOf(updatedAtMs, checkedAtMs ?: 0)
}

/**
 * Expected state right after [cmd] succeeded, so surfaces stay correct until a read confirms it.
 * [updatedAtMs] is left alone: "Updated … ago" stays the time of the last real read.
 * The car is no longer marked asleep, and [pendingCommand] remembers what the next read should show.
 */
fun Snapshot.afterCommand(cmd: VehicleCommand, nowMs: Long, channel: Channel): Snapshot {
    val code = cmd.stateCode() ?: return this
    return withExpected(code).copy(
        asleep = false, actedAtMs = nowMs, pendingCommand = code, channel = channel,
        connection = if (channel == Channel.BLE) ConnectionStatus.BLUETOOTH else ConnectionStatus.ONLINE,
    )
}

/** A wake succeeded. Clears [asleep] without pretending a new state read happened. */
fun Snapshot.noteAwake(nowMs: Long): Snapshot =
    if (asleep == false && actedAtMs != null) this else copy(asleep = false, actedAtMs = actedAtMs ?: nowMs)

/** Optimistic state for a finished command, including a wake that did not change a field. */
fun Snapshot.afterOutcome(cmd: VehicleCommand, outcome: RouteOutcome, nowMs: Long): Snapshot {
    val done = outcome as? RouteOutcome.Done
    val updated = if (done?.result == CommandResult.Ok) afterCommand(cmd, nowMs, done.channel) else this
    return if (outcome.woke) updated.noteAwake(nowMs) else updated
}

/** True when this read already shows the effect of [cmd]. Commands with no state field always match. */
fun Snapshot.reflects(cmd: VehicleCommand): Boolean = cmd.stateCode()?.let(::reflectsCode) ?: true

/** True when this read shows the effect recorded in [code] (see [VehicleCommand.stateCode]). */
fun Snapshot.reflectsCode(code: String): Boolean = expectation(code)?.matches?.invoke(this) ?: true

/** Puts the expected field for [code] back, leaving the read's timestamp and the other fields as they are. */
fun Snapshot.withExpected(code: String): Snapshot = expectation(code)?.apply?.invoke(this) ?: this

/**
 * Stable id of the field [this] changes, or null for a command that only acts (horn, lights, door, wake).
 * Persisted on [Snapshot.pendingCommand].
 */
fun VehicleCommand.stateCode(): String? = when (this) {
    VehicleCommand.Lock -> "lock"
    VehicleCommand.Unlock -> "unlock"
    VehicleCommand.ClimateOn -> "climate"
    VehicleCommand.ClimateOff -> "climate-off"
    VehicleCommand.ChargePortOpen -> "port"
    VehicleCommand.ChargePortClose -> "port-off"
    VehicleCommand.VentWindows -> "windows"
    VehicleCommand.CloseWindows -> "windows-off"
    VehicleCommand.OpenTrunk -> "trunk"
    VehicleCommand.CloseTrunk -> "trunk-off"
    VehicleCommand.OpenFrunk -> "frunk"
    VehicleCommand.SentryOn -> "sentry"
    VehicleCommand.SentryOff -> "sentry-off"
    VehicleCommand.ChargeStart -> "charge"
    VehicleCommand.ChargeStop -> "charge-off"
    is VehicleCommand.SetTemp -> "temp:$celsius"
    is VehicleCommand.SetChargeLimit -> "limit:$percent"
    is VehicleCommand.SetChargingAmps -> "amps:$amps"
    is VehicleCommand.MaxDefrost -> if (on) "defrost" else "defrost-off"
    is VehicleCommand.SteeringWheelHeater -> if (on) "wheel" else "wheel-off"
    is VehicleCommand.SetSeatHeater -> "seat-${if (left) "l" else "r"}:$level"
    is VehicleCommand.SetSeatCooler -> "cool-${if (left) "l" else "r"}:$level"
    is VehicleCommand.SetAutoSeatClimate -> "seat-${if (left) "l" else "r"}:${if (on) "auto" else "manual"}"
    is VehicleCommand.SetCabinOverheatProtection -> "cop:${cabinOverheatLabel(mode)}"
    is VehicleCommand.SetClimateKeeper -> "keeper:${climateKeeperLabel(mode)}"
    VehicleCommand.WakeVehicle, VehicleCommand.FlashLights, VehicleCommand.Honk, VehicleCommand.UnlatchDriverDoor -> null
}

private data class Expectation(val matches: (Snapshot) -> Boolean, val apply: (Snapshot) -> Snapshot)

private fun expectation(code: String): Expectation? = when (code) {
    "lock" -> Expectation({ it.locked == true }, { it.copy(locked = true) })
    "unlock" -> Expectation({ it.locked == false }, { it.copy(locked = false) })
    "climate" -> Expectation({ it.climateOn == true }, { it.copy(climateOn = true) })
    "climate-off" -> Expectation({ it.climateOn == false }, { it.copy(climateOn = false) })
    "port" -> Expectation({ it.chargePortOpen == true }, { it.copy(chargePortOpen = true) })
    "port-off" -> Expectation({ it.chargePortOpen == false }, { it.copy(chargePortOpen = false) })
    "windows" -> Expectation({ it.windowsOpen == true }, { it.copy(windowsOpen = true) })
    "windows-off" -> Expectation({ it.windowsOpen == false }, { it.copy(windowsOpen = false) })
    "trunk" -> Expectation({ it.trunkOpen == true }, { it.copy(trunkOpen = true) })
    "trunk-off" -> Expectation({ it.trunkOpen == false }, { it.copy(trunkOpen = false) })
    "frunk" -> Expectation({ it.frunkOpen == true }, { it.copy(frunkOpen = true) })
    "sentry" -> Expectation({ it.sentryOn == true }, { it.copy(sentryOn = true) })
    "sentry-off" -> Expectation({ it.sentryOn == false }, { it.copy(sentryOn = false) })
    "charge" -> Expectation({ it.charging == true }, { it.copy(charging = true) })
    "charge-off" -> Expectation({ it.charging == false }, { it.copy(charging = false) })
    else -> when {
        code.startsWith("temp:") -> code.removePrefix("temp:").toFloatOrNull()?.let { want ->
            Expectation(
                { s -> s.setTempC != null && abs(s.setTempC - want) < 0.05f },
                { it.copy(setTempC = want) },
            )
        }
        code.startsWith("limit:") -> code.removePrefix("limit:").toIntOrNull()?.let { want ->
            // The old finish time was for the previous limit, so it is not shown until a new read.
            Expectation(
                { it.chargeLimitPct == want },
                { it.copy(chargeLimitPct = want, chargeDoneAtMs = null) },
            )
        }
        code.startsWith("amps:") -> code.removePrefix("amps:").toIntOrNull()?.let { want ->
            Expectation(
                { it.chargingAmps == want },
                { it.copy(chargingAmps = want) },
            )
        }
        code == "defrost" -> Expectation({ it.maxDefrostOn == true }, { it.copy(maxDefrostOn = true) })
        code == "defrost-off" -> Expectation({ it.maxDefrostOn == false }, { it.copy(maxDefrostOn = false) })
        code == "wheel" -> Expectation({ it.steeringWheelHeater == true }, { it.copy(steeringWheelHeater = true) })
        code == "wheel-off" -> Expectation({ it.steeringWheelHeater == false }, { it.copy(steeringWheelHeater = false) })
        code.startsWith("seat-l:") || code.startsWith("seat-r:") -> seatExpectation(code)
        code.startsWith("cool-l:") || code.startsWith("cool-r:") -> seatCoolerExpectation(code)
        code.startsWith("cop:") -> cabinOverheatFromCode(code.removePrefix("cop:"))?.let { want ->
            Expectation({ it.cabinOverheatProtection == want }, { it.copy(cabinOverheatProtection = want) })
        }
        code.startsWith("keeper:") -> climateKeeperFromCode(code.removePrefix("keeper:"))?.let { want ->
            Expectation({ it.climateKeeper == want }, { it.copy(climateKeeper = want) })
        }
        else -> null
    }
}

private fun seatCoolerExpectation(code: String): Expectation? {
    val left = code.startsWith("cool-l:")
    val level = code.substringAfter(':').toIntOrNull() ?: return null
    return Expectation(
        {
            val cooler = if (left) it.seatCoolerLeft else it.seatCoolerRight
            cooler == level
        },
        {
            if (left) it.copy(seatCoolerLeft = level, autoSeatClimateLeft = false)
            else it.copy(seatCoolerRight = level, autoSeatClimateRight = false)
        },
    )
}

private fun seatExpectation(code: String): Expectation? {
    val left = code.startsWith("seat-l:")
    val value = code.substringAfter(':')
    if (value == "auto") {
        return Expectation(
            { if (left) it.autoSeatClimateLeft == true else it.autoSeatClimateRight == true },
            {
                if (left) it.copy(autoSeatClimateLeft = true) else it.copy(autoSeatClimateRight = true)
            },
        )
    }
    if (value == "manual") {
        return Expectation(
            { if (left) it.autoSeatClimateLeft == false else it.autoSeatClimateRight == false },
            {
                if (left) it.copy(autoSeatClimateLeft = false) else it.copy(autoSeatClimateRight = false)
            },
        )
    }
    val level = value.toIntOrNull() ?: return null
    return Expectation(
        {
            val auto = if (left) it.autoSeatClimateLeft else it.autoSeatClimateRight
            val heater = if (left) it.seatHeaterLeft else it.seatHeaterRight
            auto != true && heater == level
        },
        {
            if (left) it.copy(seatHeaterLeft = level, autoSeatClimateLeft = false)
            else it.copy(seatHeaterRight = level, autoSeatClimateRight = false)
        },
    )
}
