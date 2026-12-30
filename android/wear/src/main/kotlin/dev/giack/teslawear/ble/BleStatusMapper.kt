package dev.giack.teslawear.ble

import com.tesla.generated.carserver.server.CarServer
import com.tesla.generated.carserver.vehicle.Vehicle
import com.tesla.generated.vcsec.Vcsec
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.chargeDoneAt
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import kotlin.math.roundToInt

/** Maps BLE status replies to snapshots (fields not reported stay null). */
object BleStatusMapper {
    private const val KM_PER_MILE = 1.609344

    fun fromVcsec(status: Vcsec.VehicleStatus, nowMs: Long): Snapshot {
        val closures = status.closureStatuses
        fun open(state: Vcsec.ClosureState_E) = when (state) {
            Vcsec.ClosureState_E.CLOSURESTATE_CLOSED -> false
            Vcsec.ClosureState_E.CLOSURESTATE_UNKNOWN -> null
            else -> true
        }
        return Snapshot(
            locked = when (status.vehicleLockState) {
                Vcsec.VehicleLockState_E.VEHICLELOCKSTATE_LOCKED, Vcsec.VehicleLockState_E.VEHICLELOCKSTATE_INTERNAL_LOCKED -> true
                Vcsec.VehicleLockState_E.VEHICLELOCKSTATE_UNLOCKED, Vcsec.VehicleLockState_E.VEHICLELOCKSTATE_SELECTIVE_UNLOCKED -> false
                else -> null
            },
            trunkOpen = if (status.hasClosureStatuses()) open(closures.rearTrunk) else null,
            frunkOpen = if (status.hasClosureStatuses()) open(closures.frontTrunk) else null,
            chargePortOpen = if (status.hasClosureStatuses()) open(closures.chargePort) else null,
            asleep = isAsleep(status),
            updatedAtMs = nowMs,
            channel = Channel.BLE,
            connection = ConnectionStatus.BLUETOOTH,
        )
    }

    fun isAsleep(status: Vcsec.VehicleStatus): Boolean =
        status.vehicleSleepStatus == Vcsec.VehicleSleepStatus_E.VEHICLE_SLEEP_STATUS_ASLEEP

    fun fromCarServer(response: CarServer.Response, nowMs: Long): Snapshot? {
        if (!response.hasVehicleData()) return null
        val data = response.vehicleData
        val charge = data.chargeState
        val climate = data.climateState
        val climatePresent = data.hasClimateState()
        val closures = data.closuresState
        val windows = listOf(
            closures.hasWindowOpenDriverFront() to closures.windowOpenDriverFront,
            closures.hasWindowOpenPassengerFront() to closures.windowOpenPassengerFront,
            closures.hasWindowOpenDriverRear() to closures.windowOpenDriverRear,
            closures.hasWindowOpenPassengerRear() to closures.windowOpenPassengerRear,
        ).filter { it.first }.map { it.second }
        return Snapshot(
            batteryPct = if (charge.hasBatteryLevel()) charge.batteryLevel else null,
            rangeKm = if (charge.hasBatteryRange()) (charge.batteryRange * KM_PER_MILE).roundToInt() else null,
            locked = if (closures.hasLocked()) closures.locked else null,
            climateOn = if (climate.hasIsClimateOn()) climate.isClimateOn else null,
            insideTempC = if (climate.hasInsideTempCelsius()) climate.insideTempCelsius else null,
            outsideTempC = if (climate.hasOutsideTempCelsius()) climate.outsideTempCelsius else null,
            setTempC = if (climate.hasDriverTempSetting()) climate.driverTempSetting else null,
            maxDefrostOn = if (climatePresent) maxDefrostOn(climate) else null,
            steeringWheelHeater = if (climate.hasSteeringWheelHeater()) climate.steeringWheelHeater else null,
            steeringWheelHeaterSupported = when {
                !climatePresent -> null
                climate.hasSteeringWheelHeater() -> true
                else -> false
            },
            seatHeaterLeft = if (climate.hasSeatHeaterLeft()) climate.seatHeaterLeft else null,
            seatHeaterRight = if (climate.hasSeatHeaterRight()) climate.seatHeaterRight else null,
            autoSeatClimateLeft = if (climate.hasAutoSeatClimateLeft()) climate.autoSeatClimateLeft else null,
            autoSeatClimateRight = if (climate.hasAutoSeatClimateRight()) climate.autoSeatClimateRight else null,
            seatHeatersSupported = when {
                !climatePresent -> null
                climate.hasSeatHeaterLeft() || climate.hasSeatHeaterRight() -> true
                else -> false
            },
            autoSeatClimateSupported = when {
                !climatePresent -> null
                climate.hasAutoSeatClimateLeft() || climate.hasAutoSeatClimateRight() -> true
                else -> false
            },
            seatCoolerLeft = if (climate.hasSeatFanFrontLeft()) climate.seatFanFrontLeft else null,
            seatCoolerRight = if (climate.hasSeatFanFrontRight()) climate.seatFanFrontRight else null,
            seatCoolersSupported = when {
                !climatePresent -> null
                climate.hasSeatFanFrontLeft() || climate.hasSeatFanFrontRight() -> true
                else -> false
            },
            cabinOverheatProtection = if (climatePresent) cabinOverheat(climate) else null,
            cabinOverheatSupported = when {
                !climatePresent -> null
                climate.hasAllowCabinOverheatProtection() -> climate.allowCabinOverheatProtection
                climate.hasCabinOverheatProtection() -> true
                else -> null
            },
            cabinOverheatFanOnlySupported = when {
                !climatePresent -> null
                climate.hasSupportsFanOnlyCabinOverheatProtection() -> climate.supportsFanOnlyCabinOverheatProtection
                else -> null
            },
            climateKeeper = if (climatePresent) climateKeeper(climate) else null,
            chargePortOpen = if (charge.hasChargePortDoorOpen()) charge.chargePortDoorOpen else null,
            charging = if (charge.hasChargingState()) charge.chargingState.hasCharging() else null,
            chargeLimitPct = if (charge.hasChargeLimitSoc()) charge.chargeLimitSoc else null,
            chargeDoneAtMs = if (charge.hasChargingState() && charge.chargingState.hasCharging()) {
                chargeDoneAt(minutesToLimit(charge), nowMs)
            } else {
                null
            },
            // The request is the setting the user changes. charging_amps is only what the car is drawing.
            chargingAmps = when {
                charge.hasChargeCurrentRequest() -> charge.chargeCurrentRequest
                charge.hasChargingAmps() -> charge.chargingAmps
                else -> null
            },
            chargingAmpsMax = if (charge.hasChargeCurrentRequestMax()) charge.chargeCurrentRequestMax else null,
            sentryOn = sentryOn(closures),
            windowsOpen = if (windows.isEmpty()) null else windows.any { it },
            trunkOpen = if (closures.hasDoorOpenTrunkRear()) closures.doorOpenTrunkRear else null,
            frunkOpen = if (closures.hasDoorOpenTrunkFront()) closures.doorOpenTrunkFront else null,
            updatedAtMs = nowMs,
            channel = Channel.BLE,
            connection = ConnectionStatus.BLUETOOTH,
        )
    }

    /** Minutes to the charge limit; older firmware only fills the full-charge field. */
    private fun minutesToLimit(charge: Vehicle.ChargeState): Int? = when {
        charge.hasMinutesToChargeLimit() -> charge.minutesToChargeLimit
        charge.hasMinutesToFullCharge() -> charge.minutesToFullCharge
        else -> null
    }

    /** Max Defrost is the car's max defrost mode; older firmware only reports the front defroster. */
    private fun maxDefrostOn(climate: Vehicle.ClimateState): Boolean? {
        if (climate.hasDefrostMode()) {
            return when (climate.defrostMode.typeCase) {
                Vehicle.ClimateState.DefrostMode.TypeCase.MAX -> true
                Vehicle.ClimateState.DefrostMode.TypeCase.OFF,
                Vehicle.ClimateState.DefrostMode.TypeCase.NORMAL,
                -> false
                Vehicle.ClimateState.DefrostMode.TypeCase.TYPE_NOT_SET, null ->
                    if (climate.hasIsFrontDefrosterOn()) climate.isFrontDefrosterOn else null
            }
        }
        return if (climate.hasIsFrontDefrosterOn()) climate.isFrontDefrosterOn else null
    }

    private fun cabinOverheat(climate: Vehicle.ClimateState): CabinOverheatMode? {
        if (!climate.hasCabinOverheatProtection()) return null
        return when (climate.cabinOverheatProtection) {
            Vehicle.ClimateState.CabinOverheatProtection_E.CabinOverheatProtectionOff -> CabinOverheatMode.OFF
            Vehicle.ClimateState.CabinOverheatProtection_E.CabinOverheatProtectionFanOnly -> CabinOverheatMode.FAN_ONLY
            Vehicle.ClimateState.CabinOverheatProtection_E.CabinOverheatProtectionOn -> CabinOverheatMode.ON
            else -> null
        }
    }

    /** Camp is Party in the car's climate keeper oneof. */
    private fun climateKeeper(climate: Vehicle.ClimateState): ClimateKeeperMode? {
        if (!climate.hasClimateKeeperMode()) return null
        return when (climate.climateKeeperMode.typeCase) {
            Vehicle.ClimateState.ClimateKeeperMode.TypeCase.OFF -> ClimateKeeperMode.OFF
            Vehicle.ClimateState.ClimateKeeperMode.TypeCase.ON -> ClimateKeeperMode.KEEP
            Vehicle.ClimateState.ClimateKeeperMode.TypeCase.DOG -> ClimateKeeperMode.DOG
            Vehicle.ClimateState.ClimateKeeperMode.TypeCase.PARTY -> ClimateKeeperMode.CAMP
            Vehicle.ClimateState.ClimateKeeperMode.TypeCase.UNKNOWN,
            Vehicle.ClimateState.ClimateKeeperMode.TypeCase.TYPE_NOT_SET,
            null,
            -> null
        }
    }

    /** Off is sentry disabled. Armed, idle, aware, panic and quiet all mean it is on. */
    private fun sentryOn(closures: Vehicle.ClosuresState): Boolean? {
        if (!closures.hasSentryModeState()) return null
        return when (closures.sentryModeState.typeCase) {
            Vehicle.ClosuresState.SentryModeState.TypeCase.OFF -> false
            Vehicle.ClosuresState.SentryModeState.TypeCase.TYPE_NOT_SET -> null
            else -> true
        }
    }
}
