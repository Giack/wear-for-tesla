package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.protocol.VehicleCommand

/** Front seat heat as the Climate card shows it: off, 1–3, or auto. */
enum class SeatHeatChoice {
    OFF, LOW, MED, HIGH, AUTO;

    val heaterLevel: Int?
        get() = when (this) {
            OFF -> 0
            LOW -> 1
            MED -> 2
            HIGH -> 3
            AUTO -> null
        }

    fun next(autoSupported: Boolean): SeatHeatChoice = when (this) {
        OFF -> LOW
        LOW -> MED
        MED -> HIGH
        HIGH -> if (autoSupported) AUTO else OFF
        AUTO -> OFF
    }
}

/** Heater control stays visible until a climate read says the car has none. */
fun Snapshot?.showSteeringWheelHeater(): Boolean = this?.steeringWheelHeaterSupported != false

/** Seat controls stay visible until a climate read says the car has none. */
fun Snapshot?.showSeatHeaters(): Boolean = this?.seatHeatersSupported != false

/** Auto is offered only when a climate read reported auto seat climate. */
fun Snapshot?.autoSeatSupported(): Boolean = this?.autoSeatClimateSupported == true

fun Snapshot?.seatChoice(left: Boolean): SeatHeatChoice {
    val auto = if (left) this?.autoSeatClimateLeft else this?.autoSeatClimateRight
    if (auto == true) return SeatHeatChoice.AUTO
    val level = if (left) this?.seatHeaterLeft else this?.seatHeaterRight
    return when (level) {
        1 -> SeatHeatChoice.LOW
        2 -> SeatHeatChoice.MED
        3 -> SeatHeatChoice.HIGH
        else -> SeatHeatChoice.OFF
    }
}

fun seatCommand(left: Boolean, choice: SeatHeatChoice): VehicleCommand =
    if (choice == SeatHeatChoice.AUTO) VehicleCommand.SetAutoSeatClimate(left, on = true)
    else VehicleCommand.SetSeatHeater(left, choice.heaterLevel ?: 0)

fun climateKeeperLabel(mode: ClimateKeeperMode): String = when (mode) {
    ClimateKeeperMode.OFF -> "off"
    ClimateKeeperMode.KEEP -> "keep"
    ClimateKeeperMode.DOG -> "dog"
    ClimateKeeperMode.CAMP -> "camp"
}

fun climateKeeperFromCode(code: String): ClimateKeeperMode? = when (code) {
    "off" -> ClimateKeeperMode.OFF
    "keep" -> ClimateKeeperMode.KEEP
    "dog" -> ClimateKeeperMode.DOG
    "camp" -> ClimateKeeperMode.CAMP
    else -> null
}
