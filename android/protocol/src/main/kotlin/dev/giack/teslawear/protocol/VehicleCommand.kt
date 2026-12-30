package dev.giack.teslawear.protocol

import com.tesla.generated.carserver.common.Common
import com.tesla.generated.carserver.server.CarServer
import com.tesla.generated.vcsec.Vcsec

/**
 * Role of the key that signs Bluetooth commands. The watch enrolls its BLE key as [DRIVER].
 * A Fleet Manager key cannot send commands over Bluetooth at all (it is only used through the Fleet API).
 */
enum class BleKeyRole { DRIVER, OWNER }

/** Commands the app can send; payloads mirror vehicle-command's pkg/vehicle implementations. */
sealed interface VehicleCommand {
    val domain: Domain
    fun payload(): ByteArray

    /**
     * Whether [role] may authorize this command over Bluetooth.
     * A driver key can run the commands a phone key can (locks, climate, sentry, charging, and the rest).
     * Remote door unlatch is refused for that role (`MESSAGEFAULT_ERROR_INSUFFICIENT_PRIVILEGES`);
     * an owner key can send it over Bluetooth, and Fleet mode sends it with the cloud key.
     */
    fun authorizedFor(role: BleKeyRole): Boolean = when (this) {
        UnlatchDriverDoor -> role == BleKeyRole.OWNER
        else -> true
    }

    sealed class Rke(private val action: Vcsec.RKEAction_E) : VehicleCommand {
        override val domain get() = Domain.VCSEC
        override fun payload(): ByteArray = Vcsec.UnsignedMessage.newBuilder().setRKEAction(action).build().toByteArray()
    }

    sealed class Closure(private val build: Vcsec.ClosureMoveRequest.Builder.() -> Unit) : VehicleCommand {
        override val domain get() = Domain.VCSEC
        override fun payload(): ByteArray = Vcsec.UnsignedMessage.newBuilder()
            .setClosureMoveRequest(Vcsec.ClosureMoveRequest.newBuilder().apply(build))
            .build().toByteArray()
    }

    sealed class Infotainment : VehicleCommand {
        override val domain get() = Domain.INFOTAINMENT
        protected abstract fun action(builder: CarServer.VehicleAction.Builder)
        override fun payload(): ByteArray = CarServer.Action.newBuilder()
            .setVehicleAction(CarServer.VehicleAction.newBuilder().also(::action))
            .build().toByteArray()
    }

    data object Lock : Rke(Vcsec.RKEAction_E.RKE_ACTION_LOCK)
    data object Unlock : Rke(Vcsec.RKEAction_E.RKE_ACTION_UNLOCK)
    /** BLE-only: wakes infotainment so it can take commands (Fleet API uses wake_up instead). */
    data object WakeVehicle : Rke(Vcsec.RKEAction_E.RKE_ACTION_WAKE_VEHICLE)
    data object OpenFrunk : Closure({ frontTrunk = Vcsec.ClosureMoveType_E.CLOSURE_MOVE_TYPE_MOVE })
    data object OpenTrunk : Closure({ rearTrunk = Vcsec.ClosureMoveType_E.CLOSURE_MOVE_TYPE_MOVE })
    data object CloseTrunk : Closure({ rearTrunk = Vcsec.ClosureMoveType_E.CLOSURE_MOVE_TYPE_CLOSE })

    data object ClimateOn : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setHvacAutoAction(CarServer.HvacAutoAction.newBuilder().setPowerOn(true))
        }
    }

    data object ClimateOff : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setHvacAutoAction(CarServer.HvacAutoAction.newBuilder().setPowerOn(false))
        }
    }

    /** Max Defrost (preconditioning max). The same payload is what Bluetooth and Fleet `signed_command` carry. */
    data class MaxDefrost(val on: Boolean) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setHvacSetPreconditioningMaxAction(
                CarServer.HvacSetPreconditioningMaxAction.newBuilder().setOn(on),
            )
        }
    }

    /** Heated steering wheel on or off. */
    data class SteeringWheelHeater(val on: Boolean) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setHvacSteeringWheelHeaterAction(
                CarServer.HvacSteeringWheelHeaterAction.newBuilder().setPowerOn(on),
            )
        }
    }

    /**
     * Front seat heater level. [level] is 0 (off) through 3 (high).
     * Left is the driver seat on a left-hand-drive car, matching the car's `seat_heater_left`.
     */
    data class SetSeatHeater(val left: Boolean, val level: Int) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            val heat = CarServer.HvacSeatHeaterActions.HvacSeatHeaterAction.newBuilder()
            when (level.coerceIn(0, 3)) {
                0 -> heat.setSEATHEATEROFF(Common.Void.getDefaultInstance())
                1 -> heat.setSEATHEATERLOW(Common.Void.getDefaultInstance())
                2 -> heat.setSEATHEATERMED(Common.Void.getDefaultInstance())
                else -> heat.setSEATHEATERHIGH(Common.Void.getDefaultInstance())
            }
            if (left) heat.setCARSEATFRONTLEFT(Common.Void.getDefaultInstance())
            else heat.setCARSEATFRONTRIGHT(Common.Void.getDefaultInstance())
            builder.setHvacSeatHeaterActions(
                CarServer.HvacSeatHeaterActions.newBuilder().addHvacSeatHeaterAction(heat),
            )
        }
    }

    /** Auto seat climate for one front seat. */
    data class SetAutoSeatClimate(val left: Boolean, val on: Boolean) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setAutoSeatClimateAction(
                CarServer.AutoSeatClimateAction.newBuilder().addCarseat(
                    CarServer.AutoSeatClimateAction.CarSeat.newBuilder()
                        .setOn(on)
                        .setSeatPosition(
                            if (left) CarServer.AutoSeatClimateAction.AutoSeatPosition_E.AutoSeatPosition_FrontLeft
                            else CarServer.AutoSeatClimateAction.AutoSeatPosition_E.AutoSeatPosition_FrontRight,
                        ),
                ),
            )
        }
    }

    /**
     * Front seat ventilation level. [level] is 0 (off) through 3 (high).
     * Left is the driver seat on a left-hand-drive car, matching `seat_fan_front_left`.
     */
    data class SetSeatCooler(val left: Boolean, val level: Int) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            val coolerLevel = when (level.coerceIn(0, 3)) {
                0 -> CarServer.HvacSeatCoolerActions.HvacSeatCoolerLevel_E.HvacSeatCoolerLevel_Off
                1 -> CarServer.HvacSeatCoolerActions.HvacSeatCoolerLevel_E.HvacSeatCoolerLevel_Low
                2 -> CarServer.HvacSeatCoolerActions.HvacSeatCoolerLevel_E.HvacSeatCoolerLevel_Med
                else -> CarServer.HvacSeatCoolerActions.HvacSeatCoolerLevel_E.HvacSeatCoolerLevel_High
            }
            val position = if (left) {
                CarServer.HvacSeatCoolerActions.HvacSeatCoolerPosition_E.HvacSeatCoolerPosition_FrontLeft
            } else {
                CarServer.HvacSeatCoolerActions.HvacSeatCoolerPosition_E.HvacSeatCoolerPosition_FrontRight
            }
            builder.setHvacSeatCoolerActions(
                CarServer.HvacSeatCoolerActions.newBuilder().addHvacSeatCoolerAction(
                    CarServer.HvacSeatCoolerActions.HvacSeatCoolerAction.newBuilder()
                        .setSeatCoolerLevel(coolerLevel)
                        .setSeatPosition(position),
                ),
            )
        }
    }

    /** Cabin Overheat Protection: Off, Fan only, or On (A/C). */
    data class SetCabinOverheatProtection(val mode: CabinOverheatMode) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setSetCabinOverheatProtectionAction(
                CarServer.SetCabinOverheatProtectionAction.newBuilder()
                    .setOn(mode.on)
                    .setFanOnly(mode.fanOnly),
            )
        }
    }

    /** Climate Keeper: Off, Keep, Dog, or Camp. Modes are mutually exclusive on the car. */
    data class SetClimateKeeper(val mode: ClimateKeeperMode) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setHvacClimateKeeperAction(
                CarServer.HvacClimateKeeperAction.newBuilder().setClimateKeeperAction(mode.proto),
            )
        }
    }

    data class SetTemp(val celsius: Float) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setHvacTemperatureAdjustmentAction(
                CarServer.HvacTemperatureAdjustmentAction.newBuilder()
                    .setDriverTempCelsius(celsius)
                    .setPassengerTempCelsius(celsius)
                    .setLevel(CarServer.HvacTemperatureAdjustmentAction.Temperature.newBuilder()
                        .setTEMPMAX(Common.Void.getDefaultInstance())),
            )
        }
    }

    data object ChargePortOpen : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setChargePortDoorOpen(CarServer.ChargePortDoorOpen.getDefaultInstance())
        }
    }

    data object ChargePortClose : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setChargePortDoorClose(CarServer.ChargePortDoorClose.getDefaultInstance())
        }
    }

    data object VentWindows : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setVehicleControlWindowAction(
                CarServer.VehicleControlWindowAction.newBuilder().setVent(Common.Void.getDefaultInstance()),
            )
        }
    }

    data object CloseWindows : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setVehicleControlWindowAction(
                CarServer.VehicleControlWindowAction.newBuilder().setClose(Common.Void.getDefaultInstance()),
            )
        }
    }

    data object FlashLights : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setVehicleControlFlashLightsAction(CarServer.VehicleControlFlashLightsAction.getDefaultInstance())
        }
    }

    data object Honk : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setVehicleControlHonkHornAction(CarServer.VehicleControlHonkHornAction.getDefaultInstance())
        }
    }

    data object SentryOn : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setVehicleControlSetSentryModeAction(
                CarServer.VehicleControlSetSentryModeAction.newBuilder().setOn(true),
            )
        }
    }

    data object SentryOff : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setVehicleControlSetSentryModeAction(
                CarServer.VehicleControlSetSentryModeAction.newBuilder().setOn(false),
            )
        }
    }

    data object ChargeStart : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setChargingStartStopAction(
                CarServer.ChargingStartStopAction.newBuilder().setStart(Common.Void.getDefaultInstance()),
            )
        }
    }

    data object ChargeStop : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setChargingStartStopAction(
                CarServer.ChargingStartStopAction.newBuilder().setStop(Common.Void.getDefaultInstance()),
            )
        }
    }

    /**
     * Charge limit in percent. Callers pass a value the car accepts (50–100).
     * The same payload is what Bluetooth and the Fleet API `signed_command` both carry.
     */
    data class SetChargeLimit(val percent: Int) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setChargingSetLimitAction(
                CarServer.ChargingSetLimitAction.newBuilder().setPercent(percent),
            )
        }
    }

    /**
     * Requested charging current in amps. Callers pass a value inside the safe range.
     * The same payload is what Bluetooth and the Fleet API `signed_command` both carry.
     */
    data class SetChargingAmps(val amps: Int) : Infotainment() {
        override fun action(builder: CarServer.VehicleAction.Builder) {
            builder.setSetChargingAmpsAction(
                CarServer.SetChargingAmpsAction.newBuilder().setChargingAmps(amps),
            )
        }
    }

    /** VCSEC closure move on the front driver door. A driver-role BLE key cannot authorize it. */
    data object UnlatchDriverDoor : Closure({ frontDriverDoor = Vcsec.ClosureMoveType_E.CLOSURE_MOVE_TYPE_OPEN })
}

/** Cabin Overheat Protection modes carried by `SetCabinOverheatProtectionAction`. */
enum class CabinOverheatMode(val on: Boolean, val fanOnly: Boolean) {
    OFF(on = false, fanOnly = false),
    FAN_ONLY(on = true, fanOnly = true),
    ON(on = true, fanOnly = false),
}

/** Climate Keeper modes the car accepts. Keep is the proto's `On`; Camp is sent as Camp. */
enum class ClimateKeeperMode(internal val proto: CarServer.HvacClimateKeeperAction.ClimateKeeperAction_E) {
    OFF(CarServer.HvacClimateKeeperAction.ClimateKeeperAction_E.ClimateKeeperAction_Off),
    KEEP(CarServer.HvacClimateKeeperAction.ClimateKeeperAction_E.ClimateKeeperAction_On),
    DOG(CarServer.HvacClimateKeeperAction.ClimateKeeperAction_E.ClimateKeeperAction_Dog),
    CAMP(CarServer.HvacClimateKeeperAction.ClimateKeeperAction_E.ClimateKeeperAction_Camp),
}

/** The car refused the command because of the key's role (`MESSAGEFAULT_ERROR_INSUFFICIENT_PRIVILEGES`). */
fun CommandResult.deniedForRole(): Boolean =
    this is CommandResult.Failed && "INSUFFICIENT_PRIVILEGES" in reason

/** Read requests used for status refreshes. */
object VehicleReads {
    /** Unsigned VCSEC status request; answered even while infotainment sleeps. */
    fun vcsecStatusRequest(): ByteArray = Vcsec.UnsignedMessage.newBuilder()
        .setInformationRequest(Vcsec.InformationRequest.newBuilder()
            .setInformationRequestType(Vcsec.InformationRequestType.INFORMATION_REQUEST_TYPE_GET_STATUS))
        .build().toByteArray()

    /**
     * One infotainment read per category: over BLE the car refuses a combined reply as too long
     * (MESSAGEFAULT_ERROR_RESPONSE_MTU_EXCEEDED), as the official tool's one-category reads suggest.
     */
    fun carServerDataRequests(): List<ByteArray> = listOf<CarServer.GetVehicleData.Builder.() -> Unit>(
        { setGetChargeState(CarServer.GetChargeState.getDefaultInstance()) },
        { setGetClimateState(CarServer.GetClimateState.getDefaultInstance()) },
        { setGetClosuresState(CarServer.GetClosuresState.getDefaultInstance()) },
    ).map { category ->
        CarServer.Action.newBuilder()
            .setVehicleAction(CarServer.VehicleAction.newBuilder().setGetVehicleData(CarServer.GetVehicleData.newBuilder().apply(category)))
            .build().toByteArray()
    }
}
