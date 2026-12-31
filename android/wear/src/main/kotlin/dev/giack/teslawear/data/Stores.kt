package dev.giack.teslawear.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.giack.teslawear.core.ConfirmationModeStore
import dev.giack.teslawear.core.ConfirmationSettings
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.SnapshotRepository
import dev.giack.teslawear.core.TileCommandStore
import dev.giack.teslawear.core.TileCommands
import dev.giack.teslawear.core.TileSlot
import dev.giack.teslawear.core.fleet.RegionStore
import dev.giack.teslawear.core.fleet.TokenStore
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import dev.giack.teslawear.core.setup.SetupState
import dev.giack.teslawear.core.setup.SetupStore
import dev.giack.teslawear.core.fleet.Tokens
import dev.giack.teslawear.core.usage.UsageCounts
import dev.giack.teslawear.core.usage.UsageMeter
import dev.giack.teslawear.core.usage.UsageStore
import dev.giack.teslawear.protocol.Domain
import dev.giack.teslawear.protocol.SessionCache
import dev.giack.teslawear.protocol.SessionState
import dev.giack.teslawear.protocol.VehicleKeyPins
import kotlinx.coroutines.flow.first
import dev.giack.teslawear.core.setup.GarageCodec
import dev.giack.teslawear.core.setup.LegacySetup
import dev.giack.teslawear.core.setup.VehicleScope
import dev.giack.teslawear.core.setup.migrateLegacySetup
import dev.giack.teslawear.core.setup.migrateLegacySnapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.util.Base64

private val Context.snapshotStore by preferencesDataStore("snapshot")
private val SNAPSHOT = stringPreferencesKey("snapshot")
private val BY_VIN = stringPreferencesKey("by_vin")

/**
 * One snapshot per car. [load] and [save] follow the active car. [peek] reads a car without making it
 * active, which is how a switch shows the last reading without asking the car.
 */
class DataStoreSnapshotRepository(
    private val context: Context,
    private val activeVin: () -> String?,
    private val onSaved: (Snapshot) -> Unit = {},
) : SnapshotRepository {
    override suspend fun load(): Snapshot? = activeVin()?.let { peek(it) }

    suspend fun peek(vin: String): Snapshot? = slots()[vin]?.let(SnapshotCodec::decode)

    override suspend fun save(s: Snapshot) {
        val vin = activeVin() ?: return
        context.snapshotStore.edit { prefs ->
            prefs[BY_VIN] = encodeSlots(decodeSlots(prefs[BY_VIN]) + (vin to SnapshotCodec.encode(s)))
            prefs.remove(SNAPSHOT)
        }
        onSaved(s)
    }

    suspend fun clear() { context.snapshotStore.edit { it.clear() } }

    private suspend fun slots(): Map<String, String> {
        val prefs = context.snapshotStore.data.first()
        val stored = decodeSlots(prefs[BY_VIN])
        val migrated = migrateLegacySnapshot(prefs[SNAPSHOT], stored, activeVin())
        if (migrated != stored) {
            context.snapshotStore.edit {
                it[BY_VIN] = encodeSlots(migrated)
                it.remove(SNAPSHOT)
            }
        }
        return migrated
    }
}

private fun decodeSlots(json: String?): Map<String, String> {
    if (json.isNullOrBlank()) return emptyMap()
    return Json.parseToJsonElement(json).jsonObject.mapNotNull { (vin, body) ->
        if (body is JsonNull) null else vin to body.jsonPrimitive.content
    }.toMap()
}

private fun encodeSlots(slots: Map<String, String>): String = buildJsonObject {
    slots.forEach { (vin, body) -> put(vin, JsonPrimitive(body)) }
}.toString()

/** Copies a legacy preference file into the per-car file the first time that car is used. */
fun adoptScopedPrefs(context: Context, legacyName: String, scopedName: String) {
    val legacy = context.getSharedPreferences(legacyName, Context.MODE_PRIVATE)
    val scoped = context.getSharedPreferences(scopedName, Context.MODE_PRIVATE)
    val adopted = VehicleScope.adopt(legacy.all.entries.associate { it.key to it.value }, scoped.all.entries.associate { it.key to it.value })
    if (adopted.isEmpty() || scoped.all.isNotEmpty()) return
    val edit = scoped.edit()
    for ((key, value) in adopted) {
        when (value) {
            is String -> edit.putString(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is Float -> edit.putFloat(key, value)
            else -> Unit
        }
    }
    edit.apply()
}

/** OAuth tokens, encrypted at rest. */
class EncryptedTokenStore(context: Context) : TokenStore {
    private val file = EncryptedJsonFile(context.filesDir.resolve("tokens.bin"), KeystoreCipher("tokens"))

    override fun load(): Tokens? = file.read()?.let {
        Tokens(it.getValue("a").jsonPrimitive.content, it.getValue("r").jsonPrimitive.content, it.getValue("e").jsonPrimitive.long)
    }

    override fun save(t: Tokens) = file.write(
        buildJsonObject { put("a", JsonPrimitive(t.access)); put("r", JsonPrimitive(t.refresh)); put("e", JsonPrimitive(t.expiresAtMs)) },
    )

    override fun clear() = file.delete()
}

class PrefsUsageStore(context: Context) : UsageStore {
    private val prefs = context.getSharedPreferences("usage", Context.MODE_PRIVATE)

    override fun load(): UsageCounts? = prefs.getString("month", null)?.let {
        UsageCounts(it, prefs.getInt("data", 0), prefs.getInt("commands", 0), prefs.getInt("wakes", 0))
    }

    override fun save(c: UsageCounts) {
        prefs.edit().putString("month", c.month).putInt("data", c.data).putInt("commands", c.commands)
            .putInt("wakes", c.wakes).apply()
    }
}

/** The monthly Fleet API budget the user picked in Setup. */
class PrefsBudgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("usage", Context.MODE_PRIVATE)

    fun load(): Double = prefs.getFloat("budget_usd", UsageMeter.DEFAULT_BUDGET_USD.toFloat()).toDouble()
    fun save(usd: Double) = prefs.edit().putFloat("budget_usd", usd.toFloat()).apply()
}

/** Setup state; holds no secrets (keys and tokens live in their encrypted stores). */
class PrefsSetupStore(context: Context) : SetupStore {
    private val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)

    override fun load(): SetupState? {
        if (!prefs.getBoolean("saved", false)) return null
        if (prefs.getInt(SCHEMA, 1) >= GARAGE_SCHEMA) {
            return prefs.getString(GARAGE, null)?.let { runCatching { GarageCodec.decode(it) }.getOrNull() }
        }
        val migrated = migrateLegacySetup(
            LegacySetup(
                localName = prefs.getString("car_name", null),
                vin = prefs.getString("car_vin", null),
                model = prefs.getString("model", null),
                paint = prefs.getString("paint", null),
                wheels = prefs.getString("wheels", null),
                profileSource = prefs.getString("profile_source", null),
                bleKey = prefs.getString("ble_key", null),
                fleetEnabled = prefs.getBoolean("fleet", false),
            ),
        )
        save(migrated)
        return migrated
    }

    override fun save(state: SetupState) {
        prefs.edit().clear()
            .putBoolean("saved", true)
            .putInt(SCHEMA, GARAGE_SCHEMA)
            .putString(GARAGE, GarageCodec.encode(state))
            .apply()
    }

    private companion object {
        const val SCHEMA = "schema"
        const val GARAGE = "garage"
        const val GARAGE_SCHEMA = 2
    }
}

/** The user's regional Fleet API server, found after login. */
class PrefsRegionStore(context: Context) : RegionStore {
    private val prefs = context.getSharedPreferences("fleet_region", Context.MODE_PRIVATE)
    override fun load(): HttpUrl? = prefs.getString("base_url", null)?.toHttpUrlOrNull()
    override fun save(url: HttpUrl) { prefs.edit().putString("base_url", url.toString()).apply() }
    fun clear() { prefs.edit().clear().apply() }
}

/** Per-transport session cache (BLE and cloud may use different keys). */
class PrefsSessionCache(context: Context, transport: String) : SessionCache {
    private val prefs = context.getSharedPreferences("sessions_$transport", Context.MODE_PRIVATE)

    override fun load(domain: Domain): SessionState? = prefs.getString(domain.name, null)?.let {
        runCatching { SessionState.decode(Base64.getDecoder().decode(it)) }.getOrNull()
    }

    override fun save(state: SessionState) {
        prefs.edit().putString(state.domain.name, Base64.getEncoder().encodeToString(state.encode())).apply()
    }

    fun clear() = prefs.edit().clear().apply()
}

/** Vehicle domain keys learned through Fleet API; BLE handshakes must present the same keys. One file per car. */
class PrefsVehicleKeyPins(context: Context, vin: String? = null) : VehicleKeyPins {
    private val prefs = context.getSharedPreferences(
        if (vin == null) VehicleScope.LEGACY_PINS else VehicleScope.pinsPrefs(vin),
        Context.MODE_PRIVATE,
    )

    override fun get(domain: Domain): ByteArray? = prefs.getString(domain.name, null)?.let { Base64.getDecoder().decode(it) }

    override fun pin(domain: Domain, key: ByteArray) {
        prefs.edit().putString(domain.name, Base64.getEncoder().encodeToString(key)).apply()
    }

    fun clear() = prefs.edit().clear().apply()
}

/** The Tile's commands. Absent until the user changes them, so an existing install keeps the default. */
class PrefsTileCommandStore(context: Context) : TileCommandStore {
    private val prefs = context.getSharedPreferences("tile_commands", Context.MODE_PRIVATE)

    override fun load(): List<TileSlot>? =
        if (!prefs.contains(KEY)) null else TileCommands.decode(prefs.getString(KEY, "").orEmpty())

    override fun save(slots: List<TileSlot>) {
        // commit, not apply: the Tile reads this in the same moment the screen asks it to redraw.
        prefs.edit().putString(KEY, TileCommands.encode(slots)).commit()
    }

    private companion object {
        const val KEY = "commands"
    }
}

/**
 * Per-command Hold / Single tap. Absent until the user changes a command, so an upgrade keeps
 * Hold everywhere. Unlock and the driver door are refused by [ConfirmationSettings], not here.
 */
class PrefsConfirmationModeStore(context: Context) : ConfirmationModeStore {
    private val prefs = context.getSharedPreferences("confirmation_modes", Context.MODE_PRIVATE)

    override fun load(): ConfirmationSettings =
        ConfirmationSettings.migrate(if (!prefs.contains(KEY)) null else prefs.getString(KEY, ""))

    override fun save(settings: ConfirmationSettings) {
        prefs.edit().putString(KEY, settings.encode()).commit()
    }

    private companion object {
        const val KEY = "modes"
    }
}
