package dev.giack.teslawear.confirm

import dev.giack.teslawear.R
import dev.giack.teslawear.core.ArmResult
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.DispatchOutcome
import dev.giack.teslawear.core.SendResult
import dev.giack.teslawear.core.isNearbySafe
import dev.giack.teslawear.core.CommandFollowUp
import dev.giack.teslawear.core.Progress
import dev.giack.teslawear.core.Age
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.ResolvedAction
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.ToggleResolver
import dev.giack.teslawear.core.afterOutcome
import dev.giack.teslawear.core.stateCode
import dev.giack.teslawear.core.fleet.AuthRequiredException
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.VehicleCommand
import dev.giack.teslawear.ui.UiText
import dev.giack.teslawear.ui.ageText
import dev.giack.teslawear.ui.commandText
import dev.giack.teslawear.ui.outcomeText
import dev.giack.teslawear.ui.progressText
import dev.giack.teslawear.ui.text
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** ERROR: the command certainly did not run, so it may be sent again. UNCERTAIN: it may have run; no retry. */
enum class Phase { RESOLVING, READY, SENDING, DONE, ERROR, UNCERTAIN }

/**
 * [nearby]: the resolved command may also be armed to run when the car comes near.
 * [unlockRisk]: that command is Unlock, so the screen warns that the doors open in Bluetooth range.
 */
data class ConfirmUi(
    val label: UiText?,
    val age: UiText?,
    val phase: Phase,
    val message: UiText?,
    val nearby: Boolean = false,
    val unlockRisk: Boolean = false,
)

/** Confirmation flow for Tile/complication taps: resolve the toggle, wait for the hold, send once. */
class ConfirmController(
    private val action: QuickAction,
    private val snapshot: suspend () -> Snapshot?,
    /** When set, the screen sends this command instead of resolving [action] as a toggle. */
    private val explicit: VehicleCommand? = null,
    private val refresh: suspend (RefreshTrigger) -> Snapshot?,
    private val execute: suspend (VehicleCommand, (Progress) -> Unit) -> RouteOutcome,
    private val afterCommand: () -> Unit,
    /** Persists the expected state right away, so the Tile is correct even if the screen closes first. */
    private val save: suspend (Snapshot) -> Unit,
    /** Runs work that must outlive the confirmation screen (app-scoped). */
    private val background: (suspend () -> Unit) -> Unit,
    private val nowMs: () -> Long = System::currentTimeMillis,
    /** Post-command read, including the bounded follow-up when the command ran over Fleet or woke the car. */
    private val refreshAfter: suspend (CommandFollowUp) -> Snapshot? = { refresh(RefreshTrigger.AFTER_COMMAND) },
    /** Arms the resolved command for when the car is near; null on watches that cannot watch for it. */
    private val armNearby: (suspend (VehicleCommand) -> ArmResult)? = null,
) {
    private val _ui = MutableStateFlow(ConfirmUi(null, null, Phase.RESOLVING, null))
    val ui: StateFlow<ConfirmUi> = _ui
    private var command: VehicleCommand? = null
    /** The command [resolve] chose. Used to decide Hold vs Single tap after the state is known. */
    val resolved: VehicleCommand? get() = command

    suspend fun resolve() {
        val current = try {
            refresh(RefreshTrigger.CONFIRM_SCREEN)
        } catch (_: AuthRequiredException) {
            snapshot()
        }
        val resolved = if (explicit != null) {
            ResolvedAction(explicit, current?.let { Age.of(it.updatedAtMs, nowMs()) })
        } else {
            ToggleResolver.resolve(action, current, nowMs())
        }
        command = resolved.command
        val nearby = armNearby != null && resolved.command.isNearbySafe()
        _ui.value = ConfirmUi(
            label = commandText(resolved.command),
            age = resolved.age?.let { text(R.string.confirm_state_age, ageText(it)) } ?: text(R.string.confirm_state_unknown),
            phase = Phase.READY,
            message = null,
            nearby = nearby,
            unlockRisk = nearby && resolved.command == VehicleCommand.Unlock,
        )
    }

    /**
     * Second hold: arms the command already resolved and shown, not a new toggle when the car appears.
     * It never goes through [execute]; the nearby path sends over Bluetooth only.
     */
    suspend fun armNearby() {
        val cmd = command ?: return
        val arm = armNearby ?: return
        if (!_ui.value.nearby || !cmd.isNearbySafe()) return
        if (_ui.value.phase != Phase.READY && _ui.value.phase != Phase.ERROR) return
        _ui.value = _ui.value.copy(phase = Phase.SENDING, message = null)
        val label = commandText(cmd)
        val result = arm(cmd)
        val (phase, message) = when (result) {
            is ArmResult.Armed -> Phase.DONE to text(R.string.nearby_armed_window, result.armed.minutesLeft(nowMs()), label)
            is ArmResult.ArmedUnconfirmed -> Phase.DONE to text(R.string.nearby_unchecked, label)
            is ArmResult.Fired -> when ((result.outcome as? DispatchOutcome.Sent)?.result) {
                SendResult.SENT -> Phase.DONE to text(R.string.nearby_fired, label)
                SendResult.NOT_SENT -> Phase.ERROR to text(R.string.nearby_failed, label)
                SendResult.UNCERTAIN -> Phase.UNCERTAIN to text(R.string.outcome_unknown)
                null -> Phase.ERROR to text(R.string.nearby_failed_arm)
            }
            ArmResult.NoCar -> Phase.ERROR to text(R.string.nearby_no_car)
            ArmResult.NeedsPermission -> Phase.ERROR to text(R.string.nearby_needs_permission)
            ArmResult.Unavailable -> Phase.ERROR to text(R.string.nearby_unavailable)
            ArmResult.Refused -> Phase.ERROR to text(R.string.nearby_failed_arm)
        }
        _ui.value = _ui.value.copy(phase = phase, message = message)
        // A send next to the car updated the stored state: redraw Tile and complications.
        if (result is ArmResult.Fired) background { afterCommand() }
    }

    suspend fun confirm() {
        val cmd = command ?: return
        // Every command is explicit (Lock, not "toggle lock"), but the trunk one actuates: only a command
        // that certainly did not run is sent again.
        if (_ui.value.phase != Phase.READY && _ui.value.phase != Phase.ERROR) return
        _ui.value = _ui.value.copy(phase = Phase.SENDING, message = text(R.string.progress_sending))
        val outcome = execute(cmd) { progress -> _ui.value = _ui.value.copy(message = progressText(progress)) }
        val failure = outcomeText(outcome)
        val phase = when {
            failure == null -> Phase.DONE
            outcome is RouteOutcome.Done && outcome.result == CommandResult.Unknown -> Phase.UNCERTAIN
            else -> Phase.ERROR
        }
        _ui.value = _ui.value.copy(phase = phase, message = failure)
        val done = outcome as? RouteOutcome.Done
        snapshot()?.let { current ->
            val next = current.afterOutcome(cmd, outcome, nowMs())
            if (next != current) save(next)
        }
        val fleetOrWoken = done?.result == CommandResult.Ok && cmd.stateCode() != null &&
            (done.channel == Channel.CLOUD || outcome.woke)
        background {
            runCatching { refreshAfter(CommandFollowUp(cmd, fleetOrWoken)) }
            afterCommand()
        }
    }
}
