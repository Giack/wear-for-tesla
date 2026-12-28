package dev.giack.teslawear.confirm

import dev.giack.teslawear.R
import dev.giack.teslawear.core.ArmResult
import dev.giack.teslawear.core.Armed
import dev.giack.teslawear.core.DispatchOutcome
import dev.giack.teslawear.core.SendResult
import dev.giack.teslawear.core.Progress
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.VehicleCommand
import dev.giack.teslawear.ui.text
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmControllerTest {
    private val now = 10L * 3_600_000
    private val locked2hAgo = Snapshot(locked = true, updatedAtMs = now - 2 * 3_600_000, channel = Channel.CLOUD)

    private class Recorder {
        val refreshes = mutableListOf<RefreshTrigger>()
        val sent = mutableListOf<VehicleCommand>()
        var afterCommandCalls = 0
        val saved = mutableListOf<Snapshot>()
        val background = mutableListOf<suspend () -> Unit>()
        val armed = mutableListOf<VehicleCommand>()
    }

    private fun controller(
        action: QuickAction, stored: Snapshot?, outcome: RouteOutcome = RouteOutcome.Done(CommandResult.Ok, Channel.BLE),
        rec: Recorder = Recorder(),
        nearby: ArmResult? = null,
    ) = ConfirmController(
        action = action,
        snapshot = { stored },
        refresh = { rec.refreshes += it; stored },
        execute = { cmd, progress -> rec.sent += cmd; progress(Progress.WAKING_CAR); outcome },
        afterCommand = { rec.afterCommandCalls++ },
        save = { rec.saved += it },
        background = { rec.background += it },
        nowMs = { now },
        armNearby = nearby?.let { result -> { cmd -> rec.armed += cmd; result } },
    )

    @Test fun confirmShowsResolvedLabelAndAge() = runTest {
        val c = controller(QuickAction.LOCK, locked2hAgo)
        c.resolve()
        assertEquals(
            ConfirmUi(text(R.string.command_unlock), text(R.string.confirm_state_age, text(R.string.age_hours, 2)), Phase.READY, null),
            c.ui.value,
        )
    }

    @Test fun unknownStateIsShown() = runTest {
        val c = controller(QuickAction.LOCK, null)
        c.resolve()
        assertEquals(ConfirmUi(text(R.string.command_lock), text(R.string.confirm_state_unknown), Phase.READY, null), c.ui.value)
    }

    @Test fun resolveRefreshesOverBleFirst() = runTest {
        val rec = Recorder()
        controller(QuickAction.LOCK, locked2hAgo, rec = rec).resolve()
        assertEquals(listOf(RefreshTrigger.CONFIRM_SCREEN), rec.refreshes)
    }

    @Test fun confirmSendsResolvedCommand() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.LOCK, locked2hAgo, rec = rec)
        c.resolve(); c.confirm()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock), rec.sent)
        assertEquals(Phase.DONE, c.ui.value.phase)
        rec.background.forEach { it() }
        assertEquals(listOf(RefreshTrigger.CONFIRM_SCREEN, RefreshTrigger.AFTER_COMMAND), rec.refreshes)
        assertEquals(1, rec.afterCommandCalls)
    }

    @Test fun successSavesExpectedStateBeforeScreenCloses() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.LOCK, locked2hAgo, rec = rec)
        c.resolve(); c.confirm()
        assertEquals(false, rec.saved.single().locked)
        assertEquals(locked2hAgo.updatedAtMs, rec.saved.single().updatedAtMs)
        assertEquals(false, rec.saved.single().asleep)
        assertEquals(now, rec.saved.single().actedAtMs)
    }

    @Test fun refreshRunsOutsideTheScreenScope() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.LOCK, locked2hAgo, rec = rec)
        c.resolve(); c.confirm()
        assertEquals(listOf(RefreshTrigger.CONFIRM_SCREEN), rec.refreshes)
        assertEquals(1, rec.background.size)
    }

    @Test fun confirmMapsUnknownOutcome() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.TRUNK, locked2hAgo, RouteOutcome.Done(CommandResult.Unknown, Channel.CLOUD), rec)
        c.resolve(); c.confirm()
        assertEquals(Phase.UNCERTAIN, c.ui.value.phase)
        assertEquals(text(R.string.outcome_unknown), c.ui.value.message)
        assertTrue(rec.saved.isEmpty())
        rec.background.forEach { it() }
        assertEquals(RefreshTrigger.AFTER_COMMAND, rec.refreshes.last())
    }

    @Test fun errorMessages() = runTest {
        suspend fun messageFor(o: RouteOutcome) = controller(QuickAction.HORN, null, o).also { it.resolve(); it.confirm() }.ui.value.message
        assertEquals(text(R.string.outcome_no_connection), messageFor(RouteOutcome.NoConnection))
        assertEquals(text(R.string.outcome_unreachable), messageFor(RouteOutcome.Unreachable))
        assertEquals(text(R.string.outcome_sign_in_again), messageFor(RouteOutcome.AuthRequired))
        assertEquals(text(R.string.outcome_out_of_range), messageFor(RouteOutcome.OutOfRange))
        assertEquals(text(R.string.outcome_needs_fleet), messageFor(RouteOutcome.NeedsFleet))
        assertEquals(text(R.string.outcome_error, "not_charging"), messageFor(RouteOutcome.Done(CommandResult.Failed("not_charging"), Channel.BLE)))
    }

    @Test fun holdAfterAnErrorSendsTheSameCommandAgain() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.LOCK, locked2hAgo, RouteOutcome.NoConnection, rec)
        c.resolve(); c.confirm()
        assertEquals(Phase.ERROR, c.ui.value.phase)
        c.confirm()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock, VehicleCommand.Unlock), rec.sent)
    }

    // The trunk command toggles: after an unknown outcome a second hold could undo the first.
    @Test fun holdAfterAnUnknownOutcomeSendsNothing() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.TRUNK, null, RouteOutcome.Done(CommandResult.Unknown, Channel.BLE), rec)
        c.resolve(); c.confirm(); c.confirm()
        assertEquals(1, rec.sent.size)
    }

    @Test fun confirmTwiceSendsOnce() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.FRUNK, null, rec = rec)
        c.resolve(); c.confirm(); c.confirm()
        assertEquals(1, rec.sent.size)
    }
    private val armedFrunk = ArmResult.Armed(Armed("frunk", now + 600_000))

    @Test fun theNearbyHoldIsOfferedOnlyForAllowListedCommands() = runTest {
        val frunk = controller(QuickAction.FRUNK, locked2hAgo, nearby = armedFrunk).also { it.resolve() }
        assertTrue(frunk.ui.value.nearby)
        assertFalse(frunk.ui.value.unlockRisk)
        // Locked car: the lock button resolves to Unlock, armed the same way, with the doors warning.
        val unlock = controller(QuickAction.LOCK, locked2hAgo, nearby = armedFrunk).also { it.resolve() }
        assertTrue(unlock.ui.value.nearby)
        assertTrue(unlock.ui.value.unlockRisk)
        // Unlocked car: the same button resolves to Lock, which has no unlock warning.
        val lock = controller(QuickAction.LOCK, locked2hAgo.copy(locked = false), nearby = armedFrunk).also { it.resolve() }
        assertTrue(lock.ui.value.nearby)
        assertFalse(lock.ui.value.unlockRisk)
        val climate = controller(QuickAction.CLIMATE, locked2hAgo, nearby = armedFrunk).also { it.resolve() }
        assertFalse(climate.ui.value.nearby)
        assertFalse(climate.ui.value.unlockRisk)
        // A watch that cannot watch for the car gets no second hold, and no nearby warning.
        val unsupported = controller(QuickAction.LOCK, locked2hAgo).also { it.resolve() }
        assertFalse(unsupported.ui.value.nearby)
        assertFalse(unsupported.ui.value.unlockRisk)
    }

    @Test fun armingUsesTheResolvedCommandAndNotTheRouter() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.TRUNK, locked2hAgo.copy(trunkOpen = true), rec = rec, nearby = armedFrunk)
        c.resolve(); c.armNearby()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.CloseTrunk), rec.armed)
        assertEquals(emptyList<VehicleCommand>(), rec.sent)
        assertEquals(Phase.DONE, c.ui.value.phase)
        // The confirmation states the window, not only that it is armed.
        assertEquals(text(R.string.nearby_armed_window, 10, text(R.string.command_close_trunk)), c.ui.value.message)
    }

    @Test fun armingTwiceArmsOnce() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.FRUNK, locked2hAgo, rec = rec, nearby = armedFrunk)
        c.resolve(); c.armNearby(); c.armNearby()
        assertEquals(1, rec.armed.size)
    }

    @Test fun anUnsafeCommandIsNeverArmed() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.CLIMATE, locked2hAgo, rec = rec, nearby = armedFrunk)
        c.resolve(); c.armNearby()
        assertEquals(emptyList<VehicleCommand>(), rec.armed)
        assertEquals(Phase.READY, c.ui.value.phase)
    }

    @Test fun armingUnlockUsesTheResolvedCommandAndNotTheRouter() = runTest {
        val rec = Recorder()
        val c = controller(QuickAction.LOCK, locked2hAgo, rec = rec, nearby = armedFrunk)
        c.resolve(); c.armNearby()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock), rec.armed)
        assertEquals(emptyList<VehicleCommand>(), rec.sent)
        assertEquals(Phase.DONE, c.ui.value.phase)
        assertEquals(text(R.string.nearby_armed_window, 10, text(R.string.command_unlock)), c.ui.value.message)
    }

    @Test fun armingNextToTheCarReportsTheSend() = runTest {
        val sent = controller(QuickAction.FRUNK, null, nearby = ArmResult.Fired(DispatchOutcome.Sent("frunk", SendResult.SENT)))
        sent.resolve(); sent.armNearby()
        assertEquals(Phase.DONE, sent.ui.value.phase)
        assertEquals(text(R.string.nearby_fired, text(R.string.command_open_frunk)), sent.ui.value.message)

        val failed = controller(QuickAction.FRUNK, null, nearby = ArmResult.Fired(DispatchOutcome.Sent("frunk", SendResult.NOT_SENT)))
        failed.resolve(); failed.armNearby()
        assertEquals(Phase.ERROR, failed.ui.value.phase)
        assertEquals(text(R.string.nearby_failed, text(R.string.command_open_frunk)), failed.ui.value.message)

        val unsure = controller(QuickAction.FRUNK, null, nearby = ArmResult.Fired(DispatchOutcome.Sent("frunk", SendResult.UNCERTAIN)))
        unsure.resolve(); unsure.armNearby()
        assertEquals(Phase.UNCERTAIN, unsure.ui.value.phase)
        assertEquals(text(R.string.outcome_unknown), unsure.ui.value.message)
    }

    @Test fun armingProblemsAreExplained() = runTest {
        mapOf(
            ArmResult.NoCar to R.string.nearby_no_car,
            ArmResult.Unavailable to R.string.nearby_unavailable,
            ArmResult.NeedsPermission to R.string.nearby_needs_permission,
            ArmResult.Refused to R.string.nearby_failed_arm,
        ).forEach { (result, message) ->
            val c = controller(QuickAction.FRUNK, null, nearby = result)
            c.resolve(); c.armNearby()
            assertEquals(Phase.ERROR, c.ui.value.phase)
            assertEquals(text(message), c.ui.value.message)
        }
    }

    @Test fun explicitUnlockDoesNotToggleToLock() = runTest {
        val rec = Recorder()
        val unlocked = Snapshot(locked = false, updatedAtMs = now, channel = Channel.BLE)
        val c = ConfirmController(
            action = QuickAction.LOCK,
            snapshot = { unlocked },
            refresh = { rec.refreshes += it; unlocked },
            execute = { cmd, progress -> rec.sent += cmd; progress(Progress.WAKING_CAR); RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
            afterCommand = { rec.afterCommandCalls++ },
            save = { rec.saved += it },
            background = { rec.background += it },
            nowMs = { now },
            explicit = VehicleCommand.Unlock,
        )
        c.resolve()
        assertEquals(text(R.string.command_unlock), c.ui.value.label)
        c.confirm()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock), rec.sent)
    }

    @Test fun anUncheckedArmExplainsThatTheCarWasNotSeen() = runTest {
        val c = controller(QuickAction.FRUNK, null, nearby = ArmResult.ArmedUnconfirmed(Armed("frunk", now + 600_000)))
        c.resolve(); c.armNearby()
        assertEquals(Phase.DONE, c.ui.value.phase)
        assertEquals(text(R.string.nearby_unchecked, text(R.string.command_open_frunk)), c.ui.value.message)
    }
}
