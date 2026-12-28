package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.Domain
import dev.giack.teslawear.protocol.VehicleCommand
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyCommandTest {
    private val t0 = 1_000_000L
    private val window = NearbyArm.DEFAULT_WINDOW_MS

    /** Every command the app can send, so the allow-list is checked against all of them. */
    private val everyCommand: List<VehicleCommand> = listOf(
        VehicleCommand.Lock, VehicleCommand.Unlock, VehicleCommand.WakeVehicle, VehicleCommand.OpenFrunk,
        VehicleCommand.OpenTrunk, VehicleCommand.CloseTrunk, VehicleCommand.ClimateOn, VehicleCommand.ClimateOff,
        VehicleCommand.SetTemp(21f), VehicleCommand.ChargePortOpen, VehicleCommand.ChargePortClose,
        VehicleCommand.VentWindows, VehicleCommand.CloseWindows, VehicleCommand.FlashLights, VehicleCommand.Honk,
        VehicleCommand.SentryOn, VehicleCommand.SentryOff, VehicleCommand.ChargeStart, VehicleCommand.ChargeStop,
        VehicleCommand.SetChargeLimit(80), VehicleCommand.SetChargingAmps(16),
        VehicleCommand.MaxDefrost(true), VehicleCommand.SteeringWheelHeater(false),
        VehicleCommand.SetSeatHeater(true, 2), VehicleCommand.SetAutoSeatClimate(false, true),
        VehicleCommand.SetClimateKeeper(dev.giack.teslawear.protocol.ClimateKeeperMode.DOG),
        VehicleCommand.UnlatchDriverDoor,
    )

    @Test fun windowIsTenMinutes() = assertEquals(600_000L, window)

    @Test fun disarmedByDefaultAndADetectionDoesNothing() {
        val arm = NearbyArm(MemoryNearbyStore())
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0))
    }

    @Test fun detectionBeforeTheDeadlineFiresOnce() {
        val arm = NearbyArm(MemoryNearbyStore())
        assertTrue(arm.arm("frunk", t0))
        assertEquals(Detection.Fire("frunk"), arm.onDetected(t0 + window - 1))
        // A second report while that send is in flight does not send again.
        assertEquals(Detection.Idle, arm.onDetected(t0 + window - 1))
        assertEquals(AttemptEnd.Done(SendResult.SENT), arm.finish(SendResult.SENT, t0 + window - 1))
        assertEquals(Detection.Idle, arm.onDetected(t0 + window - 1))
        assertNull(arm.armed)
    }

    @Test fun detectionAtTheDeadlineStillFires() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("lock", t0)
        assertEquals(Detection.Fire("lock"), arm.onDetected(t0 + window))
    }

    @Test fun detectionAfterTheDeadlineExpiresAndDisarms() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("trunk", t0)
        assertEquals(Detection.Expired("trunk"), arm.onDetected(t0 + window + 1))
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0 + window + 2))
    }

    @Test fun cancelThenDetectionDoesNothing() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        arm.cancel()
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0 + 1))
    }

    @Test fun aSecondArmReplacesTheFirst() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        arm.arm("lock", t0 + 60_000)
        assertEquals(Armed("lock", t0 + 60_000 + window), arm.armed)
        assertEquals(Detection.Fire("lock"), arm.onDetected(t0 + 120_000))
    }

    @Test fun expiryIsMeasuredFromTheLatestArm() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        arm.arm("frunk", t0 + 300_000)
        assertEquals(Detection.Fire("frunk"), arm.onDetected(t0 + window + 1))
    }

    @Test fun theArmedStateSurvivesAProcessRestart() {
        val store = MemoryNearbyStore()
        NearbyArm(store).arm("trunk-off", t0)
        val restarted = NearbyArm(store)
        assertEquals(Detection.Fire("trunk-off"), restarted.onDetected(t0 + 1))
        assertEquals(AttemptEnd.Done(SendResult.SENT), restarted.finish(SendResult.SENT, t0 + 1))
        assertEquals(Detection.Idle, NearbyArm(store).onDetected(t0 + 2))
    }

    @Test fun expireIfDueOnlyClearsAPastDeadline() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        assertNull(arm.expireIfDue(t0 + window))
        assertEquals("frunk", arm.armed?.code)
        assertEquals(Armed("frunk", t0 + window), arm.expireIfDue(t0 + window + 1))
        assertNull(arm.armed)
    }

    /** Holds every reader inside load() until all threads have arrived, to force the race. */
    private class RacingStore(parties: Int) : NearbyStore {
        private val inner = MemoryNearbyStore()
        private val gate = java.util.concurrent.CyclicBarrier(parties)
        @Volatile var racing = false
        override fun load(): Armed? {
            val value = inner.load()
            // Every reader has read before any can clear. Bounded, so correct (serialized) code just
            // waits out the timeout instead of hanging.
            if (racing) runCatching { gate.await(1, java.util.concurrent.TimeUnit.SECONDS) }
            return value
        }
        override fun save(armed: Armed?) = inner.save(armed)
    }

    @Test fun concurrentDetectionsAndExpiryFireExactlyOnce() {
        repeat(3) {
            val store = RacingStore(parties = 3)
            val arm = NearbyArm(store)
            arm.arm("frunk", t0)
            store.racing = true
            val results = java.util.Collections.synchronizedList(mutableListOf<Any?>())
            val start = java.util.concurrent.CountDownLatch(1)
            val threads = listOf(
                Thread { start.await(); results += arm.onDetected(t0 + 1) },
                Thread { start.await(); results += arm.onDetected(t0 + 2) },
                // An expiry job whose clock is past the deadline, racing the detections: either it clears
                // the arm or a detection fires it, never both.
                Thread { start.await(); results += arm.expireIfDue(t0 + window + 1) },
            )
            threads.forEach(Thread::start)
            start.countDown()
            threads.forEach { it.join(10_000) }
            store.racing = false
            assertEquals(results.toString(), 1, results.count { it is Detection.Fire || it is Armed })
            assertEquals(results.toString(), 0, results.count { it is Detection.Expired })
            results.filterIsInstance<Detection.Fire>().forEach { arm.finish(SendResult.SENT, t0 + 1) }
            assertNull(arm.armed)
        }
    }

    @Test fun minutesLeftRoundsUpAndStopsAtZero() {
        val armed = Armed("frunk", t0 + window)
        assertEquals(10, armed.minutesLeft(t0))
        assertEquals(10, armed.minutesLeft(t0 + 1))
        assertEquals(1, armed.minutesLeft(t0 + window - 1))
        assertEquals(0, armed.minutesLeft(t0 + window))
        assertEquals(0, armed.minutesLeft(t0 + window + 60_000))
    }

    @Test fun onlyFrunkTrunkLockAndUnlockAreNearbySafe() {
        assertEquals(
            setOf<VehicleCommand>(
                VehicleCommand.OpenFrunk, VehicleCommand.OpenTrunk, VehicleCommand.CloseTrunk,
                VehicleCommand.Lock, VehicleCommand.Unlock,
            ),
            everyCommand.filter { it.isNearbySafe() }.toSet(),
        )
    }

    @Test fun unsafeCommandsAreRefused() {
        listOf(
            VehicleCommand.ClimateOn, VehicleCommand.UnlatchDriverDoor, VehicleCommand.Honk, VehicleCommand.WakeVehicle,
            VehicleCommand.SetChargeLimit(90), VehicleCommand.SetChargingAmps(16),
        ).forEach { assertFalse("$it", it.isNearbySafe()) }
        val arm = NearbyArm(MemoryNearbyStore())
        listOf("climate", "door", "horn", "wake", "", "temp:21.0", "port", "limit:90", "amps:16").forEach { code ->
            assertFalse(code, arm.arm(code, t0))
            assertNull(code, arm.armed)
        }
    }

    @Test fun refusingAnUnsafeCommandKeepsTheArmedOne() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        assertFalse(arm.arm("horn", t0 + 1))
        assertEquals("frunk", arm.armed?.code)
    }

    @Test fun everyNearbySafeCommandIsVcsecAndHasACode() {
        everyCommand.filter { it.isNearbySafe() }.forEach { cmd ->
            assertEquals("$cmd", Domain.VCSEC, cmd.domain)
            assertEquals(cmd, NearbyCommands.command(cmd.stateCode()!!))
        }
        assertEquals(setOf("frunk", "trunk", "trunk-off", "lock", "unlock"), NearbyCommands.CODES)
    }

    @Test fun aBleLinkWithoutALocalSendFails() = runTest {
        assertEquals(CommandResult.Failed("local send not supported"), FakeBle().sendLocal(VehicleCommand.OpenFrunk))
    }

    @Test fun dispatchClaimsTheArmBeforeSendingAndSendsOnce() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        val sent = mutableListOf<String>()
        val armedDuringSend = mutableListOf<Armed?>()
        val dispatch = NearbyDispatch({ code ->
            sent += code
            armedDuringSend += arm.armed
            assertEquals(Detection.Idle, arm.onDetected(t0 + 1))
            SendResult.SENT
        })
        assertEquals(DispatchOutcome.Sent("frunk", SendResult.SENT), dispatch.onDetected(arm, t0 + 1))
        assertEquals(DispatchOutcome.Idle, dispatch.onDetected(arm, t0 + 2))
        assertEquals(listOf("frunk"), sent)
        assertEquals(true, armedDuringSend.single()?.inFlight)
        assertNull(arm.armed)
    }

    @Test fun dispatchAfterTheDeadlineDoesNotSend() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("lock", t0)
        var calls = 0
        val dispatch = NearbyDispatch({ calls++; SendResult.SENT })
        assertEquals(DispatchOutcome.Expired("lock"), dispatch.onDetected(arm, t0 + window + 1))
        assertEquals(0, calls)
    }

    @Test fun aCertainFailureIsRetriedAtMostTwice() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("trunk", t0)
        var calls = 0
        val dispatch = NearbyDispatch({ calls++; SendResult.NOT_SENT })
        assertEquals(DispatchOutcome.Sent("trunk", SendResult.NOT_SENT), dispatch.onDetected(arm, t0 + 1))
        assertEquals(DispatchOutcome.Idle, dispatch.onDetected(arm, t0 + 2))
        assertEquals(NearbyArm.MAX_RETRIES + 1, calls)
        assertNull(arm.armed)
    }

    @Test fun retriesStopWhenTheWindowCloses() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        var now = t0 + 1
        var calls = 0
        val dispatch = NearbyDispatch(
            send = { calls++; now = t0 + window + 1; SendResult.NOT_SENT },
            clock = { now },
        )
        assertEquals(DispatchOutcome.Sent("frunk", SendResult.NOT_SENT), dispatch.onDetected(arm, t0 + 1))
        assertEquals(1, calls)
        assertNull(arm.armed)
    }

    @Test fun aSendThatThrowsIsUncertainAndStaysDisarmed() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("trunk", t0)
        var calls = 0
        val dispatch = NearbyDispatch({
            calls++
            throw IllegalStateException("link down")
        })
        assertEquals(DispatchOutcome.Sent("trunk", SendResult.UNCERTAIN), dispatch.onDetected(arm, t0 + 1))
        assertEquals(1, calls)
        assertNull(arm.armed)
    }

    @Test fun aSendInterruptedByProcessDeathIsNotSentAgain() = runTest {
        val arm = NearbyArm(MemoryNearbyStore(Armed("frunk", t0 + window, inFlight = true)))
        var calls = 0
        val dispatch = NearbyDispatch({ calls++; SendResult.SENT })
        assertEquals(DispatchOutcome.Sent("frunk", SendResult.UNCERTAIN), dispatch.onDetected(arm, t0 + 1))
        assertEquals(0, calls)
        assertNull(arm.armed)
    }

    @Test fun theFirstTryIsNotDelayedWhenTheCarEntersRange() = runTest {
        var now = t0
        val sentAt = mutableListOf<Long>()
        val arm = NearbyArm(MemoryNearbyStore())
        val dispatch = NearbyDispatch(
            send = { sentAt += now; SendResult.SENT },
            clock = { now },
            pause = { now += 1_000 },
        )
        arm.arm("lock", now)
        val entered = t0 + 45_000
        now = entered + 2_000
        dispatch.onDetected(arm, now)
        assertEquals(listOf(entered + 2_000), sentAt)
        assertTrue(sentAt.single() - entered <= NearbyArm.APPEAR_LATENCY_MS)
    }
}
