package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.protocol.VehicleCommand

/** Which seasonal climate panel Home shows by default from temperature and active controls. */
enum class ClimateSeason { COLD, MILD, HOT }

object ClimateThresholds {
    const val COLD_MAX_C = 15.0f
    const val HOT_OUTSIDE_MIN_C = 22.0f
    const val HOT_INSIDE_MIN_C = 28.0f
}

/** True when any heating/defrost control is currently on, so the user can always turn it off. */
fun Snapshot?.hasActiveColdControls(): Boolean = this != null && (
    maxDefrostOn == true ||
        steeringWheelHeater == true ||
        (seatHeaterLeft ?: 0) > 0 ||
        (seatHeaterRight ?: 0) > 0
    )

/** True when any front seat fan is currently on, so the user can always turn it off. */
fun Snapshot?.hasActiveSeatCoolers(): Boolean = this != null && (
    (seatCoolerLeft ?: 0) > 0 || (seatCoolerRight ?: 0) > 0
    )

/**
 * Picks the climate controls that fit the current conditions:
 * active controls win first, then hot (outside >= 22°C or inside >= 28°C),
 * then cold (outside, or inside when outside is unknown, <= 15°C), else mild.
 */
fun Snapshot?.climateSeason(): ClimateSeason = when {
    hasActiveColdControls() -> ClimateSeason.COLD
    hasActiveSeatCoolers() -> ClimateSeason.HOT
    this == null -> ClimateSeason.MILD
    (outsideTempC != null && outsideTempC >= ClimateThresholds.HOT_OUTSIDE_MIN_C) ||
        (insideTempC != null && insideTempC >= ClimateThresholds.HOT_INSIDE_MIN_C) -> ClimateSeason.HOT
    (outsideTempC ?: insideTempC)?.let { it <= ClimateThresholds.COLD_MAX_C } == true -> ClimateSeason.COLD
    else -> ClimateSeason.MILD
}

/** Front seat ventilation as the Climate card shows it: off or 1–3. */
enum class SeatCoolChoice(val level: Int) {
    OFF(0), LOW(1), MED(2), HIGH(3);

    fun next(): SeatCoolChoice = when (this) {
        OFF -> LOW
        LOW -> MED
        MED -> HIGH
        HIGH -> OFF
    }
}

/** Ventilated seat controls appear only when a climate read reported front seat fans. */
fun Snapshot?.showSeatCoolers(): Boolean = this?.seatCoolersSupported == true

/** Cabin Overheat Protection stays available until a read says the car does not allow it. */
fun Snapshot?.showCabinOverheat(): Boolean = this?.cabinOverheatSupported != false

/** Modes shown for Cabin Overheat Protection, omitting fan-only when unsupported. */
fun Snapshot?.cabinOverheatModes(): List<CabinOverheatMode> =
    if (this?.cabinOverheatFanOnlySupported == false) listOf(CabinOverheatMode.OFF, CabinOverheatMode.ON)
    else listOf(CabinOverheatMode.OFF, CabinOverheatMode.FAN_ONLY, CabinOverheatMode.ON)

fun Snapshot?.seatCoolChoice(left: Boolean): SeatCoolChoice {
    val level = if (left) this?.seatCoolerLeft else this?.seatCoolerRight
    return when (level) {
        1 -> SeatCoolChoice.LOW
        2 -> SeatCoolChoice.MED
        3 -> SeatCoolChoice.HIGH
        else -> SeatCoolChoice.OFF
    }
}

fun cabinOverheatLabel(mode: CabinOverheatMode): String = when (mode) {
    CabinOverheatMode.OFF -> "off"
    CabinOverheatMode.FAN_ONLY -> "fan"
    CabinOverheatMode.ON -> "on"
}

fun cabinOverheatFromCode(code: String): CabinOverheatMode? = when (code) {
    "off" -> CabinOverheatMode.OFF
    "fan" -> CabinOverheatMode.FAN_ONLY
    "on" -> CabinOverheatMode.ON
    else -> null
}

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
