package dev.giack.teslawear.ble

import com.tesla.generated.carserver.common.Common
import com.tesla.generated.carserver.server.CarServer
import com.tesla.generated.carserver.vehicle.Vehicle
import com.tesla.generated.vcsec.Vcsec
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatusMappingTest {
    private val vcsec = Vcsec.VehicleStatus.newBuilder()
        .setVehicleLockState(Vcsec.VehicleLockState_E.VEHICLELOCKSTATE_LOCKED)
        .setVehicleSleepStatus(Vcsec.VehicleSleepStatus_E.VEHICLE_SLEEP_STATUS_ASLEEP)
        .setClosureStatuses(Vcsec.ClosureStatuses.newBuilder()
            .setRearTrunk(Vcsec.ClosureState_E.CLOSURESTATE_OPEN)
            .setFrontTrunk(Vcsec.ClosureState_E.CLOSURESTATE_OPEN)
            .setChargePort(Vcsec.ClosureState_E.CLOSURESTATE_CLOSED))
        .build()

    @Test fun vcsecStatusMapsLocksAndClosures() {
        val s = BleStatusMapper.fromVcsec(vcsec, nowMs = 9)
        assertEquals(true, s.locked)
        assertEquals(true, s.trunkOpen)
        assertEquals(true, s.frunkOpen)
        assertEquals(false, s.chargePortOpen)
        assertNull(s.batteryPct)
        assertEquals(9, s.updatedAtMs)
        assertEquals(Channel.BLE, s.channel)
        assertEquals(ConnectionStatus.BLUETOOTH, s.connection)
    }

    @Test fun unlockedStateMapsToFalse() {
        val unlocked = vcsec.toBuilder().setVehicleLockState(Vcsec.VehicleLockState_E.VEHICLELOCKSTATE_UNLOCKED).build()
        assertEquals(false, BleStatusMapper.fromVcsec(unlocked, 0).locked)
    }

    @Test fun asleepIsDetected() {
        assertEquals(true, BleStatusMapper.isAsleep(vcsec))
        assertEquals(true, BleStatusMapper.fromVcsec(vcsec, 0).asleep)
        // Reached over Bluetooth, so the link is Bluetooth even while the car reports sleep.
        assertEquals(ConnectionStatus.BLUETOOTH, BleStatusMapper.fromVcsec(vcsec, 0).connection)
    }

    @Test fun carServerDataMapsChargeAndClimate() {
        val data = Vehicle.VehicleData.newBuilder()
            .setChargeState(Vehicle.ChargeState.newBuilder()
                .setBatteryLevel(78).setBatteryRange(193.9f).setChargePortDoorOpen(true)
                .setChargingState(Vehicle.ChargeState.ChargingState.newBuilder().setCharging(Common.Void.getDefaultInstance())))
            .setClimateState(Vehicle.ClimateState.newBuilder()
                .setInsideTempCelsius(19.5f).setDriverTempSetting(21.5f).setIsClimateOn(true))
            .setClosuresState(Vehicle.ClosuresState.newBuilder()
                .setWindowOpenPassengerFront(true).setLocked(false).setDoorOpenTrunkFront(true))
            .build()
        val response = CarServer.Response.newBuilder().setVehicleData(data).build()
        val s = BleStatusMapper.fromCarServer(response, nowMs = 3)!!
        assertEquals(78, s.batteryPct)
        assertEquals(312, s.rangeKm)
        assertEquals(true, s.chargePortOpen)
        assertEquals(true, s.charging)
        assertEquals(true, s.climateOn)
        assertEquals(19.5f, s.insideTempC)
        assertEquals(21.5f, s.setTempC)
        assertEquals(true, s.windowsOpen)
        assertEquals(false, s.locked)
        assertEquals(true, s.frunkOpen)
        assertEquals(null, s.sentryOn)
        assertEquals(null, s.chargeLimitPct)
        assertEquals(null, s.chargeDoneAtMs)
    }

    @Test fun chargeLimitAndFinishMapWhileCharging() {
        fun charge(charging: Boolean, build: Vehicle.ChargeState.Builder.() -> Unit): CarServer.Response {
            val state = Vehicle.ChargeState.ChargingState.newBuilder().apply {
                if (charging) setCharging(Common.Void.getDefaultInstance()) else setStopped(Common.Void.getDefaultInstance())
            }
            val c = Vehicle.ChargeState.newBuilder().setChargingState(state).apply(build)
            return CarServer.Response.newBuilder().setVehicleData(Vehicle.VehicleData.newBuilder().setChargeState(c)).build()
        }
        val toLimit = BleStatusMapper.fromCarServer(charge(true) { setChargeLimitSoc(80).setMinutesToChargeLimit(45).setMinutesToFullCharge(90) }, nowMs = 1_000)!!
        assertEquals(80, toLimit.chargeLimitPct)
        assertEquals(1_000 + 45 * 60_000L, toLimit.chargeDoneAtMs)
        // Older firmware only reports minutes to full charge.
        val fullOnly = BleStatusMapper.fromCarServer(charge(true) { setMinutesToFullCharge(90) }, nowMs = 1_000)!!
        assertEquals(1_000 + 90 * 60_000L, fullOnly.chargeDoneAtMs)
        val stopped = BleStatusMapper.fromCarServer(charge(false) { setChargeLimitSoc(80).setMinutesToChargeLimit(45) }, nowMs = 1_000)!!
        assertEquals(80, stopped.chargeLimitPct)
        assertEquals(null, stopped.chargeDoneAtMs)
    }

    @Test fun chargingCurrentPrefersTheRequestOverTheDraw() {
        fun charge(build: Vehicle.ChargeState.Builder.() -> Unit): CarServer.Response {
            val c = Vehicle.ChargeState.newBuilder().apply(build)
            return CarServer.Response.newBuilder().setVehicleData(Vehicle.VehicleData.newBuilder().setChargeState(c)).build()
        }
        val request = BleStatusMapper.fromCarServer(
            charge { setChargeCurrentRequest(16).setChargeCurrentRequestMax(32).setChargingAmps(15) },
            nowMs = 0,
        )!!
        assertEquals(16, request.chargingAmps)
        assertEquals(32, request.chargingAmpsMax)
        val drawOnly = BleStatusMapper.fromCarServer(charge { setChargingAmps(12) }, nowMs = 0)!!
        assertEquals(12, drawOnly.chargingAmps)
        assertEquals(null, drawOnly.chargingAmpsMax)
    }

    @Test fun sentryStateMapsFromClosures() {
        fun state(build: Vehicle.ClosuresState.SentryModeState.Builder.() -> Unit) =
            Vehicle.ClosuresState.newBuilder().setSentryModeState(Vehicle.ClosuresState.SentryModeState.newBuilder().apply(build)).build()
        val on = CarServer.Response.newBuilder().setVehicleData(
            Vehicle.VehicleData.newBuilder().setClosuresState(state { setArmed(Common.Void.getDefaultInstance()) }),
        ).build()
        val off = CarServer.Response.newBuilder().setVehicleData(
            Vehicle.VehicleData.newBuilder().setClosuresState(state { setOff(Common.Void.getDefaultInstance()) }),
        ).build()
        assertEquals(true, BleStatusMapper.fromCarServer(on, 0)!!.sentryOn)
        assertEquals(false, BleStatusMapper.fromCarServer(off, 0)!!.sentryOn)
    }

    @Test fun carServerWithoutDataIsNull() = assertNull(BleStatusMapper.fromCarServer(CarServer.Response.getDefaultInstance(), 0))

    @Test fun winterClimateMapsFromClimateState() {
        val climate = Vehicle.ClimateState.newBuilder()
            .setIsClimateOn(true)
            .setDefrostMode(Vehicle.ClimateState.DefrostMode.newBuilder().setMax(Common.Void.getDefaultInstance()))
            .setSteeringWheelHeater(true)
            .setSeatHeaterLeft(2)
            .setSeatHeaterRight(0)
            .setAutoSeatClimateLeft(false)
            .setAutoSeatClimateRight(true)
            .setClimateKeeperMode(Vehicle.ClimateState.ClimateKeeperMode.newBuilder().setDog(Common.Void.getDefaultInstance()))
            .build()
        val response = CarServer.Response.newBuilder()
            .setVehicleData(Vehicle.VehicleData.newBuilder().setClimateState(climate))
            .build()
        val s = BleStatusMapper.fromCarServer(response, nowMs = 0)!!
        assertEquals(true, s.maxDefrostOn)
        assertEquals(true, s.steeringWheelHeater)
        assertEquals(true, s.steeringWheelHeaterSupported)
        assertEquals(2, s.seatHeaterLeft)
        assertEquals(0, s.seatHeaterRight)
        assertEquals(true, s.autoSeatClimateRight)
        assertEquals(true, s.seatHeatersSupported)
        assertEquals(true, s.autoSeatClimateSupported)
        assertEquals(dev.giack.teslawear.protocol.ClimateKeeperMode.DOG, s.climateKeeper)
    }

    @Test fun climateWithoutWheelOrSeatsMarksThemUnsupported() {
        val climate = Vehicle.ClimateState.newBuilder().setIsClimateOn(false).setInsideTempCelsius(18f).build()
        val response = CarServer.Response.newBuilder()
            .setVehicleData(Vehicle.VehicleData.newBuilder().setClimateState(climate))
            .build()
        val s = BleStatusMapper.fromCarServer(response, nowMs = 0)!!
        assertEquals(false, s.steeringWheelHeaterSupported)
        assertEquals(false, s.seatHeatersSupported)
        assertEquals(null, s.steeringWheelHeater)
    }

    @Test fun aChargeOnlyReadLeavesWinterSupportUnknown() {
        val response = CarServer.Response.newBuilder()
            .setVehicleData(Vehicle.VehicleData.newBuilder().setChargeState(Vehicle.ChargeState.newBuilder().setBatteryLevel(50)))
            .build()
        val s = BleStatusMapper.fromCarServer(response, nowMs = 0)!!
        assertEquals(null, s.steeringWheelHeaterSupported)
        assertEquals(null, s.seatHeatersSupported)
        assertEquals(null, s.maxDefrostOn)
    }

    @Test fun campKeeperMapsFromParty() {
        val climate = Vehicle.ClimateState.newBuilder()
            .setClimateKeeperMode(Vehicle.ClimateState.ClimateKeeperMode.newBuilder().setParty(Common.Void.getDefaultInstance()))
            .build()
        val response = CarServer.Response.newBuilder()
            .setVehicleData(Vehicle.VehicleData.newBuilder().setClimateState(climate))
            .build()
        assertEquals(
            dev.giack.teslawear.protocol.ClimateKeeperMode.CAMP,
            BleStatusMapper.fromCarServer(response, 0)!!.climateKeeper,
        )
    }

    @Test fun summerClimateAndOutsideTempMapFromClimateState() {
        val climate = Vehicle.ClimateState.newBuilder()
            .setOutsideTempCelsius(27.5f)
            .setSeatFanFrontLeft(2)
            .setSeatFanFrontRight(0)
            .setAllowCabinOverheatProtection(true)
            .setSupportsFanOnlyCabinOverheatProtection(true)
            .setCabinOverheatProtection(Vehicle.ClimateState.CabinOverheatProtection_E.CabinOverheatProtectionFanOnly)
            .build()
        val response = CarServer.Response.newBuilder()
            .setVehicleData(Vehicle.VehicleData.newBuilder().setClimateState(climate))
            .build()
        val s = BleStatusMapper.fromCarServer(response, 0)!!
        assertEquals(27.5f, s.outsideTempC)
        assertEquals(2, s.seatCoolerLeft)
        assertEquals(0, s.seatCoolerRight)
        assertEquals(true, s.seatCoolersSupported)
        assertEquals(dev.giack.teslawear.protocol.CabinOverheatMode.FAN_ONLY, s.cabinOverheatProtection)
        assertEquals(true, s.cabinOverheatSupported)
        assertEquals(true, s.cabinOverheatFanOnlySupported)
    }
}
