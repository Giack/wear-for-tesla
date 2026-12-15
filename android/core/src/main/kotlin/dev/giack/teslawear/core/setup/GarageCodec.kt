package dev.giack.teslawear.core.setup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The garage as stored on the watch. Holds no secrets. */
object GarageCodec {
    fun encode(state: SetupState): String = buildJsonObject {
        put("fleet", JsonPrimitive(state.fleetEnabled))
        state.activeLocalName?.let { put("active", JsonPrimitive(it)) }
        state.pendingProfile?.let { put("pending", it.encode()) }
        put("cars", buildJsonArray { state.cars.forEach { add(it.encode()) } })
    }.toString()

    fun decode(json: String): SetupState {
        val obj = Json.parseToJsonElement(json).jsonObject
        val cars = obj["cars"]?.jsonArray?.map { it.jsonObject.decodeCar() }.orEmpty()
        return SetupState(
            cars = cars,
            activeLocalName = obj.stringOrNull("active"),
            fleetEnabled = obj["fleet"]?.jsonPrimitive?.content == "true",
            pendingProfile = obj["pending"]?.takeUnless { it is JsonNull }?.jsonObject?.decodeProfile(),
        )
    }
}

private fun AccountCar.encode(): JsonObject = buildJsonObject {
    put("name", JsonPrimitive(car.localName))
    car.vin?.let { put("vin", JsonPrimitive(it)) }
    if (displayName.isNotEmpty()) put("display", JsonPrimitive(displayName))
    put("ble", JsonPrimitive(bleKey.name))
    profile?.let { put("profile", it.encode()) }
}

private fun CarProfile.encode(): JsonObject = buildJsonObject {
    put("model", JsonPrimitive(model.name))
    put("paint", JsonPrimitive(paint))
    put("wheels", JsonPrimitive(wheels))
    put("source", JsonPrimitive(source.name))
}

private fun JsonObject.decodeCar(): AccountCar {
    val name = stringOrNull("name").orEmpty()
    val vin = stringOrNull("vin")
    val profile = this["profile"]?.takeUnless { it is JsonNull }?.jsonObject?.decodeProfile()
    val ble = stringOrNull("ble")?.let { runCatching { BleKeyStatus.valueOf(it) }.getOrNull() } ?: BleKeyStatus.NONE
    return AccountCar(Car(name, vin), displayName = stringOrNull("display").orEmpty(), profile = profile, bleKey = ble)
}

private fun JsonObject.decodeProfile(): CarProfile? {
    val model = stringOrNull("model")?.let { runCatching { CarModel.valueOf(it) }.getOrNull() } ?: return null
    val source = stringOrNull("source")?.let { runCatching { ProfileSource.valueOf(it) }.getOrNull() } ?: ProfileSource.USER
    return CarProfile(model, stringOrNull("paint").orEmpty(), stringOrNull("wheels").orEmpty(), source)
}

private fun JsonObject.stringOrNull(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull || element is JsonArray) return null
    return element.jsonPrimitive.content
}
