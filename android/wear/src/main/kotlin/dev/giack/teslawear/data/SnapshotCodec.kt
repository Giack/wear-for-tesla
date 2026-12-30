package dev.giack.teslawear.data

import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull

object SnapshotCodec {
    fun encode(s: Snapshot): String = buildJsonObject {
        s.batteryPct?.let { put("battery", JsonPrimitive(it)) }
        s.rangeKm?.let { put("range", JsonPrimitive(it)) }
        s.locked?.let { put("locked", JsonPrimitive(it)) }
        s.climateOn?.let { put("climate", JsonPrimitive(it)) }
        s.insideTempC?.let { put("inside", JsonPrimitive(it)) }
        s.outsideTempC?.let { put("outside", JsonPrimitive(it)) }
        s.setTempC?.let { put("set", JsonPrimitive(it)) }
        s.maxDefrostOn?.let { put("defrost", JsonPrimitive(it)) }
        s.steeringWheelHeater?.let { put("wheel", JsonPrimitive(it)) }
        s.steeringWheelHeaterSupported?.let { put("wheelOk", JsonPrimitive(it)) }
        s.seatHeaterLeft?.let { put("seatL", JsonPrimitive(it)) }
        s.seatHeaterRight?.let { put("seatR", JsonPrimitive(it)) }
        s.autoSeatClimateLeft?.let { put("autoL", JsonPrimitive(it)) }
        s.autoSeatClimateRight?.let { put("autoR", JsonPrimitive(it)) }
        s.seatHeatersSupported?.let { put("seatsOk", JsonPrimitive(it)) }
        s.autoSeatClimateSupported?.let { put("autoOk", JsonPrimitive(it)) }
        s.seatCoolerLeft?.let { put("coolL", JsonPrimitive(it)) }
        s.seatCoolerRight?.let { put("coolR", JsonPrimitive(it)) }
        s.seatCoolersSupported?.let { put("coolOk", JsonPrimitive(it)) }
        s.cabinOverheatProtection?.let { put("cop", JsonPrimitive(it.name)) }
        s.cabinOverheatSupported?.let { put("copOk", JsonPrimitive(it)) }
        s.cabinOverheatFanOnlySupported?.let { put("copFanOk", JsonPrimitive(it)) }
        s.climateKeeper?.let { put("keeper", JsonPrimitive(it.name)) }
        s.chargePortOpen?.let { put("port", JsonPrimitive(it)) }
        s.charging?.let { put("charging", JsonPrimitive(it)) }
        s.chargeLimitPct?.let { put("limit", JsonPrimitive(it)) }
        s.chargeDoneAtMs?.let { put("done", JsonPrimitive(it)) }
        s.chargingAmps?.let { put("amps", JsonPrimitive(it)) }
        s.chargingAmpsMax?.let { put("ampsMax", JsonPrimitive(it)) }
        s.sentryOn?.let { put("sentry", JsonPrimitive(it)) }
        s.windowsOpen?.let { put("windows", JsonPrimitive(it)) }
        s.trunkOpen?.let { put("trunk", JsonPrimitive(it)) }
        s.frunkOpen?.let { put("frunk", JsonPrimitive(it)) }
        s.latitude?.let { put("lat", JsonPrimitive(it)) }
        s.longitude?.let { put("lon", JsonPrimitive(it)) }
        s.asleep?.let { put("asleep", JsonPrimitive(it)) }
        put("at", JsonPrimitive(s.updatedAtMs))
        s.checkedAtMs?.let { put("checked", JsonPrimitive(it)) }
        s.actedAtMs?.let { put("acted", JsonPrimitive(it)) }
        s.pendingCommand?.let { put("pending", JsonPrimitive(it)) }
        put("channel", JsonPrimitive(s.channel.name))
        s.connection?.let { put("connection", JsonPrimitive(it.name)) }
    }.toString()

    fun decode(text: String): Snapshot? = runCatching {
        val o = Json.parseToJsonElement(text).jsonObject
        Snapshot(
            batteryPct = o.int("battery"), rangeKm = o.int("range"), locked = o.bool("locked"),
            climateOn = o.bool("climate"), insideTempC = o.float("inside"), outsideTempC = o.float("outside"), setTempC = o.float("set"),
            maxDefrostOn = o.bool("defrost"),
            steeringWheelHeater = o.bool("wheel"), steeringWheelHeaterSupported = o.bool("wheelOk"),
            seatHeaterLeft = o.int("seatL"), seatHeaterRight = o.int("seatR"),
            autoSeatClimateLeft = o.bool("autoL"), autoSeatClimateRight = o.bool("autoR"),
            seatHeatersSupported = o.bool("seatsOk"), autoSeatClimateSupported = o.bool("autoOk"),
            seatCoolerLeft = o.int("coolL"), seatCoolerRight = o.int("coolR"),
            seatCoolersSupported = o.bool("coolOk"),
            cabinOverheatProtection = o["cop"]?.jsonPrimitive?.content?.let { name ->
                CabinOverheatMode.entries.find { it.name == name }
            },
            cabinOverheatSupported = o.bool("copOk"),
            cabinOverheatFanOnlySupported = o.bool("copFanOk"),
            climateKeeper = o["keeper"]?.jsonPrimitive?.content?.let { name ->
                ClimateKeeperMode.entries.find { it.name == name }
            },
            chargePortOpen = o.bool("port"), charging = o.bool("charging"), sentryOn = o.bool("sentry"),
            chargeLimitPct = o.int("limit"), chargeDoneAtMs = o["done"]?.jsonPrimitive?.longOrNull,
            chargingAmps = o.int("amps"), chargingAmpsMax = o.int("ampsMax"),
            windowsOpen = o.bool("windows"),
            trunkOpen = o.bool("trunk"), frunkOpen = o.bool("frunk"),
            latitude = o.dbl("lat"), longitude = o.dbl("lon"),
            asleep = o.bool("asleep"), updatedAtMs = o.getValue("at").jsonPrimitive.long,
            checkedAtMs = o["checked"]?.jsonPrimitive?.longOrNull,
            actedAtMs = o["acted"]?.jsonPrimitive?.longOrNull,
            pendingCommand = o["pending"]?.jsonPrimitive?.content,
            channel = Channel.valueOf(o.getValue("channel").jsonPrimitive.content),
            connection = o["connection"]?.jsonPrimitive?.content?.let { name ->
                ConnectionStatus.entries.find { it.name == name }
            },
        )
    }.getOrNull()

    private fun JsonObject.int(k: String) = this[k]?.jsonPrimitive?.intOrNull
    private fun JsonObject.dbl(k: String) = this[k]?.jsonPrimitive?.doubleOrNull
    private fun JsonObject.float(k: String) = this[k]?.jsonPrimitive?.floatOrNull
    private fun JsonObject.bool(k: String) = this[k]?.jsonPrimitive?.booleanOrNull
}
