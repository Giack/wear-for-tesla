package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.protocol.VehicleCommand
import kotlin.test.Test
import kotlin.test.assertEquals

class SnapshotAfterCommandTest {
    private val base = Snapshot(locked = true, climateOn = false, chargePortOpen = false, windowsOpen = false, trunkOpen = false,
        batteryPct = 78, updatedAtMs = 1, channel = Channel.CLOUD)

    @Test fun commandsUpdateExpectedFields() {
        assertEquals(false, base.afterCommand(VehicleCommand.Unlock, 5, Channel.BLE).locked)
        assertEquals(true, base.afterCommand(VehicleCommand.ClimateOn, 5, Channel.BLE).climateOn)
        assertEquals(true, base.afterCommand(VehicleCommand.ChargePortOpen, 5, Channel.BLE).chargePortOpen)
        assertEquals(true, base.afterCommand(VehicleCommand.VentWindows, 5, Channel.BLE).windowsOpen)
        assertEquals(true, base.afterCommand(VehicleCommand.OpenTrunk, 5, Channel.BLE).trunkOpen)
        assertEquals(true, base.afterCommand(VehicleCommand.OpenFrunk, 5, Channel.BLE).frunkOpen)
        assertEquals(21.5f, base.afterCommand(VehicleCommand.SetTemp(21.5f), 5, Channel.BLE).setTempC)
        assertEquals(true, base.afterCommand(VehicleCommand.SentryOn, 5, Channel.BLE).sentryOn)
        assertEquals(false, base.copy(sentryOn = true).afterCommand(VehicleCommand.SentryOff, 5, Channel.BLE).sentryOn)
        assertEquals(true, base.afterCommand(VehicleCommand.ChargeStart, 5, Channel.BLE).charging)
        assertEquals(false, base.copy(charging = true).afterCommand(VehicleCommand.ChargeStop, 5, Channel.BLE).charging)
        val limited = base.copy(chargeLimitPct = 50, chargeDoneAtMs = 9_000, chargingAmps = 32)
            .afterCommand(VehicleCommand.SetChargeLimit(90), 5, Channel.BLE)
        assertEquals(90, limited.chargeLimitPct)
        assertEquals(null, limited.chargeDoneAtMs)
        assertEquals("limit:90", limited.pendingCommand)
        val amps = base.afterCommand(VehicleCommand.SetChargingAmps(10), 5, Channel.BLE)
        assertEquals(10, amps.chargingAmps)
        assertEquals("amps:10", amps.pendingCommand)
        assertEquals(true, base.afterCommand(VehicleCommand.MaxDefrost(true), 5, Channel.BLE).maxDefrostOn)
        assertEquals(true, base.afterCommand(VehicleCommand.SteeringWheelHeater(true), 5, Channel.BLE).steeringWheelHeater)
        val seat = base.afterCommand(VehicleCommand.SetSeatHeater(left = true, level = 3), 5, Channel.BLE)
        assertEquals(3, seat.seatHeaterLeft)
        assertEquals(false, seat.autoSeatClimateLeft)
        val auto = base.afterCommand(VehicleCommand.SetAutoSeatClimate(left = false, on = true), 5, Channel.BLE)
        assertEquals(true, auto.autoSeatClimateRight)
        assertEquals(
            ClimateKeeperMode.CAMP,
            base.afterCommand(VehicleCommand.SetClimateKeeper(ClimateKeeperMode.CAMP), 5, Channel.BLE).climateKeeper,
        )
        val cooler = base.copy(autoSeatClimateLeft = true)
            .afterCommand(VehicleCommand.SetSeatCooler(left = true, level = 2), 5, Channel.BLE)
        assertEquals(2, cooler.seatCoolerLeft)
        assertEquals(false, cooler.autoSeatClimateLeft)
        assertEquals("cool-l:2", cooler.pendingCommand)
        val cop = base.afterCommand(VehicleCommand.SetCabinOverheatProtection(CabinOverheatMode.FAN_ONLY), 5, Channel.BLE)
        assertEquals(CabinOverheatMode.FAN_ONLY, cop.cabinOverheatProtection)
        assertEquals("cop:fan", cop.pendingCommand)
    }

    @Test fun aReadMatchesTheChargeSettingItAlreadyShows() {
        assertEquals(false, base.reflects(VehicleCommand.SetChargeLimit(80)))
        assertEquals(true, base.copy(chargeLimitPct = 80).reflects(VehicleCommand.SetChargeLimit(80)))
        assertEquals(false, base.copy(chargingAmps = 16).reflects(VehicleCommand.SetChargingAmps(10)))
        assertEquals(true, base.copy(chargingAmps = 10).reflects(VehicleCommand.SetChargingAmps(10)))
    }

    @Test fun keepsOtherFieldsAndTheTimeOfTheLastRead() {
        val asleep = base.copy(asleep = true)
        val s = asleep.afterCommand(VehicleCommand.Lock, 99, Channel.BLE)
        assertEquals(78, s.batteryPct)
        assertEquals(1, s.updatedAtMs)
        assertEquals(99, s.actedAtMs)
        assertEquals(false, s.asleep)
        assertEquals("lock", s.pendingCommand)
        assertEquals(Channel.BLE, s.channel)
        assertEquals(true, s.reflects(VehicleCommand.Lock))
    }

    @Test fun aStaleReadDoesNotCountAsReflectingTheCommand() {
        assertEquals(false, base.reflects(VehicleCommand.Unlock))
        assertEquals(true, base.copy(locked = false).reflects(VehicleCommand.Unlock))
        assertEquals(true, base.copy(setTempC = 21.5f).reflects(VehicleCommand.SetTemp(21.5f)))
    }

    @Test fun commandsWithoutStateLeaveSnapshotUnchanged() {
        assertEquals(base, base.afterCommand(VehicleCommand.Honk, 99, Channel.BLE))
        assertEquals(base, base.afterCommand(VehicleCommand.UnlatchDriverDoor, 99, Channel.BLE))
    }
}
