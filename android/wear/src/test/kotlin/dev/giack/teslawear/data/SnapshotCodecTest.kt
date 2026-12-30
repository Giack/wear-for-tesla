package dev.giack.teslawear.data

import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotCodecTest {
    @Test fun roundTripsAllFields() {
        val s = Snapshot(
            batteryPct = 78, rangeKm = 312, locked = true, climateOn = false, insideTempC = 19.5f, outsideTempC = 26.0f, setTempC = 21.5f,
            maxDefrostOn = true, steeringWheelHeater = false, steeringWheelHeaterSupported = true,
            seatHeaterLeft = 2, seatHeaterRight = 1, autoSeatClimateLeft = false, autoSeatClimateRight = true,
            seatHeatersSupported = true, autoSeatClimateSupported = true,
            seatCoolerLeft = 2, seatCoolerRight = 1, seatCoolersSupported = true,
            cabinOverheatProtection = dev.giack.teslawear.protocol.CabinOverheatMode.FAN_ONLY,
            cabinOverheatSupported = true, cabinOverheatFanOnlySupported = true,
            climateKeeper = dev.giack.teslawear.protocol.ClimateKeeperMode.KEEP,
            chargePortOpen = false, charging = true, chargeLimitPct = 80, chargeDoneAtMs = 1_792_240_000_000L,
            chargingAmps = 16, chargingAmpsMax = 32, sentryOn = true, windowsOpen = false, trunkOpen = true, frunkOpen = true,
            latitude = 45.4642, longitude = 9.19, asleep = true,
            updatedAtMs = 1_792_238_400_000L, checkedAtMs = 1_792_238_500_000L, actedAtMs = 1_792_238_600_000L, pendingCommand = "unlock",
            channel = Channel.BLE, connection = ConnectionStatus.BLUETOOTH,
        )
        assertEquals(s, SnapshotCodec.decode(SnapshotCodec.encode(s)))
    }

    @Test fun decodesNullFields() {
        val s = Snapshot(updatedAtMs = 5, channel = Channel.CLOUD)
        val decoded = SnapshotCodec.decode(SnapshotCodec.encode(s))!!
        assertNull(decoded.batteryPct)
        assertNull(decoded.locked)
        assertEquals(s, decoded)
    }

    @Test fun garbageDecodesToNull() = assertNull(SnapshotCodec.decode("not json"))
}
