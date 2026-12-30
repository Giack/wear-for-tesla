package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.CabinOverheatMode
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

    @Test fun climateSeasonFollowsTemperatureAndActiveControls() {
        assertEquals(ClimateSeason.MILD, (null as Snapshot?).climateSeason())
        assertEquals(ClimateSeason.MILD, unknown.climateSeason())
        assertEquals(ClimateSeason.COLD, unknown.copy(outsideTempC = 15.0f, insideTempC = 20.0f).climateSeason())
        assertEquals(ClimateSeason.COLD, unknown.copy(insideTempC = 14.0f).climateSeason())
        assertEquals(ClimateSeason.MILD, unknown.copy(outsideTempC = 18.0f, insideTempC = 21.0f).climateSeason())
        assertEquals(ClimateSeason.HOT, unknown.copy(outsideTempC = 22.0f, insideTempC = 21.0f).climateSeason())
        assertEquals(ClimateSeason.HOT, unknown.copy(outsideTempC = 18.0f, insideTempC = 28.0f).climateSeason())
        // Active cold controls force COLD even when hot; active seat cooler forces HOT even when cold.
        assertEquals(ClimateSeason.COLD, unknown.copy(outsideTempC = 30.0f, maxDefrostOn = true).climateSeason())
        assertEquals(ClimateSeason.COLD, unknown.copy(outsideTempC = 30.0f, steeringWheelHeater = true).climateSeason())
        assertEquals(ClimateSeason.COLD, unknown.copy(outsideTempC = 30.0f, seatHeaterLeft = 1).climateSeason())
        assertEquals(ClimateSeason.HOT, unknown.copy(outsideTempC = 10.0f, seatCoolerRight = 2).climateSeason())
        // Cabin Overheat Protection stays armed year-round and does not force HOT.
        assertEquals(
            ClimateSeason.COLD,
            unknown.copy(outsideTempC = 10.0f, cabinOverheatProtection = CabinOverheatMode.ON).climateSeason(),
        )
    }

    @Test fun summerControlsRespectHardwareSupport() {
        assertFalse(unknown.showSeatCoolers())
        assertFalse((null as Snapshot?).showSeatCoolers())
        assertTrue(unknown.copy(seatCoolersSupported = true).showSeatCoolers())
        assertTrue(unknown.showCabinOverheat())
        assertFalse(unknown.copy(cabinOverheatSupported = false).showCabinOverheat())
        assertEquals(
            listOf(CabinOverheatMode.OFF, CabinOverheatMode.FAN_ONLY, CabinOverheatMode.ON),
            unknown.cabinOverheatModes(),
        )
        assertEquals(
            listOf(CabinOverheatMode.OFF, CabinOverheatMode.ON),
            unknown.copy(cabinOverheatFanOnlySupported = false).cabinOverheatModes(),
        )
        assertEquals(SeatCoolChoice.LOW, SeatCoolChoice.OFF.next())
        assertEquals(SeatCoolChoice.OFF, SeatCoolChoice.HIGH.next())
        assertEquals(SeatCoolChoice.MED, unknown.copy(seatCoolerLeft = 2).seatCoolChoice(left = true))
        assertEquals(SeatCoolChoice.OFF, unknown.seatCoolChoice(left = false))
    }
}
