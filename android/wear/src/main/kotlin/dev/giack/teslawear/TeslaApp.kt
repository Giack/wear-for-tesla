package dev.giack.teslawear

import android.app.Application
import android.content.Context
import dev.giack.teslawear.background.BackgroundRefreshWorker
import dev.giack.teslawear.ble.AndroidBleLink
import dev.giack.teslawear.core.CloudLink
import dev.giack.teslawear.core.setup.ActiveCarCommands
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.StatusRefresher
import dev.giack.teslawear.core.ConfirmationModeSelection
import dev.giack.teslawear.core.TileCommandSelection
import dev.giack.teslawear.core.fleet.FleetApiClient
import dev.giack.teslawear.core.fleet.FleetCarConfig
import dev.giack.teslawear.core.fleet.FleetResult
import dev.giack.teslawear.core.fleet.FleetTransport
import dev.giack.teslawear.core.fleet.FleetVehicle
import dev.giack.teslawear.core.fleet.OAuthClient
import dev.giack.teslawear.core.fleet.TokenProvider
import dev.giack.teslawear.core.fleet.VehicleApi
import dev.giack.teslawear.core.setup.ProfileSource
import dev.giack.teslawear.core.setup.Setup
import dev.giack.teslawear.core.setup.VehicleScope
import dev.giack.teslawear.core.setup.selectActiveCar
import dev.giack.teslawear.core.usage.UsageMeter
import dev.giack.teslawear.data.DataStoreSnapshotRepository
import dev.giack.teslawear.data.EncryptedTokenStore
import dev.giack.teslawear.data.adoptScopedPrefs
import dev.giack.teslawear.data.KeystoreEcdhKey
import dev.giack.teslawear.data.PrefsRegionStore
import dev.giack.teslawear.data.PrefsSessionCache
import dev.giack.teslawear.data.PrefsSetupStore
import dev.giack.teslawear.data.PrefsBudgetStore
import dev.giack.teslawear.data.PrefsConfirmationModeStore
import dev.giack.teslawear.data.PrefsTileCommandStore
import dev.giack.teslawear.data.PrefsUsageStore
import dev.giack.teslawear.data.PrefsVehicleKeyPins
import dev.giack.teslawear.data.SecretsStore
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.nearby.NearbyArming
import kotlinx.coroutines.launch
import dev.giack.teslawear.protocol.CommandExecutor
import dev.giack.teslawear.render.carImages
import dev.giack.teslawear.complication.ComplicationUpdates
import dev.giack.teslawear.tile.CarTileService
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class TeslaApp : Application() {
    val graph: AppGraph by lazy { AppGraph(this) }

    override fun onCreate() {
        super.onCreate()
        Diag.init(this)
        graph.surfaceUpdaters += { ctx -> CarTileService.requestRefresh(ctx) }
        graph.surfaceUpdaters += { ctx -> ComplicationUpdates.requestAll(ctx) }
        graph.onSnapshotSaved = { graph.notifySurfaces() }
        BackgroundRefreshWorker.schedule(this)
        // A send that died with the process is reported here, and is not sent again.
        graph.appScope.launch { graph.nearby.recover() }
    }
}

val Context.graph: AppGraph get() = (applicationContext as TeslaApp).graph

/** Manual dependency container. Pieces needing secrets are available once provisioned. */
class AppGraph(private val context: Context) {
    val secretsStore = SecretsStore(context)
    val setup = Setup(PrefsSetupStore(context))
    val tileCommands = TileCommandSelection(PrefsTileCommandStore(context))
    val confirmation = ConfirmationModeSelection(PrefsConfirmationModeStore(context))
    val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    val budget = PrefsBudgetStore(context)
    val meter = UsageMeter(PrefsUsageStore(context), budget = budget::load)

    /** For work that must outlive a screen (post-command refresh). */
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    val carImages = carImages(context, http) { setup.state.profile }
    private val tokenStore = EncryptedTokenStore(context)
    private val regionStore = PrefsRegionStore(context)

    /** Invoked after every snapshot save (Tile and complication refresh hook up here). */
    var onSnapshotSaved: (Snapshot) -> Unit = {}
    val snapshots = DataStoreSnapshotRepository(context, activeVin = { setup.state.car?.vin }) { onSnapshotSaved(it) }

    /** Tile redraws requested by a car switch skip the Bluetooth read for a moment. */
    @Volatile private var cacheOnlyUntilMs = 0L

    /** One account-list read per process when a car still has no name. Not a wake. */
    @Volatile var namesAttempted = false

    private var provisioned: Provisioned? = null

    /** The command armed for when the car is near (Bluetooth only). Off until the user arms one. */
    val nearby: NearbyArming by lazy { NearbyArming(context, this) }

    /**
     * The car the watch drives, once its VIN is known (Bluetooth signatures include it); null before.
     * Installs provisioned by `setup.sh push-watch` are migrated to the Setup state first.
     * Synchronized: the Tile and the app may ask at once, and two instances would open two BLE links.
     */
    @Synchronized
    fun provisioned(): Provisioned? {
        val current = setup.state.car?.vin
        provisioned?.let { if (it.vin == current) return it else provisioned = null }
        secretsStore.fleet()?.let { setup.adoptImportedSecrets(it.vin, hasBleKey = secretsStore.importedBleKey() != null) }
        val vin = setup.state.car?.vin ?: return null
        return Provisioned(vin).also { provisioned = it }
    }

    /**
     * Makes [vin] the active car and returns the snapshot already stored for it.
     * Does not read or wake any car. Tile and complications are asked to redraw from that snapshot.
     */
    suspend fun activateCar(vin: String): Snapshot? {
        if (setup.state.car?.vin == vin) return snapshots.peek(vin)
        val shown = selectActiveCar(setup, vin, { snapshots.peek(it) }, InactiveFleet)
        if (nearby.store.state.value != null) nearby.cancel()
        resetProvisioning()
        notifySurfaces(fromCache = true)
        return shown
    }

    /** Leaves Fleet mode: deletes the Fleet credentials, tokens and region; Bluetooth keeps working. */
    fun disableFleet() {
        secretsStore.forgetFleet()
        tokenStore.clear()
        regionStore.clear()
        setup.disableFleet()
        resetProvisioning()
    }

    /**
     * After `setup.sh push-watch` stored Fleet credentials: turn Fleet mode on for that VIN and
     * drop the cached [Provisioned] so Settings shows Sign in / Pair the cloud key on next open.
     */
    fun onSecretsImported() {
        val fleet = secretsStore.fleet() ?: return
        setup.applyImportedFleet(fleet.vin, hasBleKey = secretsStore.importedBleKey() != null)
        resetProvisioning()
    }

    @Synchronized
    fun resetProvisioning() { provisioned = null }

    /**
     * Forgets the car: Setup state, the watch's BLE key, imported secrets, Fleet tokens, sessions, vehicle
     * key pins, the armed nearby command with its association, and the last snapshot. The key stays listed in the car until removed there (Controlli → Blocchi).
     */
    suspend fun removeCar() {
        val vins = setup.state.cars.mapNotNull { it.car.vin }
        secretsStore.forgetAll()
        tokenStore.clear()
        regionStore.clear()
        KeystoreEcdhKey.delete()
        vins.forEach { vin ->
            listOf("ble", "ble_keystore", "cloud").forEach { PrefsSessionCache(context, "${it}_$vin").clear() }
            PrefsVehicleKeyPins(context, vin).clear()
        }
        listOf("ble", "ble_keystore", "cloud").forEach { PrefsSessionCache(context, it).clear() }
        PrefsVehicleKeyPins(context).clear()
        nearby.forget()
        AndroidBleLink.forgetKnownCar(context)
        snapshots.clear()
        setup.removeCar()
        resetProvisioning()
        notifySurfaces()
    }

    /** Asks Tile and complications to redraw. [fromCache] skips the Tile's Bluetooth read. */
    fun notifySurfaces(fromCache: Boolean = true) {
        if (fromCache) cacheOnlyUntilMs = System.currentTimeMillis() + CACHE_ONLY_MS
        surfaceUpdaters.forEach { it(context) }
    }

    /** True for a short time after a car switch, so the Tile redraws the stored snapshot and does not connect. */
    fun surfacesFromCache(): Boolean = System.currentTimeMillis() < cacheOnlyUntilMs

    /** Registered by the Tile and complication services. */
    val surfaceUpdaters = mutableListOf<(Context) -> Unit>()

    inner class Provisioned(val vin: String) {
        private val pins = pinsFor(vin)
        /** Present only in Fleet mode with imported credentials; Bluetooth mode never reaches the Fleet API. */
        val fleet: FleetPieces? = secretsStore.fleet()?.takeIf { setup.state.fleetEnabled }?.let { FleetPieces(it, vin, pins) }
        // Bluetooth uses a BLE key, never the Cloud key: one imported from the Mac, else the watch's own.
        // The same key can be paired with more than one car; the session and the car's address are per car.
        val bleLink = secretsStore.importedBleKey()
            ?.let { AndroidBleLink(context, vin, it, sessionsFor("ble", vin), pins) }
            ?: AndroidBleLink(context, vin, KeystoreEcdhKey(), sessionsFor("ble_keystore", vin), pins)
        val router get() = ActiveCarCommands(
            setup,
            bleFor = { requested ->
                check(requested == vin) { "command aimed at a different car" }
                bleLink
            },
            cloudFor = { requested ->
                check(requested == vin) { "command aimed at a different car" }
                fleet?.cloudLink
            },
        ).router() ?: error("no active car")
        val refresher get() = StatusRefresher(
            bleLink, fleet?.cloudLink, meter, snapshots, onCarConfig = ::applyFleetConfig,
            onCloudError = { Diag.w("Fleet read failed: ${it.message}") },
        )

        private fun applyFleetConfig(config: FleetCarConfig) {
            if (setup.state.profile?.let { it.source == ProfileSource.FLEET && it.model == config.model && it.paint == config.paint && it.wheels == config.wheels } == true) return
            setup.applyFleetProfile(config.model, config.paint, config.wheels)
            notifySurfaces()
        }
    }

    /** Fleet mode with the user's own Developer app; the regional server is found after login. */
    inner class FleetPieces(val secrets: SecretsStore.Fleet, val vin: String, pins: PrefsVehicleKeyPins) {
        val oauth = OAuthClient(http, secrets.clientId, secrets.clientSecret, TeslaConfig.TOKEN_URL.toHttpUrl())
        val tokens = TokenProvider(tokenStore, oauth)
        val fleetApi = FleetApiClient(TeslaConfig.FLEET_REGIONAL_SERVERS.map { it.toHttpUrl() }, tokens, http, meter, regionStore)
        val cloudLink: CloudLink = object : CloudLink {
            override val vin = this@FleetPieces.vin
            override val commands =
                CommandExecutor(
                    vin, secrets.cloudKey, FleetTransport(fleetApi, vin), sessionsFor("cloud", vin),
                    pins = pins, trustedPins = true,
                )
            override val api = fleetApi
        }
    }

    private fun sessionsFor(transport: String, vin: String): PrefsSessionCache {
        adoptScopedPrefs(context, VehicleScope.legacySessionPrefs(transport), VehicleScope.sessionPrefs(transport, vin))
        return PrefsSessionCache(context, "${transport}_$vin")
    }

    private fun pinsFor(vin: String): PrefsVehicleKeyPins {
        adoptScopedPrefs(context, VehicleScope.LEGACY_PINS, VehicleScope.pinsPrefs(vin))
        return PrefsVehicleKeyPins(context, vin)
    }

    private companion object {
        const val CACHE_ONLY_MS = 10_000L
    }
}

/** Passed into a car switch so a mistake cannot reach Tesla. The switch does not call it. */
private object InactiveFleet : VehicleApi {
    override suspend fun vehicleState(vin: String): FleetResult<String> = FleetResult.Error(0, "car switch")
    override suspend fun vehicleData(vin: String): FleetResult<Snapshot> = FleetResult.Error(0, "car switch")
    override suspend fun wakeUp(vin: String): FleetResult<Unit> = FleetResult.Error(0, "car switch")
    override suspend fun listVehicles(): FleetResult<List<FleetVehicle>> = FleetResult.Error(0, "car switch")
}
