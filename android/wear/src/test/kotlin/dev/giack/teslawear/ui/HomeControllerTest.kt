package dev.giack.teslawear.ui

import dev.giack.teslawear.R
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.CommandFollowUp
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.fleet.AuthRequiredException
import dev.giack.teslawear.core.usage.BudgetLevel
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.core.SeatHeatChoice
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.protocol.VehicleCommand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeControllerTest {
    private val now = 1_792_238_400_000L
    private val snap = Snapshot(batteryPct = 78, rangeKm = 312, locked = true, setTempC = 20.5f, updatedAtMs = now - 3 * 60_000,
        channel = Channel.BLE)

    private class Rec {
        val refreshes = mutableListOf<RefreshTrigger>()
        val sent = mutableListOf<VehicleCommand>()
    }

    private fun TestScope.controller(
        rec: Rec = Rec(), stored: Snapshot? = snap, usd: Double = 2.4, budget: Double = 10.0, level: BudgetLevel = BudgetLevel.OK,
        refreshError: Exception? = null, fresh: Snapshot? = stored,
    ) = HomeController(
        refresh = { rec.refreshes += it; refreshError?.let { e -> throw e }; fresh },
        snapshot = { stored },
        execute = { cmd, _ -> rec.sent += cmd; RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
        usage = { UsageInfo(usd, budget, level) },
        scope = this,
        nowMs = { now },
    )

    @Test fun homeRefreshesOnOpen() = runTest {
        val rec = Rec()
        val c = controller(rec)
        c.open()
        assertEquals(listOf(RefreshTrigger.APP_OPEN), rec.refreshes)
        assertEquals(78, c.ui.value.snapshot!!.batteryPct)
        assertEquals(UiText.Joined(listOf(text(R.string.status_locked)), " · "), c.ui.value.statusLine)
        assertEquals(text(R.string.home_updated, text(R.string.age_minutes, 3)), c.ui.value.updated)
        assertEquals(text(R.string.connection_bluetooth), c.ui.value.connection)
    }

    @Test fun homeShowsFleetOnlineAsleepAndOfflineWithoutInventingRadio() = runTest {
        val online = controller(stored = snap.copy(channel = Channel.CLOUD, asleep = false, connection = ConnectionStatus.ONLINE))
        online.open()
        assertEquals(text(R.string.connection_online), online.ui.value.connection)

        val asleep = controller(fresh = snap.copy(channel = Channel.CLOUD, asleep = true, connection = ConnectionStatus.ASLEEP))
        asleep.open()
        assertEquals(text(R.string.connection_asleep), asleep.ui.value.connection)

        val offline = controller(fresh = snap.copy(channel = Channel.CLOUD, connection = ConnectionStatus.OFFLINE))
        offline.open()
        assertEquals(text(R.string.connection_offline), offline.ui.value.connection)
    }

    @Test fun homeHidesConnectionWhenThereIsNoSnapshot() = runTest {
        val c = controller(stored = null, fresh = null)
        c.open()
        assertEquals(null, c.ui.value.connection)
    }

    @Test fun homeShowsTheChargeLimitAndWhenChargingEnds() = runTest {
        val charging = snap.copy(charging = true, chargeLimitPct = 80, chargeDoneAtMs = now + 45 * 60_000)
        val c = controller(stored = charging)
        c.open()
        assertEquals(
            UiText.Joined(listOf(text(R.string.charge_limit, 80), text(R.string.charge_ready_at, UiText.Clock(now + 45 * 60_000))), " · "),
            c.ui.value.chargeLine,
        )
    }

    @Test fun homeShowsOnlyTheLimitWhenNotCharging() = runTest {
        val c = controller(stored = snap.copy(charging = false, chargeLimitPct = 80, chargeDoneAtMs = now + 60_000))
        c.open()
        assertEquals(UiText.Joined(listOf(text(R.string.charge_limit, 80)), " · "), c.ui.value.chargeLine)
    }

    @Test fun homeHasNoChargeLineWithoutChargeData() = runTest {
        val c = controller()
        c.open()
        assertEquals(null, c.ui.value.chargeLine)
    }

    @Test fun openWithoutNewDataShowsTheStoredStateQuietly() = runTest {
        val c = controller()
        c.open()
        assertEquals(78, c.ui.value.snapshot!!.batteryPct)
        assertEquals(null, c.ui.value.message)
        assertFalse(c.ui.value.busy)
    }

    @Test fun anAsleepCarShowsTheAgeOfItsData() = runTest {
        val c = controller(fresh = snap.copy(asleep = true))
        c.open()
        assertEquals(text(R.string.home_asleep, text(R.string.age_minutes, 3)), c.ui.value.updated)
    }

    @Test fun refreshNowAsksForAManualRefresh() = runTest {
        val rec = Rec()
        val c = controller(rec, fresh = snap.copy(batteryPct = 80, updatedAtMs = now))
        c.refreshNow()
        assertEquals(listOf(RefreshTrigger.MANUAL), rec.refreshes)
        assertEquals(80, c.ui.value.snapshot!!.batteryPct)
        assertEquals(null, c.ui.value.message)
        assertFalse(c.ui.value.busy)
    }

    @Test fun refreshNowThatGetsNothingSaysSo() = runTest {
        val c = controller()
        c.refreshNow()
        assertEquals(text(R.string.home_unreachable_now), c.ui.value.message)
        assertTrue(c.ui.value.messageIsError)
    }

    @Test fun homeShowsBudgetWarn() = runTest {
        val c = controller(usd = 4.25, budget = 5.0, level = BudgetLevel.WARN)
        c.open()
        assertEquals(BudgetLevel.WARN, c.ui.value.usageTone)
        assertEquals(text(R.string.home_usage, 4.25, 5.0), c.ui.value.usageText)
    }

    @Test fun bluetoothModeShowsNoApiUsage() = runTest {
        val c = HomeController(
            refresh = { snap }, snapshot = { snap }, execute = { _, _ -> RouteOutcome.Unreachable }, usage = { null },
            scope = this, nowMs = { now },
        )
        c.open()
        assertEquals(null, c.ui.value.usageText)
    }

    @Test fun authRequiredIsFlagged() = runTest {
        val c = controller(refreshError = AuthRequiredException())
        c.open()
        assertTrue(c.ui.value.authRequired)
    }

    @Test fun sendResolvesToggleAndRefreshes() = runTest {
        val rec = Rec()
        val c = controller(rec)
        c.open()
        c.send(QuickAction.LOCK)
        assertEquals(listOf<VehicleCommand>(VehicleCommand.Unlock), rec.sent)
        assertEquals(RefreshTrigger.AFTER_COMMAND, rec.refreshes.last())
    }

    @Test fun tempChangesAreDebounced() = runTest {
        val rec = Rec()
        val c = controller(rec)
        c.open()
        repeat(3) { c.adjustTemp(+0.5f); advanceTimeBy(300) }
        assertEquals(22.0f, c.ui.value.pendingTemp)
        assertTrue(rec.sent.isEmpty())
        advanceTimeBy(1_600); runCurrent()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetTemp(22.0f)), rec.sent)
    }

    @Test fun aSetPointTappedDuringTheSendStaysOnScreen() = runTest {
        val rec = Rec()
        lateinit var c: HomeController
        c = HomeController(
            refresh = { snap }, snapshot = { snap },
            // The user taps + again while the first set point is on its way to the car.
            execute = { cmd, _ -> rec.sent += cmd; if (rec.sent.size == 1) c.adjustTemp(+0.5f); RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
            usage = { UsageInfo(0.0, 10.0, BudgetLevel.OK) }, scope = this, nowMs = { now },
        )
        c.adjustTemp(+0.5f)
        advanceTimeBy(1_600); runCurrent()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetTemp(21.5f)), rec.sent)
        assertEquals(22.0f, c.ui.value.pendingTemp)
        advanceTimeBy(1_600); runCurrent()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetTemp(21.5f), VehicleCommand.SetTemp(22.0f)), rec.sent)
        assertEquals(null, c.ui.value.pendingTemp)
    }

    @Test fun tempIsClampedToTeslaRange() = runTest {
        val c = controller(stored = snap.copy(setTempC = 27.5f))
        c.open()
        repeat(4) { c.adjustTemp(+0.5f) }
        assertEquals(28.0f, c.ui.value.pendingTemp)
    }

    @Test fun authRequiredClearsAfterSuccessfulOpen() = runTest {
        var fail = true
        val c = HomeController(
            refresh = { if (fail) throw AuthRequiredException() else snap },
            snapshot = { snap }, execute = { _, _ -> RouteOutcome.AuthRequired }, usage = { UsageInfo(0.0, 10.0, BudgetLevel.OK) },
            scope = this, nowMs = { now },
        )
        c.open()
        assertTrue(c.ui.value.authRequired)
        fail = false
        c.open()
        assertFalse(c.ui.value.authRequired)
    }

    @Test fun aFailedCommandIsShownAsAnError() = runTest {
        val c = HomeController(
            refresh = { snap }, snapshot = { snap }, execute = { _, _ -> RouteOutcome.OutOfRange }, usage = { null },
            scope = this, nowMs = { now },
        )
        c.open()
        c.send(QuickAction.LOCK)
        assertEquals(text(R.string.outcome_out_of_range), c.ui.value.message)
        assertTrue(c.ui.value.messageIsError)
    }

    @Test fun aCommandInFlightNamesItsActionAndProgress() = runTest {
        val messages = mutableListOf<UiText?>()
        lateinit var c: HomeController
        c = HomeController(
            refresh = { snap }, snapshot = { snap },
            execute = { _, progress ->
                messages += c.ui.value.message
                progress(dev.giack.teslawear.core.Progress.WAKING_CAR)
                messages += c.ui.value.message
                RouteOutcome.Done(CommandResult.Ok, Channel.CLOUD)
            },
            usage = { null }, scope = this, nowMs = { now },
        )
        c.open()
        c.send(QuickAction.LOCK)
        assertEquals(listOf(text(R.string.progress_running, text(R.string.command_unlock)), text(R.string.progress_waking_car)), messages)
        assertEquals(null, c.ui.value.message)
        assertFalse(c.ui.value.messageIsError)
    }

    @Test fun aSuccessfulCommandShowsTheExpectedStateBeforeTheReadReturns() = runTest {
        var stored = snap.copy(asleep = true)
        val saved = mutableListOf<Snapshot>()
        val during = mutableListOf<Snapshot?>()
        lateinit var c: HomeController
        c = HomeController(
            refresh = { stored },
            snapshot = { stored },
            execute = { _, _ -> RouteOutcome.Done(CommandResult.Ok, Channel.CLOUD, woke = true) },
            usage = { UsageInfo(0.0, 10.0, BudgetLevel.OK) },
            scope = this,
            nowMs = { now },
            save = { stored = it; saved += it },
            refreshAfter = { follow, onUpdate ->
                during += c.ui.value.snapshot
                assertEquals(text(R.string.home_updated, text(R.string.age_minutes, 3)), c.ui.value.updated)
                assertEquals(CommandFollowUp(VehicleCommand.Unlock, fleetOrWoken = true), follow)
                val first = stored.copy(batteryPct = 70, updatedAtMs = now)
                onUpdate(first)
                during += c.ui.value.snapshot
                val second = first.copy(batteryPct = 80, pendingCommand = null, actedAtMs = null)
                onUpdate(second)
                second
            },
        )
        c.open()
        c.send(QuickAction.LOCK)
        assertEquals(false, saved.first().locked)
        assertEquals(false, saved.first().asleep)
        assertEquals(snap.updatedAtMs, saved.first().updatedAtMs)
        // Shown before either follow-up read: expected lock, not asleep, age still the previous read.
        assertEquals(false, during.first()?.locked)
        assertEquals(false, during.first()?.asleep)
        assertEquals(snap.updatedAtMs, during.first()?.updatedAtMs)
        assertEquals(70, during[1]?.batteryPct)
        assertEquals(80, c.ui.value.snapshot!!.batteryPct)
        assertEquals(false, c.ui.value.snapshot!!.locked)
        assertEquals(text(R.string.home_updated, text(R.string.age_now)), c.ui.value.updated)
        assertFalse(c.ui.value.busy)
    }

    @Test fun openingAndAdjustingChargeDoesNotSendOrWake() = runTest {
        val rec = Rec()
        val stored = snap.copy(charging = true, chargeLimitPct = 80, chargingAmps = 16, chargingAmpsMax = 32)
        val c = controller(rec, stored = stored)
        c.open()
        c.adjustChargeLimit(+1)
        c.adjustChargeLimit(+1)
        c.adjustChargingAmps(-1)
        runCurrent()
        assertEquals(listOf(RefreshTrigger.APP_OPEN), rec.refreshes)
        assertTrue(rec.sent.isEmpty())
        assertEquals(90, c.ui.value.pendingChargeLimit)
        assertEquals(15, c.ui.value.pendingChargingAmps)
    }

    @Test fun confirmingTheChargeLimitSendsOnlyThatCommand() = runTest {
        val rec = Rec()
        val messages = mutableListOf<UiText?>()
        lateinit var c: HomeController
        val charging = snap.copy(charging = true, chargeLimitPct = 80)
        c = HomeController(
            refresh = { charging },
            snapshot = { charging },
            execute = { cmd, _ -> rec.sent += cmd; messages += c.ui.value.message; RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
            usage = { null }, scope = this, nowMs = { now },
        )
        c.open()
        c.confirmChargeLimit()
        c.adjustChargeLimit(+1)
        c.confirmChargeLimit()
        assertEquals(listOf(text(R.string.progress_running, text(R.string.command_set_charge_limit, 85))), messages)
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetChargeLimit(85)), rec.sent)
        assertEquals(null, c.ui.value.pendingChargeLimit)
    }

    @Test fun confirmingTheChargingCurrentSendsOnlyThatCommand() = runTest {
        val rec = Rec()
        val messages = mutableListOf<UiText?>()
        lateinit var c: HomeController
        val charging = snap.copy(charging = true, chargingAmps = 16, chargingAmpsMax = 32)
        c = HomeController(
            refresh = { charging },
            snapshot = { charging },
            execute = { cmd, _ -> rec.sent += cmd; messages += c.ui.value.message; RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
            usage = { null }, scope = this, nowMs = { now },
        )
        c.open()
        c.adjustChargingAmps(-6)
        c.confirmChargingAmps()
        assertEquals(listOf(text(R.string.progress_running, text(R.string.command_set_charging_amps, 10))), messages)
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetChargingAmps(10)), rec.sent)
        assertEquals(null, c.ui.value.pendingChargingAmps)
    }

    @Test fun chargeLimitStepsClampAndAReturnToTheCarClearsTheChange() = runTest {
        val low = controller(stored = snap.copy(charging = true, chargeLimitPct = 50))
        low.open()
        low.adjustChargeLimit(-1)
        assertEquals(null, low.ui.value.pendingChargeLimit)
        val high = controller(stored = snap.copy(charging = true, chargeLimitPct = 95))
        high.open()
        high.adjustChargeLimit(+1)
        assertEquals(100, high.ui.value.pendingChargeLimit)
        high.adjustChargeLimit(+1)
        assertEquals(100, high.ui.value.pendingChargeLimit)
        val back = controller(stored = snap.copy(charging = true, chargeLimitPct = 80))
        back.open()
        back.adjustChargeLimit(+1)
        back.adjustChargeLimit(-1)
        assertEquals(null, back.ui.value.pendingChargeLimit)
    }

    @Test fun chargingCurrentClampsToTheCarsMaximumAndTheFloor() = runTest {
        val top = controller(stored = snap.copy(charging = true, chargingAmps = 32, chargingAmpsMax = 32))
        top.open()
        top.adjustChargingAmps(+1)
        assertEquals(null, top.ui.value.pendingChargingAmps)
        val floor = controller(stored = snap.copy(charging = true, chargingAmps = 5, chargingAmpsMax = 32))
        floor.open()
        floor.adjustChargingAmps(-1)
        assertEquals(null, floor.ui.value.pendingChargingAmps)
        val reported = controller(stored = snap.copy(charging = true, chargingAmps = 1, chargingAmpsMax = 32))
        reported.open()
        reported.adjustChargingAmps(+1)
        assertEquals(6, reported.ui.value.pendingChargingAmps)
    }

    @Test fun unknownChargeValuesStepFromASafeDraft() = runTest {
        val c = controller(stored = snap.copy(charging = true))
        c.open()
        c.adjustChargeLimit(+1)
        assertEquals(85, c.ui.value.pendingChargeLimit)
        c.adjustChargingAmps(-1)
        assertEquals(5, c.ui.value.pendingChargingAmps)
    }

    @Test fun aFailedChargeChangeStaysPending() = runTest {
        val charging = snap.copy(charging = true, chargeLimitPct = 80)
        val c = HomeController(
            refresh = { charging },
            snapshot = { charging },
            execute = { _, _ -> RouteOutcome.OutOfRange },
            usage = { null }, scope = this, nowMs = { now },
        )
        c.open()
        c.adjustChargeLimit(+1)
        c.confirmChargeLimit()
        assertEquals(85, c.ui.value.pendingChargeLimit)
        assertEquals(text(R.string.outcome_out_of_range), c.ui.value.message)
        assertTrue(c.ui.value.messageIsError)
    }

    @Test fun confirmWhileBusyDoesNotSendTheChargeLimitTwice() = runTest {
        val sent = mutableListOf<VehicleCommand>()
        lateinit var c: HomeController
        val charging = snap.copy(charging = true, chargeLimitPct = 80)
        c = HomeController(
            refresh = { charging },
            snapshot = { charging },
            execute = { cmd, _ ->
                sent += cmd
                c.confirmChargeLimit()
                RouteOutcome.Done(CommandResult.Ok, Channel.BLE)
            },
            usage = { null }, scope = this, nowMs = { now },
        )
        c.open()
        c.adjustChargeLimit(+1)
        c.confirmChargeLimit()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetChargeLimit(85)), sent)
    }

    @Test fun chargeControlsShowOnlyWhileCharging() = runTest {
        val idle = controller(stored = snap.copy(charging = false, chargeLimitPct = 80, chargingAmps = 16))
        idle.open()
        assertFalse(idle.ui.value.showChargeControls)
        idle.adjustChargeLimit(+1)
        idle.adjustChargingAmps(-1)
        assertEquals(null, idle.ui.value.pendingChargeLimit)
        assertEquals(null, idle.ui.value.pendingChargingAmps)

        val unknown = controller(stored = snap.copy(charging = null, chargeLimitPct = 80, chargingAmps = 16))
        unknown.open()
        assertFalse(unknown.ui.value.showChargeControls)
        unknown.adjustChargeLimit(+1)
        unknown.adjustChargingAmps(-1)
        assertEquals(null, unknown.ui.value.pendingChargeLimit)
        assertEquals(null, unknown.ui.value.pendingChargingAmps)

        val charging = controller(stored = snap.copy(charging = true, chargeLimitPct = 80, chargingAmps = 16))
        charging.open()
        assertTrue(charging.ui.value.showChargeControls)
    }

    @Test fun openingHomeDoesNotSendWinterClimateCommands() = runTest {
        val rec = Rec()
        val c = controller(rec, stored = snap.copy(climateOn = true, maxDefrostOn = false, steeringWheelHeater = false))
        c.open()
        runCurrent()
        assertEquals(listOf(RefreshTrigger.APP_OPEN), rec.refreshes)
        assertTrue(rec.sent.isEmpty())
    }

    @Test fun cyclingSeatsDoesNotSendUntilTheHold() = runTest {
        val rec = Rec()
        val stored = snap.copy(seatHeaterLeft = 0, seatHeatersSupported = true, autoSeatClimateSupported = true)
        val c = controller(rec, stored = stored)
        c.open()
        c.cycleSeat(left = true)
        c.cycleSeat(left = true)
        runCurrent()
        assertTrue(rec.sent.isEmpty())
        assertEquals(SeatHeatChoice.MED, c.ui.value.pendingSeatLeft)
        c.confirmSeat(left = true)
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetSeatHeater(left = true, level = 2)), rec.sent)
        assertEquals(null, c.ui.value.pendingSeatLeft)
    }

    @Test fun wheelToggleIsAllowedBeforeTelemetryArrives() = runTest {
        val rec = Rec()
        val c = controller(rec, stored = snap)
        c.open()
        c.toggleSteeringWheelHeater()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SteeringWheelHeater(true)), rec.sent)
    }

    @Test fun wheelToggleIsIgnoredWhenTheCarHasNoHeater() = runTest {
        val rec = Rec()
        val c = controller(rec, stored = snap.copy(steeringWheelHeaterSupported = false))
        c.open()
        c.toggleSteeringWheelHeater()
        assertTrue(rec.sent.isEmpty())
    }

    @Test fun keeperSelectionWaitsForTheHold() = runTest {
        val rec = Rec()
        val c = controller(rec, stored = snap.copy(climateKeeper = ClimateKeeperMode.OFF))
        c.open()
        c.selectKeeper(ClimateKeeperMode.DOG)
        runCurrent()
        assertTrue(rec.sent.isEmpty())
        assertEquals(ClimateKeeperMode.DOG, c.ui.value.pendingKeeper)
        c.confirmKeeper()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.SetClimateKeeper(ClimateKeeperMode.DOG)), rec.sent)
        assertEquals(null, c.ui.value.pendingKeeper)
    }

    @Test fun maxDefrostHoldSendsTheOppositeOfTheKnownState() = runTest {
        val rec = Rec()
        val c = controller(rec, stored = snap.copy(maxDefrostOn = true))
        c.open()
        c.toggleMaxDefrost()
        assertEquals(listOf<VehicleCommand>(VehicleCommand.MaxDefrost(false)), rec.sent)
    }

    @Test fun seatCoolerAndOverheatWaitForTheHoldAndSeasonOverrideNeverSends() = runTest {
        val rec = Rec()
        val stored = snap.copy(
            outsideTempC = 25.0f,
            seatCoolerLeft = 0,
            seatCoolersSupported = true,
            cabinOverheatProtection = dev.giack.teslawear.protocol.CabinOverheatMode.OFF,
            cabinOverheatSupported = true,
        )
        val c = controller(rec, stored = stored)
        c.open()
        c.selectClimateSeason(dev.giack.teslawear.core.ClimateSeason.COLD)
        assertEquals(dev.giack.teslawear.core.ClimateSeason.COLD, c.ui.value.climateSeasonOverride)
        c.selectClimateSeason(null)
        assertEquals(null, c.ui.value.climateSeasonOverride)

        c.cycleSeatCooler(left = true)
        c.cycleSeatCooler(left = true)
        c.selectOverheat(dev.giack.teslawear.protocol.CabinOverheatMode.FAN_ONLY)
        runCurrent()
        assertTrue(rec.sent.isEmpty())
        assertEquals(dev.giack.teslawear.core.SeatCoolChoice.MED, c.ui.value.pendingCoolLeft)
        assertEquals(dev.giack.teslawear.protocol.CabinOverheatMode.FAN_ONLY, c.ui.value.pendingOverheat)

        c.confirmSeatCooler(left = true)
        c.confirmOverheat()
        assertEquals(
            listOf<VehicleCommand>(
                VehicleCommand.SetSeatCooler(left = true, level = 2),
                VehicleCommand.SetCabinOverheatProtection(dev.giack.teslawear.protocol.CabinOverheatMode.FAN_ONLY),
            ),
            rec.sent,
        )
        assertEquals(null, c.ui.value.pendingCoolLeft)
        assertEquals(null, c.ui.value.pendingOverheat)
    }

    @Test fun pendingChargeDraftsClearWhenChargingStops() = runTest {
        var current = snap.copy(charging = true, chargeLimitPct = 80, chargingAmps = 16, chargingAmpsMax = 32)
        val c = HomeController(
            refresh = { current },
            snapshot = { current },
            execute = { _, _ -> RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
            usage = { null }, scope = this, nowMs = { now },
        )
        c.open()
        c.adjustChargeLimit(+1)
        c.adjustChargingAmps(-2)
        assertTrue(c.ui.value.showChargeControls)
        assertEquals(85, c.ui.value.pendingChargeLimit)
        assertEquals(14, c.ui.value.pendingChargingAmps)

        current = current.copy(charging = false, updatedAtMs = now + 1_000)
        c.refreshNow()
        assertFalse(c.ui.value.showChargeControls)
        assertEquals(null, c.ui.value.pendingChargeLimit)
        assertEquals(null, c.ui.value.pendingChargingAmps)
    }

    @Test fun aConfirmedLimitIsShownBeforeTheReadReturns() = runTest {
        var stored = snap.copy(chargeLimitPct = 80, chargeDoneAtMs = now + 60_000, charging = true)
        val c = HomeController(
            refresh = { stored },
            snapshot = { stored },
            execute = { _, _ -> RouteOutcome.Done(CommandResult.Ok, Channel.BLE) },
            usage = { null }, scope = this, nowMs = { now },
            save = { stored = it },
            refreshAfter = { _, _ -> stored },
        )
        c.open()
        c.adjustChargeLimit(+1)
        c.confirmChargeLimit()
        assertEquals(85, stored.chargeLimitPct)
        assertEquals(null, stored.chargeDoneAtMs)
        assertEquals("limit:85", stored.pendingCommand)
        assertEquals(85, c.ui.value.snapshot!!.chargeLimitPct)
        assertEquals(null, c.ui.value.pendingChargeLimit)
        assertFalse(c.ui.value.busy)
    }
}
