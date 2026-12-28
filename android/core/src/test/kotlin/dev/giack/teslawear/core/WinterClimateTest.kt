package dev.giack.teslawear.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WinterClimateTest {
    private val unknown = Snapshot(updatedAtMs = 1, channel = Channel.BLE)

    @Test fun unknownTelemetryKeepsWheelAndSeatsVisible() {
        assertTrue(unknown.showSteeringWheelHeater())
        assertTrue(unknown.showSeatHeaters())
        assertFalse(unknown.autoSeatSupported())
        assertTrue((null as Snapshot?).showSteeringWheelHeater())
        assertTrue((null as Snapshot?).showSeatHeaters())
    }

    @Test fun aClimateReadWithoutHardwareHidesThoseControls() {
        val bare = unknown.copy(steeringWheelHeaterSupported = false, seatHeatersSupported = false)
        assertFalse(bare.showSteeringWheelHeater())
        assertFalse(bare.showSeatHeaters())
    }

    @Test fun seatCycleIncludesAutoOnlyWhenSupported() {
        assertEquals(SeatHeatChoice.LOW, SeatHeatChoice.OFF.next(autoSupported = false))
        assertEquals(SeatHeatChoice.OFF, SeatHeatChoice.HIGH.next(autoSupported = false))
        assertEquals(SeatHeatChoice.AUTO, SeatHeatChoice.HIGH.next(autoSupported = true))
        assertEquals(SeatHeatChoice.OFF, SeatHeatChoice.AUTO.next(autoSupported = true))
    }

    @Test fun autoSeatWinsOverTheHeaterLevel() {
        val s = unknown.copy(seatHeaterLeft = 2, autoSeatClimateLeft = true, autoSeatClimateSupported = true)
        assertEquals(SeatHeatChoice.AUTO, s.seatChoice(left = true))
        assertEquals(SeatHeatChoice.OFF, s.seatChoice(left = false))
    }
}
