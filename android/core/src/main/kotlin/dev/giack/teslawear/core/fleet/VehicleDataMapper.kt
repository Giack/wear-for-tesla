package dev.giack.teslawear.core.fleet

import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.chargeDoneAt
import dev.giack.teslawear.core.setup.CarModel
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

/** What the car looks like according to Fleet mode; paint is a generic paint name when recognised. */
data class FleetCarConfig(val model: CarModel, val paint: String, val wheels: String)

/** Maps Fleet API `vehicle_data` JSON to a [Snapshot]. */
object VehicleDataMapper {
    private const val KM_PER_MILE = 1.609344

    fun map(json: String, nowMs: Long): Snapshot {
        val response = Json.parseToJsonElement(json).jsonObject.getValue("response").jsonObject
        val charge = response.obj("charge_state")
        val climate = response.obj("climate_state")
        val vehicle = response.obj("vehicle_state")
        val drive = response.obj("drive_state")
        val charging = charge?.string("charging_state")?.let { it == "Charging" }
        val windows = listOf("fd_window", "fp_window", "rd_window", "rp_window").mapNotNull { vehicle?.int(it) }
        return Snapshot(
            batteryPct = charge?.int("battery_level"),
            rangeKm = charge?.double("battery_range")?.let { (it * KM_PER_MILE).roundToInt() },
            locked = vehicle?.bool("locked"),
            climateOn = climate?.bool("is_climate_on"),
            insideTempC = climate?.double("inside_temp")?.toFloat(),
            outsideTempC = climate?.double("outside_temp")?.toFloat(),
            setTempC = climate?.double("driver_temp_setting")?.toFloat(),
            maxDefrostOn = climate?.let(::maxDefrostOn),
            steeringWheelHeater = climate?.bool("steering_wheel_heater"),
            steeringWheelHeaterSupported = climateSupport(climate, "steering_wheel_heater"),
            seatHeaterLeft = climate?.int("seat_heater_left"),
            seatHeaterRight = climate?.int("seat_heater_right"),
            autoSeatClimateLeft = climate?.bool("auto_seat_climate_left"),
            autoSeatClimateRight = climate?.bool("auto_seat_climate_right"),
            seatHeatersSupported = when {
                climate == null -> null
                climate.containsKey("seat_heater_left") || climate.containsKey("seat_heater_right") -> true
                else -> false
            },
            autoSeatClimateSupported = when {
                climate == null -> null
                climate.containsKey("auto_seat_climate_left") || climate.containsKey("auto_seat_climate_right") -> true
                else -> false
            },
            seatCoolerLeft = climate?.int("seat_fan_front_left"),
            seatCoolerRight = climate?.int("seat_fan_front_right"),
            seatCoolersSupported = when {
                climate == null -> null
                climate.containsKey("seat_fan_front_left") || climate.containsKey("seat_fan_front_right") -> true
                else -> false
            },
            cabinOverheatProtection = climate?.let(::cabinOverheat),
            cabinOverheatSupported = when {
                climate == null -> null
                climate.bool("allow_cabin_overheat_protection") != null -> climate.bool("allow_cabin_overheat_protection")
                climate.containsKey("cabin_overheat_protection") -> true
                else -> null
            },
            cabinOverheatFanOnlySupported = climate?.bool("supports_fan_only_cabin_overheat_protection"),
            climateKeeper = climate?.let(::climateKeeper),
            chargePortOpen = charge?.bool("charge_port_door_open"),
            charging = charging,
            chargeLimitPct = charge?.int("charge_limit_soc"),
            // Fleet's minutes_to_full_charge counts to the charge limit, not to 100%.
            chargeDoneAtMs = if (charging == true) chargeDoneAt(charge.int("minutes_to_full_charge"), nowMs) else null,
            // The request is the setting the user changes. charging_amps is only what the car is drawing.
            chargingAmps = charge?.int("charge_current_request") ?: charge?.int("charging_amps"),
            chargingAmpsMax = charge?.int("charge_current_request_max"),
            sentryOn = vehicle?.bool("sentry_mode"),
            windowsOpen = if (windows.isEmpty()) null else windows.any { it != 0 },
            trunkOpen = vehicle?.int("rt")?.let { it != 0 },
            frunkOpen = vehicle?.int("ft")?.let { it != 0 },
            latitude = drive?.double("latitude"),
            longitude = drive?.double("longitude"),
            // vehicle_data only answers while the car is awake.
            asleep = false,
            updatedAtMs = nowMs,
            channel = Channel.CLOUD,
            connection = ConnectionStatus.ONLINE,
            carConfig = response.obj("vehicle_config")?.let(::carConfig),
        )
    }

    private fun carConfig(config: JsonObject): FleetCarConfig? {
        val model = when (config.string("car_type")) {
            "modely" -> CarModel.MODEL_Y
            "model3" -> CarModel.MODEL_3
            else -> return null // no Car illustration for other models yet
        }
        return FleetCarConfig(model, genericPaint(config.string("exterior_color").orEmpty()), config.string("wheel_type").orEmpty())
    }

    /** Tesla paint name (e.g. `UltraRed`) to a generic paint name; unknown names are kept as they are. */
    fun genericPaint(tesla: String): String = when {
        "Red" in tesla -> "RED"
        "White" in tesla -> "WHITE"
        "Black" in tesla -> "BLACK"
        "Blue" in tesla -> "BLUE"
        "Quicksilver" in tesla -> "SILVER"
        "Grey" in tesla || "Gray" in tesla || "MidnightSilver" in tesla -> "GREY"
        "Silver" in tesla -> "SILVER"
        else -> tesla
    }

    /** Null when climate was not in the read; false when the climate object omitted [key]. */
    private fun climateSupport(climate: JsonObject?, key: String): Boolean? = when {
        climate == null -> null
        climate.containsKey(key) -> true
        else -> false
    }

    private fun maxDefrostOn(climate: JsonObject): Boolean? {
        climate.int("defrost_mode")?.let { return it == 2 }
        climate.string("defrost_mode")?.let { mode ->
            return mode.equals("Max", ignoreCase = true) || mode == "2"
        }
        return climate.bool("is_front_defroster_on")
    }

    private fun cabinOverheat(climate: JsonObject): CabinOverheatMode? {
        climate.int("cabin_overheat_protection")?.let { mode ->
            return when (mode) {
                0 -> CabinOverheatMode.OFF
                1 -> CabinOverheatMode.ON
                2 -> CabinOverheatMode.FAN_ONLY
                else -> null
            }
        }
        climate.string("cabin_overheat_protection")?.lowercase()?.let { mode ->
            return when (mode) {
                "off" -> CabinOverheatMode.OFF
                "on" -> CabinOverheatMode.ON
                "no a/c", "fanonly", "fan_only", "fan" -> CabinOverheatMode.FAN_ONLY
                else -> null
            }
        }
        return null
    }

    private fun climateKeeper(climate: JsonObject): ClimateKeeperMode? {
        climate.string("climate_keeper_mode")?.lowercase()?.let { mode ->
            return when (mode) {
                "off" -> ClimateKeeperMode.OFF
                "on", "keep" -> ClimateKeeperMode.KEEP
                "dog" -> ClimateKeeperMode.DOG
                "camp", "party" -> ClimateKeeperMode.CAMP
                else -> null
            }
        }
        return when (climate.int("climate_keeper_mode")) {
            0 -> ClimateKeeperMode.OFF
            1 -> ClimateKeeperMode.KEEP
            2 -> ClimateKeeperMode.DOG
            3 -> ClimateKeeperMode.CAMP
            else -> null
        }
    }

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.double(key: String) = this[key]?.jsonPrimitive?.doubleOrNull
    private fun JsonObject.bool(key: String) = this[key]?.jsonPrimitive?.booleanOrNull
    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content
}
