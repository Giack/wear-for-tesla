package dev.giack.teslawear.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import kotlinx.coroutines.delay
import dev.giack.teslawear.core.ClimateSeason
import dev.giack.teslawear.core.SeatCoolChoice
import dev.giack.teslawear.core.SeatHeatChoice
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.cabinOverheatModes
import dev.giack.teslawear.core.climateSeason
import dev.giack.teslawear.core.seatChoice
import dev.giack.teslawear.core.seatCommand
import dev.giack.teslawear.core.seatCoolChoice
import dev.giack.teslawear.core.showCabinOverheat
import dev.giack.teslawear.core.showSeatCoolers
import dev.giack.teslawear.core.showSeatHeaters
import dev.giack.teslawear.core.showSteeringWheelHeater
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import dev.giack.teslawear.R
import dev.giack.teslawear.confirm.ConfirmActivity
import dev.giack.teslawear.core.Armed
import dev.giack.teslawear.core.NearbyCommands
import dev.giack.teslawear.core.isNearbySafe
import dev.giack.teslawear.core.CommandSurface
import dev.giack.teslawear.core.ConfirmationMode
import dev.giack.teslawear.core.ConfirmationRouting
import dev.giack.teslawear.core.ConfirmationSettings
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.ToggleResolver
import dev.giack.teslawear.core.setup.CarModel
import dev.giack.teslawear.core.usage.BudgetLevel
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.protocol.VehicleCommand
import dev.giack.teslawear.graph
import dev.giack.teslawear.ui.theme.TeslaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    val controller = HomeController(
        refresh = { t -> graph.provisioned()?.refresher?.refresh(t) ?: graph.snapshots.load() },
        snapshot = { graph.snapshots.load() },
        save = { graph.snapshots.save(it) },
        refreshAfter = { follow, onUpdate ->
            graph.provisioned()?.refresher?.refresh(RefreshTrigger.AFTER_COMMAND, follow, onUpdate)
                ?: graph.snapshots.load()
        },
        execute = { cmd, p ->
            (graph.provisioned()?.router?.execute(cmd, p) ?: RouteOutcome.AuthRequired).also { Diag.i("App command $cmd → $it") }
        },
        carName = { graph.setup.state.activeName },
        usage = {
            graph.provisioned()?.fleet?.let { UsageInfo(graph.meter.estimateUsd(), graph.meter.budgetUsd(), graph.meter.level()) }
        },
        scope = viewModelScope,
    )
    private val _frames = MutableStateFlow<List<ImageBitmap>?>(null)
    val frames: StateFlow<List<ImageBitmap>?> = _frames
    val model get() = graph.setup.state.profile?.model

    fun open() = viewModelScope.launch {
        _frames.value = loadFrames()
        controller.open()
        if (fillMissingCarNames()) {
            controller.showCached()
            graph.notifySurfaces(fromCache = true)
        }
        if (_frames.value == null && graph.carImages.prepare(graph.secretsStore.renderOptions())) {
            _frames.value = loadFrames()
            graph.notifySurfaces()
        }
    }

    /**
     * A migrated install has the car but not the name Tesla shows. One vehicle-list read fills it in.
     * That call does not wake any car, and it does not replace the snapshot already on screen.
     */
    private suspend fun fillMissingCarNames(): Boolean {
        if (graph.namesAttempted) return false
        if (graph.setup.state.cars.none { it.displayName.isBlank() && it.car.vin != null }) return false
        val api = graph.provisioned()?.fleet?.takeIf { it.tokens.hasTokens }?.fleetApi ?: return false
        graph.namesAttempted = true
        val listed = runCatching { api.listVehicles() }.getOrNull() as? dev.giack.teslawear.core.fleet.FleetResult.Ok ?: return false
        graph.setup.mergeFleetList(listed.value)
        return true
    }

    fun showCached() = controller.showCached()
    /** The car profile may have changed (model, paint) while Settings was open: redraw the car. */
    fun reloadFrames() = viewModelScope.launch { _frames.value = loadFrames() }
    // Decoding renders or drawing the illustration takes too long for the main thread.
    private suspend fun loadFrames() = withContext(Dispatchers.Default) { graph.carImages.frames() }
    fun send(action: QuickAction) = viewModelScope.launch { controller.send(action); graph.notifySurfaces() }
    fun adjustTemp(delta: Float) = controller.adjustTemp(delta)
    fun adjustChargeLimit(steps: Int) = controller.adjustChargeLimit(steps)
    fun adjustChargingAmps(steps: Int) = controller.adjustChargingAmps(steps)
    fun confirmChargeLimit() = viewModelScope.launch { controller.confirmChargeLimit(); graph.notifySurfaces() }
    fun confirmChargingAmps() = viewModelScope.launch { controller.confirmChargingAmps(); graph.notifySurfaces() }
    fun toggleMaxDefrost() = viewModelScope.launch { controller.toggleMaxDefrost(); graph.notifySurfaces() }
    fun toggleSteeringWheelHeater() = viewModelScope.launch { controller.toggleSteeringWheelHeater(); graph.notifySurfaces() }
    fun cycleSeat(left: Boolean) = controller.cycleSeat(left)
    fun confirmSeat(left: Boolean) = viewModelScope.launch { controller.confirmSeat(left); graph.notifySurfaces() }
    fun selectClimateSeason(season: ClimateSeason?) = controller.selectClimateSeason(season)
    fun cycleSeatCooler(left: Boolean) = controller.cycleSeatCooler(left)
    fun confirmSeatCooler(left: Boolean) = viewModelScope.launch { controller.confirmSeatCooler(left); graph.notifySurfaces() }
    fun selectOverheat(mode: CabinOverheatMode) = controller.selectOverheat(mode)
    fun confirmOverheat() = viewModelScope.launch { controller.confirmOverheat(); graph.notifySurfaces() }
    fun selectKeeper(mode: ClimateKeeperMode) = controller.selectKeeper(mode)
    fun confirmKeeper() = viewModelScope.launch { controller.confirmKeeper(); graph.notifySurfaces() }
    fun refreshNow() = viewModelScope.launch { controller.refreshNow(); graph.notifySurfaces() }
    val confirmation: ConfirmationSettings get() = graph.confirmation.current()

    /** The command armed for when the car is near, if any. */
    val nearbyArmed: StateFlow<Armed?> get() = graph.nearby.store.state
    val nearbySupported: Boolean get() = graph.nearby.supported()
    fun cancelNearby() = graph.nearby.cancel()
}

@Composable
fun HomeScreen(vm: HomeViewModel, onOpenSetup: () -> Unit, onOpenFindCar: () -> Unit, onOpenVoice: () -> Unit) {
    val ui by vm.controller.ui.collectAsState()
    val frames by vm.frames.collectAsState()
    HomeContent(
        ui = ui,
        frames = frames,
        model = vm.model,
        nearbySupported = vm.nearbySupported,
        nearbyArmed = vm.nearbyArmed,
        confirmation = vm.confirmation,
        onOpenSetup = onOpenSetup,
        onRefresh = { vm.refreshNow() },
        onSend = { vm.send(it) },
        onAdjustTemp = vm::adjustTemp,
        onAdjustChargeLimit = vm::adjustChargeLimit,
        onAdjustChargingAmps = vm::adjustChargingAmps,
        onConfirmChargeLimit = vm::confirmChargeLimit,
        onConfirmChargingAmps = vm::confirmChargingAmps,
        onToggleMaxDefrost = vm::toggleMaxDefrost,
        onToggleSteeringWheel = vm::toggleSteeringWheelHeater,
        onCycleSeat = vm::cycleSeat,
        onConfirmSeat = vm::confirmSeat,
        onSelectClimateSeason = vm::selectClimateSeason,
        onCycleSeatCooler = vm::cycleSeatCooler,
        onConfirmSeatCooler = vm::confirmSeatCooler,
        onSelectOverheat = vm::selectOverheat,
        onConfirmOverheat = vm::confirmOverheat,
        onSelectKeeper = vm::selectKeeper,
        onConfirmKeeper = vm::confirmKeeper,
        onCancelNearby = { vm.cancelNearby() },
        onOpenFindCar = onOpenFindCar,
        onOpenVoice = onOpenVoice,
    )
}

/**
 * Home without the view model, so a screenshot test can draw sample data.
 * [now] is the clock command labels are resolved against. The production screen uses the current time.
 */
@Composable
internal fun HomeContent(
    ui: HomeUi,
    frames: List<ImageBitmap>?,
    model: CarModel?,
    nearbySupported: Boolean,
    nearbyArmed: StateFlow<Armed?>,
    confirmation: ConfirmationSettings = ConfirmationSettings.DEFAULT,
    onOpenSetup: () -> Unit,
    onRefresh: () -> Unit,
    onSend: (QuickAction) -> Unit,
    onAdjustTemp: (Float) -> Unit,
    onAdjustChargeLimit: (Int) -> Unit,
    onAdjustChargingAmps: (Int) -> Unit,
    onConfirmChargeLimit: () -> Unit,
    onConfirmChargingAmps: () -> Unit,
    onToggleMaxDefrost: () -> Unit,
    onToggleSteeringWheel: () -> Unit,
    onCycleSeat: (Boolean) -> Unit,
    onConfirmSeat: (Boolean) -> Unit,
    onSelectKeeper: (ClimateKeeperMode) -> Unit,
    onConfirmKeeper: () -> Unit,
    onCancelNearby: () -> Unit,
    onOpenFindCar: () -> Unit,
    onOpenVoice: () -> Unit,
    now: Long = System.currentTimeMillis(),
    onSelectClimateSeason: (ClimateSeason?) -> Unit = {},
    onCycleSeatCooler: (Boolean) -> Unit = {},
    onConfirmSeatCooler: (Boolean) -> Unit = {},
    onSelectOverheat: (CabinOverheatMode) -> Unit = {},
    onConfirmOverheat: () -> Unit = {},
) {
    val s = ui.snapshot
    val state = rememberTransformingLazyColumnState()
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    fun label(a: QuickAction) = commandText(ToggleResolver.resolve(a, s, now).command).resolve(resources)
    fun hold(a: QuickAction): Boolean {
        val resolved = ToggleResolver.resolve(a, s, now).command
        return ConfirmationRouting.forQuickAction(CommandSurface.HOME, a, resolved, confirmation) == ConfirmationMode.HOLD
    }

    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(dev.giack.teslawear.R.drawable.ic_brand), contentDescription = null,
                    modifier = Modifier.height(16.dp),
                )
            }
            val shownName = ui.carName
            if (!shownName.isNullOrBlank()) {
                item {
                    Text(shownName, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
            item {
                Text(ui.statusLine?.string() ?: stringResource(modelName(model)).uppercase(), fontSize = 11.sp,
                    color = TeslaColors.Muted, letterSpacing = 1.sp)
            }
            ui.connection?.let { connection ->
                item {
                    val spoken = stringResource(R.string.connection_description, connection.string())
                    Text(
                        connection.string(),
                        fontSize = 11.sp,
                        color = TeslaColors.Accent,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(0.84f).semantics { contentDescription = spoken },
                    )
                }
            }
            item { CarView(frames, Modifier.fillMaxWidth(0.82f).height(64.dp)) }
            item {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s?.batteryPct?.let { "$it%" } ?: "--", fontSize = 30.sp, fontWeight = FontWeight.ExtraLight)
                    Text(s?.rangeKm?.let { "$it km" } ?: "", fontSize = 13.sp, color = TeslaColors.Muted,
                        modifier = Modifier.padding(bottom = 5.dp))
                }
            }
            item { BatteryBar(s?.batteryPct, s?.chargeLimitPct) }
            ui.chargeLine?.let { line ->
                item { Text(line.string(), fontSize = 11.sp, color = TeslaColors.Muted, textAlign = TextAlign.Center, maxLines = 1) }
            }
            if (ui.showChargeControls) {
                item {
                    ChargeControls(
                        limitPct = s?.chargeLimitPct,
                        pendingLimit = ui.pendingChargeLimit,
                        amps = s?.chargingAmps,
                        pendingAmps = ui.pendingChargingAmps,
                        busy = ui.busy,
                        onAdjustLimit = onAdjustChargeLimit,
                        onAdjustAmps = onAdjustChargingAmps,
                        onConfirmLimit = onConfirmChargeLimit,
                        onConfirmAmps = onConfirmChargingAmps,
                    )
                }
            }
            item {
                // One fixed-height slot for progress and errors, else the refresh button: a message
                // appearing never shifts the controls below while the user is tapping them.
                Box(Modifier.fillMaxWidth(0.8f).height(36.dp), contentAlignment = Alignment.Center) {
                    val m = ui.message
                    if (m != null) {
                        Text(m.string(), fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2,
                            color = if (ui.messageIsError) TeslaColors.Red else TeslaColors.Muted)
                    } else {
                        // Reads never wake the car on their own; this is how the user asks for fresh data.
                        TextButton(onClick = onRefresh, enabled = !ui.busy, modifier = Modifier.fillMaxWidth().height(32.dp)) {
                            Text(stringResource(R.string.home_refresh), fontSize = 12.sp, maxLines = 1, color = TeslaColors.Muted)
                        }
                    }
                }
            }
            item {
                val voiceDescription = stringResource(R.string.voice_open)
                FilledTonalIconButton(
                    onClick = onOpenVoice,
                    modifier = Modifier.padding(top = 6.dp).size(48.dp).semantics { contentDescription = voiceDescription },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = TeslaColors.Chip),
                ) {
                    Image(painterResource(R.drawable.ic_mic), contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            item { ActionGrid(listOf(QuickAction.LOCK, QuickAction.FRUNK, QuickAction.TRUNK), s, ui.busy, onSend, ::label, ::hold) }
            if (nearbySupported) item { NearbySection(nearbyArmed, onCancelNearby, s, now) }
            item { ClimateSection(s, ui.pendingTemp, ui.busy, onAdjustTemp, onSend, hold(QuickAction.CLIMATE)) }
            item {
                val autoSeason = s.climateSeason()
                val shownSeason = ui.climateSeasonOverride ?: autoSeason
                val hasOverride = ui.climateSeasonOverride != null
                when (shownSeason) {
                    ClimateSeason.COLD -> WinterClimateControls(
                        s = s,
                        busy = ui.busy,
                        pendingSeatLeft = ui.pendingSeatLeft,
                        pendingSeatRight = ui.pendingSeatRight,
                        onToggleMaxDefrost = onToggleMaxDefrost,
                        onToggleSteeringWheel = onToggleSteeringWheel,
                        onCycleSeat = onCycleSeat,
                        onConfirmSeat = onConfirmSeat,
                        footer = {
                            ClimateSeasonFooter(
                                switchLabel = stringResource(R.string.climate_mode_hot),
                                onSwitch = { onSelectClimateSeason(ClimateSeason.HOT) },
                                onHide = if (hasOverride) ({ onSelectClimateSeason(null) }) else null,
                            )
                        },
                    )
                    ClimateSeason.HOT -> SummerClimateControls(
                        s = s,
                        busy = ui.busy,
                        pendingCoolLeft = ui.pendingCoolLeft,
                        pendingCoolRight = ui.pendingCoolRight,
                        pendingOverheat = ui.pendingOverheat,
                        onToggleWindows = { onSend(QuickAction.WINDOWS) },
                        onCycleCooler = onCycleSeatCooler,
                        onConfirmCooler = onConfirmSeatCooler,
                        onSelectOverheat = onSelectOverheat,
                        onConfirmOverheat = onConfirmOverheat,
                        footer = {
                            ClimateSeasonFooter(
                                switchLabel = stringResource(R.string.climate_mode_cold),
                                onSwitch = { onSelectClimateSeason(ClimateSeason.COLD) },
                                onHide = if (hasOverride) ({ onSelectClimateSeason(null) }) else null,
                            )
                        },
                    )
                    ClimateSeason.MILD -> MildClimateChip(
                        onShowCold = { onSelectClimateSeason(ClimateSeason.COLD) },
                        onShowHot = { onSelectClimateSeason(ClimateSeason.HOT) },
                    )
                }
            }
            item {
                ClimateKeeperControls(
                    selected = ui.pendingKeeper ?: s?.climateKeeper,
                    confirm = ui.pendingKeeper?.let { commandText(VehicleCommand.SetClimateKeeper(it)).string() },
                    busy = ui.busy,
                    onSelect = onSelectKeeper,
                    onConfirm = onConfirmKeeper,
                )
            }
            item { ActionGrid(listOf(QuickAction.CHARGE_PORT, QuickAction.WINDOWS), s, ui.busy, onSend, ::label, ::hold) }
            item { ActionGrid(listOf(QuickAction.LIGHTS, QuickAction.HORN), s, ui.busy, onSend, ::label, ::hold) }
            item { ActionGrid(listOf(QuickAction.SENTRY, QuickAction.CHARGING, QuickAction.UNLATCH_DOOR), s, ui.busy, onSend, ::label, ::hold) }
            if (!ui.fleetMode) {
                item {
                    Text(
                        stringResource(R.string.door_needs_fleet), fontSize = 10.sp, color = TeslaColors.Amber,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(0.84f).padding(top = 2.dp),
                    )
                }
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
                    ui.updated?.let { Text(it.string(), fontSize = 10.sp, color = TeslaColors.Muted) }
                    ui.usageText?.let { usage -> Text(usage.string(), fontSize = 10.sp, color = when (ui.usageTone) {
                        BudgetLevel.OK -> TeslaColors.Muted
                        BudgetLevel.WARN -> TeslaColors.Amber
                        BudgetLevel.EXHAUSTED -> TeslaColors.Red
                    }) }
                }
            }
            item {
                TextButton(
                    onClick = onOpenFindCar,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.84f),
                ) {
                    Text(stringResource(R.string.find_car_open), fontSize = 13.sp, maxLines = 1)
                }
            }
            item {
                androidx.wear.compose.material3.FilledTonalIconButton(
                    onClick = onOpenSetup,
                    modifier = Modifier.padding(top = 8.dp).size(52.dp),
                ) {
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(dev.giack.teslawear.R.drawable.ic_settings), contentDescription = stringResource(R.string.home_settings),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionGrid(
    actions: List<QuickAction>, s: dev.giack.teslawear.core.Snapshot?, busy: Boolean, onSend: (QuickAction) -> Unit, label: (QuickAction) -> String,
    hold: (QuickAction) -> Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        actions.forEach { a ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CommandActionButton(iconFor(a, s), label(a), active = actionActive(a, s), hold = hold(a), size = 52.dp, enabled = !busy) { onSend(a) }
                Text(
                    stringResource(actionName(a)), fontSize = 11.sp, color = TeslaColors.Muted, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.width(64.dp).padding(top = 3.dp),
                )
            }
        }
    }
}

/**
 * "When nearby": opens the confirmation in arm mode for frunk, trunk, lock (when it would lock) and
 * unlock (when the car is known locked). Shows the armed command with the minutes left and a one-tap cancel.
 * Unlock is the same hold as the others, with a warning that the doors open in Bluetooth range.
 */
@Composable
internal fun NearbySection(armedFlow: StateFlow<Armed?>, onCancel: () -> Unit, s: Snapshot?, now: Long) {
    val context = LocalContext.current
    val armed by armedFlow.collectAsState()
    // A clock that ticks only while something is armed and this screen is shown: the chip counts down
    // and goes away at the deadline. Nothing runs in the background for it.
    val clock by produceState(System.currentTimeMillis(), armed) {
        while (true) {
            value = System.currentTimeMillis()
            val deadline = armed?.deadlineMs ?: break
            if (value > deadline) break
            delay(minOf(TICK_MS, deadline - value + 1))
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
        val current = armed?.takeIf { clock <= it.deadlineMs }
        val command = current?.let { NearbyCommands.command(it.code) }
        if (current != null && command != null) {
            Text(
                stringResource(R.string.nearby_armed_left, commandText(command).string(), current.minutesLeft(clock)),
                fontSize = 12.sp, color = TeslaColors.Ink, textAlign = TextAlign.Center, maxLines = 2,
                modifier = Modifier.fillMaxWidth(0.8f).background(TeslaColors.Accent, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            val cancelDescription = stringResource(R.string.nearby_cancel_description)
            TextButton(
                onClick = onCancel,
                modifier = Modifier.padding(top = 2.dp).height(48.dp).semantics { contentDescription = cancelDescription },
            ) {
                Text(stringResource(R.string.nearby_cancel), fontSize = 13.sp, maxLines = 1, color = TeslaColors.Red)
            }
        }
        Text(stringResource(R.string.nearby_arm), fontSize = 11.sp, color = TeslaColors.Muted)
        val offersUnlock = listOf(QuickAction.FRUNK, QuickAction.TRUNK, QuickAction.LOCK).any { action ->
            ToggleResolver.resolve(action, s, now).command == VehicleCommand.Unlock
        }
        if (command == VehicleCommand.Unlock || offersUnlock) {
            Text(
                stringResource(R.string.nearby_unlock_warning),
                fontSize = 10.sp, color = TeslaColors.Amber, textAlign = TextAlign.Center, maxLines = 3,
                modifier = Modifier.fillMaxWidth(0.86f).padding(top = 2.dp, start = 8.dp, end = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            listOf(QuickAction.FRUNK, QuickAction.TRUNK, QuickAction.LOCK).forEach { a ->
                val resolved = ToggleResolver.resolve(a, s, now).command
                if (!resolved.isNearbySafe()) return@forEach
                val description = stringResource(R.string.nearby_arm_description, commandText(resolved).string())
                // The same stopwatch badge as the arm hold on the confirmation screen.
                Box {
                    FilledTonalIconButton(
                        onClick = { context.startActivity(ConfirmActivity.intent(context, a, arm = true)) },
                        modifier = Modifier.size(48.dp).semantics { this.contentDescription = description },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = TeslaColors.Chip),
                    ) {
                        Image(painterResource(iconFor(a, s)), contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                    Image(
                        painterResource(R.drawable.ic_timer), contentDescription = null,
                        modifier = Modifier.align(Alignment.TopEnd).size(16.dp).background(TeslaColors.Accent, CircleShape).padding(2.dp),
                    )
                }
            }
        }
    }
}

private const val TICK_MS = 15_000L

@Composable
private fun BatteryBar(pct: Int?, limitPct: Int?) {
    val width = 110.dp
    Box(Modifier.width(width).height(7.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(TeslaColors.Chip, RoundedCornerShape(2.dp))) {
            Box(Modifier.fillMaxWidth((pct ?: 0) / 100f).height(3.dp).background(TeslaColors.Green, RoundedCornerShape(2.dp)))
        }
        // A tick where the charge limit is: the bar fills up to it while charging.
        limitPct?.coerceIn(0, 100)?.let { limit ->
            Box(Modifier.padding(start = (width * (limit / 100f) - 1.dp).coerceAtLeast(0.dp)).width(2.dp).height(7.dp).background(TeslaColors.Muted))
        }
    }
}

/**
 * Cabin temperature and climate on/off. Opening this card never sends a command
 * and never wakes the car: holds do that, matching the other climate actions.
 */
@Composable
internal fun ClimateSection(s: Snapshot?, pending: Float?, busy: Boolean, onAdjustTemp: (Float) -> Unit, onSend: (QuickAction) -> Unit, holdClimate: Boolean = true) {
    val on = s?.climateOn
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(0.86f)
            .background(TeslaColors.Chip.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(vertical = 10.dp),
    ) {
        Text(
            stringResource(when (on) { true -> R.string.climate_title_on; false -> R.string.climate_title_off; null -> R.string.climate_title }),
            fontSize = 11.sp, letterSpacing = 1.sp, color = if (on == true) TeslaColors.Accent else TeslaColors.Muted,
        )
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(s?.insideTempC?.let { temperatureText(it).string() } ?: "--", fontSize = 26.sp, fontWeight = FontWeight.ExtraLight)
            Text(stringResource(R.string.climate_inside), fontSize = 11.sp, color = TeslaColors.Muted, modifier = Modifier.padding(bottom = 5.dp))
        }
        s?.outsideTempC?.let { outside ->
            Text(
                stringResource(R.string.climate_outside, temperatureText(outside).string()),
                fontSize = 10.sp,
                color = TeslaColors.Muted,
            )
        }
        val target = pending ?: s?.setTempC ?: HomeController.DEFAULT_TEMP
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 4.dp)) {
            TempStepButton("−", stringResource(R.string.climate_lower)) { onAdjustTemp(-0.5f) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(56.dp)) {
                Text(temperatureText(target).string(), fontSize = 18.sp, maxLines = 1,
                    color = if (pending != null) TeslaColors.Accent else TeslaColors.Ink)
                Text(stringResource(R.string.climate_set), fontSize = 10.sp, color = TeslaColors.Muted)
            }
            TempStepButton("+", stringResource(R.string.climate_raise)) { onAdjustTemp(+0.5f) }
        }
        // Climate on/off lives here, next to the temperatures it controls.
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 4.dp)) {
            CommandActionButton(
                iconFor(QuickAction.CLIMATE),
                stringResource(if (on == true) R.string.command_climate_off else R.string.command_climate_on),
                active = on == true, hold = holdClimate, size = 52.dp, enabled = !busy,
            ) { onSend(QuickAction.CLIMATE) }
            Text(stringResource(if (on == true) R.string.climate_turn_off else R.string.climate_turn_on), fontSize = 11.sp, color = TeslaColors.Muted, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/**
 * Winter climate: max defrost, heated wheel, front seats.
 * A separate list item so the round screen can scroll to it. Opening Home never sends these commands.
 */
@Composable
internal fun WinterClimateControls(
    s: Snapshot?,
    busy: Boolean,
    pendingSeatLeft: SeatHeatChoice?,
    pendingSeatRight: SeatHeatChoice?,
    onToggleMaxDefrost: () -> Unit,
    onToggleSteeringWheel: () -> Unit,
    onCycleSeat: (Boolean) -> Unit,
    onConfirmSeat: (Boolean) -> Unit,
    footer: (@Composable () -> Unit)? = null,
) {
    val defrostOn = s?.maxDefrostOn == true
    val wheelOn = s?.steeringWheelHeater == true
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth(0.90f)
            .background(TeslaColors.Chip.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(vertical = 8.dp),
    ) {
        Text(stringResource(R.string.climate_winter), fontSize = 10.sp, letterSpacing = 1.sp, color = TeslaColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
            WinterHold(
                icon = R.drawable.ic_defrost,
                label = stringResource(if (defrostOn) R.string.command_defrost_off else R.string.command_defrost_on),
                caption = stringResource(R.string.climate_defrost),
                active = defrostOn,
                enabled = !busy,
                onConfirmed = onToggleMaxDefrost,
            )
            if (s.showSteeringWheelHeater()) {
                WinterHold(
                    icon = R.drawable.ic_wheel,
                    label = stringResource(if (wheelOn) R.string.command_wheel_off else R.string.command_wheel_on),
                    caption = stringResource(R.string.climate_wheel),
                    active = wheelOn,
                    enabled = !busy,
                    onConfirmed = onToggleSteeringWheel,
                )
            }
        }
        if (s.showSeatHeaters()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp).fillMaxWidth(0.94f),
            ) {
                SeatChip(
                    heading = stringResource(R.string.climate_seat_driver),
                    shown = pendingSeatLeft ?: s.seatChoice(left = true),
                    pending = pendingSeatLeft != null,
                    confirm = pendingSeatLeft?.let { commandText(seatCommandForLabel(true, it)).string() },
                    busy = busy,
                    onCycle = { onCycleSeat(true) },
                    onConfirm = { onConfirmSeat(true) },
                    modifier = Modifier.weight(1f),
                )
                SeatChip(
                    heading = stringResource(R.string.climate_seat_passenger),
                    shown = pendingSeatRight ?: s.seatChoice(left = false),
                    pending = pendingSeatRight != null,
                    confirm = pendingSeatRight?.let { commandText(seatCommandForLabel(false, it)).string() },
                    busy = busy,
                    onCycle = { onCycleSeat(false) },
                    onConfirm = { onConfirmSeat(false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        footer?.invoke()
    }
}

/**
 * Cooling climate: vent/close windows, ventilated front seats (when supported),
 * and Cabin Overheat Protection (when allowed). Opening Home never sends these commands.
 */
@Composable
internal fun SummerClimateControls(
    s: Snapshot?,
    busy: Boolean,
    pendingCoolLeft: SeatCoolChoice?,
    pendingCoolRight: SeatCoolChoice?,
    pendingOverheat: CabinOverheatMode?,
    onToggleWindows: () -> Unit,
    onCycleCooler: (Boolean) -> Unit,
    onConfirmCooler: (Boolean) -> Unit,
    onSelectOverheat: (CabinOverheatMode) -> Unit,
    onConfirmOverheat: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
) {
    val windowsOpen = s?.windowsOpen == true
    val selectedOverheat = pendingOverheat ?: s?.cabinOverheatProtection
    val overheatConfirm = pendingOverheat?.let { commandText(VehicleCommand.SetCabinOverheatProtection(it)).string() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth(0.90f)
            .background(TeslaColors.Chip.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(vertical = 8.dp),
    ) {
        Text(stringResource(R.string.climate_summer), fontSize = 10.sp, letterSpacing = 1.sp, color = TeslaColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
            WinterHold(
                icon = R.drawable.ic_vent,
                label = stringResource(if (windowsOpen) R.string.command_close_windows else R.string.command_vent_windows),
                caption = stringResource(if (windowsOpen) R.string.climate_close_windows else R.string.climate_vent),
                active = windowsOpen,
                enabled = !busy,
                onConfirmed = onToggleWindows,
            )
        }
        if (s.showSeatCoolers()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp).fillMaxWidth(0.94f),
            ) {
                SeatCoolChip(
                    heading = stringResource(R.string.climate_seat_driver),
                    shown = pendingCoolLeft ?: s.seatCoolChoice(left = true),
                    pending = pendingCoolLeft != null,
                    confirm = pendingCoolLeft?.let { commandText(VehicleCommand.SetSeatCooler(true, it.level)).string() },
                    busy = busy,
                    onCycle = { onCycleCooler(true) },
                    onConfirm = { onConfirmCooler(true) },
                    modifier = Modifier.weight(1f),
                )
                SeatCoolChip(
                    heading = stringResource(R.string.climate_seat_passenger),
                    shown = pendingCoolRight ?: s.seatCoolChoice(left = false),
                    pending = pendingCoolRight != null,
                    confirm = pendingCoolRight?.let { commandText(VehicleCommand.SetSeatCooler(false, it.level)).string() },
                    busy = busy,
                    onCycle = { onCycleCooler(false) },
                    onConfirm = { onConfirmCooler(false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (s.showCabinOverheat()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 6.dp)) {
                Text(stringResource(R.string.climate_overheat), fontSize = 10.sp, color = TeslaColors.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                    s.cabinOverheatModes().forEach { mode ->
                        OverheatChip(mode, selectedOverheat == mode, busy, onSelectOverheat)
                    }
                }
                if (overheatConfirm != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        HoldToConfirmButton(R.drawable.ic_check, overheatConfirm, active = true, size = 28.dp, enabled = !busy, onConfirmed = onConfirmOverheat)
                        Text(stringResource(R.string.charge_hold_to_set), fontSize = 11.sp, color = TeslaColors.Accent, maxLines = 1)
                    }
                }
            }
        }
        footer?.invoke()
    }
}

@Composable
private fun SeatCoolChip(
    heading: String,
    shown: SeatCoolChoice,
    pending: Boolean,
    confirm: String?,
    busy: Boolean,
    onCycle: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cycleLabel = stringResource(R.string.climate_seat_cool_cycle, heading)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = modifier,
    ) {
        Text(heading, fontSize = 10.sp, color = TeslaColors.Muted, maxLines = 1)
        Text(
            seatCoolChoiceText(shown),
            fontSize = 13.sp,
            color = if (pending) TeslaColors.Accent else TeslaColors.Ink,
            modifier = Modifier
                .background(TeslaColors.Chip, RoundedCornerShape(12.dp))
                .clickable(enabled = !busy, onClick = onCycle)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .semantics { contentDescription = cycleLabel },
        )
        if (confirm != null) {
            HoldToConfirmButton(R.drawable.ic_check, confirm, active = true, size = 28.dp, enabled = !busy, onConfirmed = onConfirm)
        }
    }
}

@Composable
private fun seatCoolChoiceText(choice: SeatCoolChoice): String = stringResource(
    when (choice) {
        SeatCoolChoice.OFF -> R.string.climate_seat_off
        SeatCoolChoice.LOW -> R.string.climate_seat_low
        SeatCoolChoice.MED -> R.string.climate_seat_med
        SeatCoolChoice.HIGH -> R.string.climate_seat_high
    },
)

@Composable
private fun OverheatChip(
    mode: CabinOverheatMode,
    selected: Boolean,
    busy: Boolean,
    onSelect: (CabinOverheatMode) -> Unit,
) {
    val label = stringResource(overheatLabel(mode))
    Text(
        label,
        fontSize = 11.sp,
        color = if (selected) TeslaColors.Ink else TeslaColors.Muted,
        modifier = Modifier
            .background(if (selected) TeslaColors.Accent else TeslaColors.Chip, RoundedCornerShape(12.dp))
            .clickable(enabled = !busy) { onSelect(mode) }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = label },
    )
}

@Composable
internal fun MildClimateChip(onShowCold: () -> Unit, onShowHot: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth(0.76f)
            .background(TeslaColors.Chip.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        SeasonPill(stringResource(R.string.climate_mode_cold), onShowCold)
        SeasonPill(stringResource(R.string.climate_mode_hot), onShowHot)
    }
}

@Composable
private fun ClimateSeasonFooter(switchLabel: String, onSwitch: () -> Unit, onHide: (() -> Unit)?) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.padding(top = 6.dp),
    ) {
        Text(
            switchLabel,
            fontSize = 10.sp,
            color = TeslaColors.Muted,
            modifier = Modifier
                .clickable(onClick = onSwitch)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        if (onHide != null) {
            Text(
                stringResource(R.string.climate_mode_hide),
                fontSize = 10.sp,
                color = TeslaColors.Muted,
                modifier = Modifier
                    .clickable(onClick = onHide)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun SeasonPill(label: String, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 11.sp,
        color = TeslaColors.Ink,
        modifier = Modifier
            .background(TeslaColors.Chip, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Climate Keeper: Off, Keep, Dog, Camp. Tap selects; hold sends. Opening Home never sends this. */
@Composable
internal fun ClimateKeeperControls(
    selected: ClimateKeeperMode?,
    confirm: String?,
    busy: Boolean,
    onSelect: (ClimateKeeperMode) -> Unit,
    onConfirm: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth(0.90f)
            .background(TeslaColors.Chip.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(vertical = 8.dp),
    ) {
        KeeperRow(
            selected = selected,
            confirm = confirm,
            busy = busy,
            onSelect = onSelect,
            onConfirm = onConfirm,
        )
    }
}

private fun seatCommandForLabel(left: Boolean, choice: SeatHeatChoice) = seatCommand(left, choice)

@Composable
private fun WinterHold(
    icon: Int,
    label: String,
    caption: String,
    active: Boolean,
    enabled: Boolean,
    onConfirmed: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HoldToConfirmButton(icon, label, active = active, size = 40.dp, enabled = enabled, onConfirmed = onConfirmed)
        Text(caption, fontSize = 10.sp, color = TeslaColors.Muted, maxLines = 1, modifier = Modifier.padding(top = 2.dp).width(64.dp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun SeatChip(
    heading: String,
    shown: SeatHeatChoice,
    pending: Boolean,
    confirm: String?,
    busy: Boolean,
    onCycle: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cycleLabel = stringResource(R.string.climate_seat_cycle, heading)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = modifier,
    ) {
        Text(heading, fontSize = 10.sp, color = TeslaColors.Muted, maxLines = 1)
        Text(
            seatChoiceText(shown),
            fontSize = 13.sp,
            color = if (pending) TeslaColors.Accent else TeslaColors.Ink,
            modifier = Modifier
                .background(TeslaColors.Chip, RoundedCornerShape(12.dp))
                .clickable(enabled = !busy, onClick = onCycle)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .semantics { contentDescription = cycleLabel },
        )
        if (confirm != null) {
            HoldToConfirmButton(R.drawable.ic_check, confirm, active = true, size = 28.dp, enabled = !busy, onConfirmed = onConfirm)
        }
    }
}

@Composable
private fun KeeperRow(
    selected: ClimateKeeperMode?,
    confirm: String?,
    busy: Boolean,
    onSelect: (ClimateKeeperMode) -> Unit,
    onConfirm: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 4.dp)) {
        Text(stringResource(R.string.climate_keeper), fontSize = 10.sp, color = TeslaColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 2.dp)) {
            listOf(ClimateKeeperMode.OFF, ClimateKeeperMode.KEEP, ClimateKeeperMode.DOG, ClimateKeeperMode.CAMP).forEach { mode ->
                KeeperChip(mode, selected == mode, busy, onSelect)
            }
        }
        if (confirm != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 2.dp)) {
                HoldToConfirmButton(R.drawable.ic_check, confirm, active = true, size = 28.dp, enabled = !busy, onConfirmed = onConfirm)
                Text(stringResource(R.string.charge_hold_to_set), fontSize = 11.sp, color = TeslaColors.Accent, maxLines = 1)
            }
        }
    }
}

@Composable
private fun KeeperChip(
    mode: ClimateKeeperMode,
    selected: Boolean,
    busy: Boolean,
    onSelect: (ClimateKeeperMode) -> Unit,
) {
    val label = stringResource(keeperLabel(mode))
    Text(
        label,
        fontSize = 11.sp,
        color = if (selected) TeslaColors.Ink else TeslaColors.Muted,
        modifier = Modifier
            .background(if (selected) TeslaColors.Accent else TeslaColors.Chip, RoundedCornerShape(12.dp))
            .clickable(enabled = !busy) { onSelect(mode) }
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun seatChoiceText(choice: SeatHeatChoice): String = stringResource(
    when (choice) {
        SeatHeatChoice.OFF -> R.string.climate_seat_off
        SeatHeatChoice.LOW -> R.string.climate_seat_low
        SeatHeatChoice.MED -> R.string.climate_seat_med
        SeatHeatChoice.HIGH -> R.string.climate_seat_high
        SeatHeatChoice.AUTO -> R.string.climate_seat_auto
    },
)

/**
 * Charge limit and charging current, shown under the battery only while the car is charging.
 * + and − only change the number. The check is a hold: the car is commanded, and woken if it is
 * asleep, only after that hold.
 */
@Composable
internal fun ChargeControls(
    limitPct: Int?,
    pendingLimit: Int?,
    amps: Int?,
    pendingAmps: Int?,
    busy: Boolean,
    onAdjustLimit: (Int) -> Unit,
    onAdjustAmps: (Int) -> Unit,
    onConfirmLimit: () -> Unit,
    onConfirmAmps: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(top = 2.dp)
            .fillMaxWidth(0.92f)
            .background(TeslaColors.Chip.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(vertical = 4.dp),
    ) {
        ChargeSetting(
            heading = stringResource(R.string.charge_limit_heading),
            value = (pendingLimit ?: limitPct)?.let { stringResource(R.string.charge_percent_value, it) },
            pending = pendingLimit != null,
            lower = stringResource(R.string.charge_limit_lower),
            raise = stringResource(R.string.charge_limit_raise),
            confirm = pendingLimit?.let { commandText(VehicleCommand.SetChargeLimit(it)).string() },
            busy = busy,
            onLower = { onAdjustLimit(-1) },
            onRaise = { onAdjustLimit(1) },
            onConfirm = onConfirmLimit,
        )
        ChargeSetting(
            heading = stringResource(R.string.charge_amps_heading),
            value = (pendingAmps ?: amps)?.let { stringResource(R.string.charge_amps_value, it) },
            pending = pendingAmps != null,
            lower = stringResource(R.string.charge_amps_lower),
            raise = stringResource(R.string.charge_amps_raise),
            confirm = pendingAmps?.let { commandText(VehicleCommand.SetChargingAmps(it)).string() },
            busy = busy,
            onLower = { onAdjustAmps(-1) },
            onRaise = { onAdjustAmps(1) },
            onConfirm = onConfirmAmps,
        )
    }
}

@Composable
private fun ChargeSetting(
    heading: String,
    value: String?,
    pending: Boolean,
    lower: String,
    raise: String,
    confirm: String?,
    busy: Boolean,
    onLower: () -> Unit,
    onRaise: () -> Unit,
    onConfirm: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 1.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TempStepButton("−", lower, enabled = !busy, size = 40.dp, onClick = onLower)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(58.dp)) {
                Text(
                    value ?: "--",
                    fontSize = 16.sp,
                    maxLines = 1,
                    color = if (pending) TeslaColors.Accent else TeslaColors.Ink,
                )
                Text(heading, fontSize = 10.sp, color = TeslaColors.Muted, maxLines = 1)
            }
            TempStepButton("+", raise, enabled = !busy, size = 40.dp, onClick = onRaise)
        }
        if (confirm != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HoldToConfirmButton(
                    R.drawable.ic_check, confirm, active = true, size = 36.dp, enabled = !busy, onConfirmed = onConfirm,
                )
                Text(stringResource(R.string.charge_hold_to_set), fontSize = 11.sp, color = TeslaColors.Accent, maxLines = 1)
            }
        }
    }
}

/** Large round ± target: small glyph buttons were easy to miss and the miss scrolled the list instead. */
@Composable
private fun TempStepButton(
    glyph: String,
    description: String,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    onClick: () -> Unit,
) {
    androidx.wear.compose.material3.FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size).semantics { contentDescription = description },
    ) {
        Text(glyph, fontSize = 24.sp, fontWeight = FontWeight.Light)
    }
}
