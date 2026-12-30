package dev.giack.teslawear.core.fleet

import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.setup.CarModel
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import kotlin.test.Test
import kotlin.test.assertEquals

class VehicleDataMapperTest {
    @Test fun vehicleDataMapsFixture() {
        val s = VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 42)
        assertEquals(78, s.batteryPct)
        assertEquals(312, s.rangeKm)
        assertEquals(true, s.locked)
        assertEquals(false, s.climateOn)
        assertEquals(19.0f, s.insideTempC)
        assertEquals(21.5f, s.setTempC)
        assertEquals(false, s.chargePortOpen)
        assertEquals(false, s.charging)
        assertEquals(false, s.windowsOpen)
        assertEquals(false, s.trunkOpen)
        assertEquals(42, s.updatedAtMs)
        assertEquals(Channel.CLOUD, s.channel)
        assertEquals(ConnectionStatus.ONLINE, s.connection)
        assertEquals(null, s.connection?.takeIf { it.name.contains("WIFI") || it.name.contains("CELL") })
    }

    @Test fun sentryModeMapsFromVehicleState() {
        val on = fixture("vehicle_data_online.json").replace("\"locked\":true", "\"locked\":true,\"sentry_mode\":true")
        val off = fixture("vehicle_data_online.json").replace("\"locked\":true", "\"locked\":true,\"sentry_mode\":false")
        assertEquals(true, VehicleDataMapper.map(on, nowMs = 0).sentryOn)
        assertEquals(false, VehicleDataMapper.map(off, nowMs = 0).sentryOn)
        assertEquals(null, VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 0).sentryOn)
    }

    @Test fun chargeLimitAndFinishMap() {
        val charging = fixture("vehicle_data_open.json")
            .replace("\"charging_state\":\"Charging\"", "\"charging_state\":\"Charging\",\"charge_limit_soc\":80,\"minutes_to_full_charge\":45")
        val s = VehicleDataMapper.map(charging, nowMs = 1_000)
        assertEquals(80, s.chargeLimitPct)
        assertEquals(1_000 + 45 * 60_000L, s.chargeDoneAtMs)
        val stopped = VehicleDataMapper.map(charging.replace("\"Charging\"", "\"Stopped\""), nowMs = 1_000)
        assertEquals(80, stopped.chargeLimitPct)
        assertEquals(null, stopped.chargeDoneAtMs)
        assertEquals(null, VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 0).chargeLimitPct)
    }

    @Test fun chargingCurrentPrefersTheRequestOverTheDraw() {
        val json = fixture("vehicle_data_online.json").replace(
            "\"charging_state\":\"Disconnected\"",
            "\"charging_state\":\"Charging\",\"charge_current_request\":16,\"charge_current_request_max\":32,\"charging_amps\":15",
        )
        val s = VehicleDataMapper.map(json, nowMs = 0)
        assertEquals(16, s.chargingAmps)
        assertEquals(32, s.chargingAmpsMax)
        val drawOnly = fixture("vehicle_data_online.json").replace(
            "\"charging_state\":\"Disconnected\"",
            "\"charging_state\":\"Charging\",\"charging_amps\":12",
        )
        assertEquals(12, VehicleDataMapper.map(drawOnly, nowMs = 0).chargingAmps)
        assertEquals(null, VehicleDataMapper.map(drawOnly, nowMs = 0).chargingAmpsMax)
        assertEquals(null, VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 0).chargingAmps)
    }

    @Test fun frunkMapsFromFt() {
        val s = VehicleDataMapper.map(fixture("vehicle_data_open.json").replace("\"ft\":0", "\"ft\":1"), nowMs = 0)
        assertEquals(true, s.frunkOpen)
    }

    @Test fun openStatesMap() {
        val s = VehicleDataMapper.map(fixture("vehicle_data_open.json"), nowMs = 0)
        assertEquals(false, s.locked)
        assertEquals(true, s.climateOn)
        assertEquals(true, s.chargePortOpen)
        assertEquals(true, s.charging)
        assertEquals(true, s.windowsOpen)
        assertEquals(true, s.trunkOpen)
        assertEquals(false, s.frunkOpen)
    }

    @Test fun vehicleConfigBecomesTheCarProfile() {
        val s = VehicleDataMapper.map(fixture("vehicle_data_config.json"), nowMs = 0)
        assertEquals(FleetCarConfig(CarModel.MODEL_Y, paint = "RED", wheels = "Helix20"), s.carConfig)
    }

    @Test fun teslaPaintNamesMapToGenericPaints() {
        val cases = mapOf(
            "PearlWhite" to "WHITE", "SolidBlack" to "BLACK", "StealthGrey" to "GREY", "MidnightSilver" to "GREY",
            "QuicksilverMetallic" to "SILVER", "DeepBlue" to "BLUE", "RedMulticoat" to "RED", "UltraRed" to "RED",
            "Lunar" to "Lunar",
        )
        cases.forEach { (tesla, generic) -> assertEquals(generic, VehicleDataMapper.genericPaint(tesla), tesla) }
    }

    @Test fun driveStateMapsTheParkedFix() {
        val json = fixture("vehicle_data_online.json").replace(
            "\"vehicle_state\":",
            "\"drive_state\":{\"latitude\":45.4642,\"longitude\":9.19,\"heading\":12},\"vehicle_state\":",
        )
        val s = VehicleDataMapper.map(json, nowMs = 0)
        assertEquals(45.4642, s.latitude)
        assertEquals(9.19, s.longitude)
    }

    @Test fun aReadWithoutDriveStateLeavesTheFixUnknown() {
        val s = VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 0)
        assertEquals(null, s.latitude)
        assertEquals(null, s.longitude)
    }

    @Test fun winterClimateFieldsMapFromFleetClimateState() {
        val json = fixture("vehicle_data_online.json").replace(
            "\"driver_temp_setting\":21.5",
            "\"driver_temp_setting\":21.5,\"is_front_defroster_on\":true,\"steering_wheel_heater\":true," +
                "\"seat_heater_left\":2,\"seat_heater_right\":1,\"auto_seat_climate_left\":false," +
                "\"auto_seat_climate_right\":true,\"climate_keeper_mode\":\"dog\"",
        )
        val s = VehicleDataMapper.map(json, nowMs = 0)
        assertEquals(true, s.maxDefrostOn)
        assertEquals(true, s.steeringWheelHeater)
        assertEquals(true, s.steeringWheelHeaterSupported)
        assertEquals(2, s.seatHeaterLeft)
        assertEquals(1, s.seatHeaterRight)
        assertEquals(false, s.autoSeatClimateLeft)
        assertEquals(true, s.autoSeatClimateRight)
        assertEquals(true, s.seatHeatersSupported)
        assertEquals(true, s.autoSeatClimateSupported)
        assertEquals(ClimateKeeperMode.DOG, s.climateKeeper)
    }

    @Test fun campKeeperMapsFromPartyAndDefrostModeMax() {
        val json = fixture("vehicle_data_online.json").replace(
            "\"driver_temp_setting\":21.5",
            "\"driver_temp_setting\":21.5,\"defrost_mode\":2,\"climate_keeper_mode\":\"party\"",
        )
        val s = VehicleDataMapper.map(json, nowMs = 0)
        assertEquals(true, s.maxDefrostOn)
        assertEquals(ClimateKeeperMode.CAMP, s.climateKeeper)
    }

    @Test fun aClimateReadWithoutWheelOrSeatsMarksThemUnsupported() {
        val s = VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 0)
        assertEquals(false, s.steeringWheelHeaterSupported)
        assertEquals(false, s.seatHeatersSupported)
        assertEquals(null, s.steeringWheelHeater)
        assertEquals(null, s.seatHeaterLeft)
    }

    @Test fun unsupportedModelsLeaveTheProfileAlone() {
        val json = fixture("vehicle_data_config.json").replace("\"modely\"", "\"models\"")
        assertEquals(null, VehicleDataMapper.map(json, nowMs = 0).carConfig)
    }

    @Test fun summerClimateFieldsAndOutsideTempMapFromFleetClimateState() {
        val json = fixture("vehicle_data_online.json").replace(
            "\"driver_temp_setting\":21.5",
            "\"driver_temp_setting\":21.5,\"outside_temp\":26.5,\"seat_fan_front_left\":2,\"seat_fan_front_right\":1," +
                "\"cabin_overheat_protection\":\"No A/C\",\"allow_cabin_overheat_protection\":true," +
                "\"supports_fan_only_cabin_overheat_protection\":true",
        )
        val s = VehicleDataMapper.map(json, nowMs = 0)
        assertEquals(26.5f, s.outsideTempC)
        assertEquals(2, s.seatCoolerLeft)
        assertEquals(1, s.seatCoolerRight)
        assertEquals(true, s.seatCoolersSupported)
        assertEquals(CabinOverheatMode.FAN_ONLY, s.cabinOverheatProtection)
        assertEquals(true, s.cabinOverheatSupported)
        assertEquals(true, s.cabinOverheatFanOnlySupported)
        assertEquals(false, VehicleDataMapper.map(fixture("vehicle_data_online.json"), nowMs = 0).seatCoolersSupported)
    }
}
