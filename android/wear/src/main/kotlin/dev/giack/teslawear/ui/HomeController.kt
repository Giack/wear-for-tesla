package dev.giack.teslawear.ui

import dev.giack.teslawear.R
import dev.giack.teslawear.core.Age
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ChargeAdjust
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.connectionStatus
import dev.giack.teslawear.core.CommandFollowUp
import dev.giack.teslawear.core.Progress
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.ClimateSeason
import dev.giack.teslawear.core.SeatCoolChoice
import dev.giack.teslawear.core.SeatHeatChoice
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.autoSeatSupported
import dev.giack.teslawear.core.chargeInfo
import dev.giack.teslawear.core.seatChoice
import dev.giack.teslawear.core.seatCommand
import dev.giack.teslawear.core.seatCoolChoice
import dev.giack.teslawear.core.showCabinOverheat
import dev.giack.teslawear.core.showSeatCoolers
import dev.giack.teslawear.core.showSeatHeaters
import dev.giack.teslawear.core.showSteeringWheelHeater
import dev.giack.teslawear.core.ToggleResolver
import dev.giack.teslawear.core.afterOutcome
import dev.giack.teslawear.core.stateCode
import dev.giack.teslawear.protocol.CabinOverheatMode
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.core.fleet.AuthRequiredException
import dev.giack.teslawear.core.usage.BudgetLevel
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.VehicleCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class HomeUi(
    val snapshot: Snapshot? = null,
    /** e.g. LOCKED · CHARGING; null when nothing is known. */
    val statusLine: UiText? = null,
    /** Charge limit, and while charging when it should be reached. */
    val chargeLine: UiText? = null,
    val updated: UiText? = null,
    /** Null in Bluetooth mode. */
    val usageText: UiText? = null,
    val usageTone: BudgetLevel = BudgetLevel.OK,
    val busy: Boolean = false,
    val message: UiText? = null,
    /** The message reports a failure (drawn in red) rather than progress. */
    val messageIsError: Boolean = false,
    val pendingTemp: Float? = null,
    /** Charge limit the user has dialled in and not confirmed. Null when it matches the car. */
    val pendingChargeLimit: Int? = null,
    /** Charging current the user has dialled in and not confirmed. Null when it matches the car. */
    val pendingChargingAmps: Int? = null,
    /** Limit and current controls are shown only while the car is charging. */
    val showChargeControls: Boolean = false,
    /** Driver seat heat the user cycled and has not confirmed. */
    val pendingSeatLeft: SeatHeatChoice? = null,
    /** Passenger seat heat the user cycled and has not confirmed. */
    val pendingSeatRight: SeatHeatChoice? = null,
    /** Driver seat ventilation the user cycled and has not confirmed. */
    val pendingCoolLeft: SeatCoolChoice? = null,
    /** Passenger seat ventilation the user cycled and has not confirmed. */
    val pendingCoolRight: SeatCoolChoice? = null,
    /** Cabin Overheat Protection mode the user picked and has not confirmed. */
    val pendingOverheat: CabinOverheatMode? = null,
    /** Optional manual override for the adaptive climate panel (cold/hot). Null follows temperature. */
    val climateSeasonOverride: ClimateSeason? = null,
    /** Climate Keeper mode the user picked and has not confirmed. */
    val pendingKeeper: ClimateKeeperMode? = null,
    val authRequired: Boolean = false,
    /** False in Bluetooth mode, where a role-limited command has to say that it needs Fleet mode. */
    val fleetMode: Boolean = false,
    /** Account name of the active car, when Tesla has one. */
    val carName: String? = null,
    /** Observed link: Bluetooth, Online, Asleep, or Offline. Null when there is no snapshot. */
    val connection: UiText? = null,
)

/** Fleet API spending this month against the user's budget. */
data class UsageInfo(val usd: Double, val budgetUsd: Double, val level: BudgetLevel)

/** State and actions of the app's home screen (UI-framework free for testing). */
class HomeController(
    private val refresh: suspend (RefreshTrigger) -> Snapshot?,
    private val snapshot: suspend () -> Snapshot?,
    private val execute: suspend (VehicleCommand, (Progress) -> Unit) -> RouteOutcome,
    /** Null in Bluetooth mode, where nothing is spent on the Fleet API. */
    private val usage: () -> UsageInfo?,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val debounceMs: Long = 1_500,
    /** Persists the expected state straight away, before the post-command read comes back. */
    private val save: suspend (Snapshot) -> Unit = {},
    /**
     * Post-command read. [onUpdate] runs as each read is stored, so Home can show it before the follow-up finishes.
     * The default is a single [RefreshTrigger.AFTER_COMMAND] read.
     */
    private val refreshAfter: suspend (followUp: CommandFollowUp, onUpdate: (Snapshot) -> Unit) -> Snapshot? =
        { _, _ -> refresh(RefreshTrigger.AFTER_COMMAND) },
    private val carName: () -> String? = { null },
) {
    private val _ui = MutableStateFlow(HomeUi())
    val ui: StateFlow<HomeUi> = _ui
    private var tempJob: Job? = null

    /** Shows the stored state at once, then tries to update it without waking the car. */
    suspend fun open() {
        show(snapshot())
        _ui.value = _ui.value.copy(busy = true)
        val fresh = try {
            refresh(RefreshTrigger.APP_OPEN)
        } catch (_: AuthRequiredException) {
            _ui.value = _ui.value.copy(authRequired = true, busy = false)
            return
        }
        show(fresh ?: snapshot())
        _ui.value = _ui.value.copy(busy = false, authRequired = false)
    }

    /** "Refresh": the one refresh allowed to wake the car (over Fleet API, up to ~45 s). */
    suspend fun refreshNow() {
        val before = snapshot()
        _ui.value = _ui.value.copy(busy = true, message = text(R.string.home_refreshing), messageIsError = false)
        val fresh = try {
            refresh(RefreshTrigger.MANUAL)
        } catch (_: AuthRequiredException) {
            _ui.value = _ui.value.copy(authRequired = true, busy = false, message = null)
            return
        }
        show(fresh ?: snapshot())
        val newer = isNewer(fresh, before)
        _ui.value = _ui.value.copy(busy = false, message = if (newer) null else text(R.string.home_unreachable_now), messageIsError = !newer)
    }

    private fun isNewer(fresh: Snapshot?, before: Snapshot?) =
        fresh != null && (before == null || fresh.updatedAtMs > before.updatedAtMs)

    suspend fun send(action: QuickAction) {
        val resolved = ToggleResolver.resolve(action, _ui.value.snapshot, nowMs())
        run(resolved.command)
    }

    /**
     * One step of the charge limit. Changes the number on screen only: the car is not commanded,
     * and a sleeping car is not woken, until [confirmChargeLimit].
     */
    fun adjustChargeLimit(deltaSteps: Int) {
        if (!_ui.value.showChargeControls || deltaSteps == 0 || _ui.value.busy) return
        val known = _ui.value.snapshot?.chargeLimitPct
        val base = _ui.value.pendingChargeLimit ?: known ?: ChargeAdjust.DEFAULT_PERCENT
        val next = ChargeAdjust.stepPercent(base, deltaSteps)
        _ui.value = _ui.value.copy(pendingChargeLimit = next.takeUnless { known != null && it == known })
    }

    /**
     * One amp of charging current, clamped to the car's maximum when it reported one.
     * Changes the number on screen only, until [confirmChargingAmps].
     */
    fun adjustChargingAmps(deltaSteps: Int) {
        if (!_ui.value.showChargeControls || deltaSteps == 0 || _ui.value.busy) return
        val known = _ui.value.snapshot?.chargingAmps
        val max = _ui.value.snapshot?.chargingAmpsMax
        val base = _ui.value.pendingChargingAmps ?: known ?: ChargeAdjust.DEFAULT_AMPS
        val next = ChargeAdjust.stepAmps(base, deltaSteps, max)
        _ui.value = _ui.value.copy(pendingChargingAmps = next.takeUnless { known != null && it == known })
    }

    /** Sends the dialled-in charge limit. Does nothing when the user has not changed it. */
    suspend fun confirmChargeLimit() {
        if (!_ui.value.showChargeControls) return
        val pending = _ui.value.pendingChargeLimit ?: return
        if (_ui.value.busy) return
        run(VehicleCommand.SetChargeLimit(ChargeAdjust.clampPercent(pending)))
    }

    /** Sends the dialled-in charging current. Does nothing when the user has not changed it. */
    suspend fun confirmChargingAmps() {
        if (!_ui.value.showChargeControls) return
        val pending = _ui.value.pendingChargingAmps ?: return
        if (_ui.value.busy) return
        val max = _ui.value.snapshot?.chargingAmpsMax
        run(VehicleCommand.SetChargingAmps(ChargeAdjust.clampAmps(pending, max)))
    }

    /** Hold toggles Max Defrost. Opening Home never calls this. */
    suspend fun toggleMaxDefrost() {
        if (_ui.value.busy) return
        val on = _ui.value.snapshot?.maxDefrostOn == true
        run(VehicleCommand.MaxDefrost(on = !on))
    }

    /**
     * Hold toggles the steering wheel heater. Hidden only when a climate read said the car has none.
     * Unknown support still allows the command, so a car whose telemetry has not arrived still works.
     */
    suspend fun toggleSteeringWheelHeater() {
        if (_ui.value.busy) return
        if (!_ui.value.snapshot.showSteeringWheelHeater()) return
        val on = _ui.value.snapshot?.steeringWheelHeater == true
        run(VehicleCommand.SteeringWheelHeater(on = !on))
    }

    /** Cycles the driver or passenger seat on screen only, until [confirmSeat]. */
    fun cycleSeat(left: Boolean) {
        if (_ui.value.busy) return
        val snap = _ui.value.snapshot
        if (!snap.showSeatHeaters()) return
        val known = snap.seatChoice(left)
        val pending = if (left) _ui.value.pendingSeatLeft else _ui.value.pendingSeatRight
        val next = (pending ?: known).next(snap.autoSeatSupported() || known == SeatHeatChoice.AUTO)
        val stored = next.takeUnless { it == known }
        _ui.value = if (left) _ui.value.copy(pendingSeatLeft = stored) else _ui.value.copy(pendingSeatRight = stored)
    }

    /** Sends the cycled seat heat. Does nothing when the user has not changed it. */
    suspend fun confirmSeat(left: Boolean) {
        if (_ui.value.busy) return
        val pending = (if (left) _ui.value.pendingSeatLeft else _ui.value.pendingSeatRight) ?: return
        run(seatCommand(left, pending))
    }

    /** Picks a Climate Keeper mode on screen only, until [confirmKeeper]. */
    fun selectKeeper(mode: ClimateKeeperMode) {
        if (_ui.value.busy) return
        val known = _ui.value.snapshot?.climateKeeper
        _ui.value = _ui.value.copy(pendingKeeper = mode.takeUnless { known != null && it == known })
    }

    /** Temporarily switches which seasonal climate controls are shown. Never sends a command. */
    fun selectClimateSeason(season: ClimateSeason?) {
        _ui.value = _ui.value.copy(climateSeasonOverride = season)
    }

    /** Cycles the driver or passenger seat ventilation on screen only, until [confirmSeatCooler]. */
    fun cycleSeatCooler(left: Boolean) {
        if (_ui.value.busy) return
        val snap = _ui.value.snapshot
        if (!snap.showSeatCoolers()) return
        val known = snap.seatCoolChoice(left)
        val pending = if (left) _ui.value.pendingCoolLeft else _ui.value.pendingCoolRight
        val next = (pending ?: known).next()
        val stored = next.takeUnless { it == known }
        _ui.value = if (left) _ui.value.copy(pendingCoolLeft = stored) else _ui.value.copy(pendingCoolRight = stored)
    }

    /** Sends the cycled seat ventilation level. Does nothing when unchanged. */
    suspend fun confirmSeatCooler(left: Boolean) {
        if (_ui.value.busy) return
        val pending = (if (left) _ui.value.pendingCoolLeft else _ui.value.pendingCoolRight) ?: return
        run(VehicleCommand.SetSeatCooler(left, pending.level))
    }

    /** Picks a Cabin Overheat Protection mode on screen only, until [confirmOverheat]. */
    fun selectOverheat(mode: CabinOverheatMode) {
        if (_ui.value.busy) return
        if (!_ui.value.snapshot.showCabinOverheat()) return
        val known = _ui.value.snapshot?.cabinOverheatProtection
        _ui.value = _ui.value.copy(pendingOverheat = mode.takeUnless { known != null && it == known })
    }

    /** Sends the picked Cabin Overheat Protection mode. */
    suspend fun confirmOverheat() {
        if (_ui.value.busy) return
        val pending = _ui.value.pendingOverheat ?: return
        run(VehicleCommand.SetCabinOverheatProtection(pending))
    }

    /** Sends the picked Climate Keeper mode. */
    suspend fun confirmKeeper() {
        if (_ui.value.busy) return
        val pending = _ui.value.pendingKeeper ?: return
        run(VehicleCommand.SetClimateKeeper(pending))
    }

    /** ±0.5 °C steps, sent once the user stops tapping for [debounceMs]. */
    fun adjustTemp(delta: Float) {
        val base = _ui.value.pendingTemp ?: _ui.value.snapshot?.setTempC ?: DEFAULT_TEMP
        val target = (base + delta).coerceIn(MIN_TEMP, MAX_TEMP)
        _ui.value = _ui.value.copy(pendingTemp = target)
        // A tap cancels only the wait: a set point already on its way to the car is never interrupted.
        tempJob?.cancel()
        tempJob = scope.launch {
            delay(debounceMs)
            scope.launch { run(VehicleCommand.SetTemp(target)) }
        }
    }

    private suspend fun run(command: VehicleCommand) {
        _ui.value = _ui.value.copy(busy = true, message = text(R.string.progress_running, commandText(command)), messageIsError = false)
        val outcome = execute(command) { p -> _ui.value = _ui.value.copy(message = progressText(p)) }
        val message = outcomeText(outcome)
        snapshot()?.let { current ->
            val next = current.afterOutcome(command, outcome, nowMs())
            if (next != current) {
                save(next)
                show(next)
            }
        }
        val done = outcome as? RouteOutcome.Done
        val fleetOrWoken = done?.result == CommandResult.Ok &&
            command.stateCode() != null &&
            (done.channel == Channel.CLOUD || outcome.woke)
        // The outcome replaces "running" before the follow-up waits, and each read updates the car data underneath.
        val ok = done?.result == CommandResult.Ok
        val pending = _ui.value.pendingTemp.takeUnless { command is VehicleCommand.SetTemp && it == command.celsius }
        // A failed change stays on screen so the user can hold to send it again.
        val pendingLimit = _ui.value.pendingChargeLimit.takeUnless {
            ok && command is VehicleCommand.SetChargeLimit && it == command.percent
        }
        val pendingAmps = _ui.value.pendingChargingAmps.takeUnless {
            ok && command is VehicleCommand.SetChargingAmps && it == command.amps
        }
        val pendingSeatLeft = _ui.value.pendingSeatLeft.takeUnless {
            ok && seatPendingCleared(command, left = true, it)
        }
        val pendingSeatRight = _ui.value.pendingSeatRight.takeUnless {
            ok && seatPendingCleared(command, left = false, it)
        }
        val pendingCoolLeft = _ui.value.pendingCoolLeft.takeUnless {
            ok && command is VehicleCommand.SetSeatCooler && command.left && it?.level == command.level
        }
        val pendingCoolRight = _ui.value.pendingCoolRight.takeUnless {
            ok && command is VehicleCommand.SetSeatCooler && !command.left && it?.level == command.level
        }
        val pendingOverheat = _ui.value.pendingOverheat.takeUnless {
            ok && command is VehicleCommand.SetCabinOverheatProtection && it == command.mode
        }
        val pendingKeeper = _ui.value.pendingKeeper.takeUnless {
            ok && command is VehicleCommand.SetClimateKeeper && it == command.mode
        }
        _ui.value = _ui.value.copy(
            message = message, messageIsError = message != null, pendingTemp = pending,
            pendingChargeLimit = pendingLimit, pendingChargingAmps = pendingAmps,
            pendingSeatLeft = pendingSeatLeft, pendingSeatRight = pendingSeatRight,
            pendingCoolLeft = pendingCoolLeft, pendingCoolRight = pendingCoolRight,
            pendingOverheat = pendingOverheat, pendingKeeper = pendingKeeper,
            authRequired = _ui.value.authRequired || outcome == RouteOutcome.AuthRequired,
        )
        val fresh = runCatching {
            refreshAfter(CommandFollowUp(command, fleetOrWoken)) { show(it) }
        }.getOrNull()
        show(fresh ?: snapshot())
        _ui.value = _ui.value.copy(busy = false)
    }

    private fun show(s: Snapshot?) {
        val u = usage()
        val charging = s?.charging == true
        _ui.value = _ui.value.copy(
            snapshot = s,
            statusLine = statusLine(s),
            chargeLine = chargeText(s?.chargeInfo(nowMs())),
            showChargeControls = charging,
            pendingChargeLimit = if (charging) _ui.value.pendingChargeLimit else null,
            pendingChargingAmps = if (charging) _ui.value.pendingChargingAmps else null,
            updated = s?.let {
                val age = ageText(Age.of(it.updatedAtMs, nowMs()))
                text(if (it.asleep == true) R.string.home_asleep else R.string.home_updated, age)
            },
            usageText = u?.let { text(R.string.home_usage, it.usd, it.budgetUsd) },
            usageTone = u?.level ?: BudgetLevel.OK,
            fleetMode = u != null,
            carName = carName()?.takeIf { it.isNotBlank() },
            connection = s?.let { text(connectionLabel(it.connectionStatus())) },
        )
    }

    /** Shows the snapshot already stored for the active car. Does not read or wake a car. */
    fun showCached() {
        scope.launch { show(snapshot()) }
    }

    private fun statusLine(s: Snapshot?): UiText? = listOfNotNull(
        when (s?.locked) { true -> R.string.status_locked; false -> R.string.status_unlocked; null -> null },
        if (s?.charging == true) R.string.status_charging else null,
        if (s?.sentryOn == true) R.string.status_sentry else null,
        if (s?.climateOn == true) R.string.status_climate_on else null,
    ).map { text(it) }.takeIf { it.isNotEmpty() }?.let { UiText.Joined(it, " · ") }

    companion object {
        const val DEFAULT_TEMP = 21.0f
        const val MIN_TEMP = 15.0f
        const val MAX_TEMP = 28.0f
    }
}

private fun seatPendingCleared(command: VehicleCommand, left: Boolean, pending: SeatHeatChoice?): Boolean {
    if (pending == null) return false
    return when (command) {
        is VehicleCommand.SetSeatHeater -> command.left == left && pending.heaterLevel == command.level
        is VehicleCommand.SetAutoSeatClimate -> command.left == left && pending == SeatHeatChoice.AUTO && command.on
        else -> false
    }
}

private fun connectionLabel(status: ConnectionStatus): Int = when (status) {
    ConnectionStatus.BLUETOOTH -> R.string.connection_bluetooth
    ConnectionStatus.ONLINE -> R.string.connection_online
    ConnectionStatus.ASLEEP -> R.string.connection_asleep
    ConnectionStatus.OFFLINE -> R.string.connection_offline
}
