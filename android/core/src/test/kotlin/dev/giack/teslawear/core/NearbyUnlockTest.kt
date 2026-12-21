package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.Domain
import dev.giack.teslawear.protocol.VehicleCommand
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unlock in "When nearby": off until a hold arms it, one shot, then disarmed, and only over the
 * VCSEC path the other nearby commands use. Nothing here wakes the car or calls the cloud.
 */
class NearbyUnlockTest {
    private val t0 = 1_000_000L
    private val window = NearbyArm.DEFAULT_WINDOW_MS

    @Test fun unlockIsOffUntilArmed() {
        val arm = NearbyArm(MemoryNearbyStore())
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0))
        assertFalse(VehicleCommand.WakeVehicle.isNearbySafe())
        assertTrue(VehicleCommand.Unlock.isNearbySafe())
        assertEquals(Domain.VCSEC, VehicleCommand.Unlock.domain)
        assertEquals(VehicleCommand.Unlock, NearbyCommands.command("unlock"))
    }

    @Test fun armingUnlockFiresOnceThenDisarms() {
        val arm = NearbyArm(MemoryNearbyStore())
        assertTrue(arm.arm("unlock", t0))
        assertEquals(Armed("unlock", t0 + window), arm.armed)
        assertEquals(Detection.Fire("unlock"), arm.onDetected(t0 + 1))
        assertEquals(Detection.Idle, arm.onDetected(t0 + 2))
        assertEquals(AttemptEnd.Done(SendResult.SENT), arm.finish(SendResult.SENT, t0 + 2))
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0 + 3))
    }

    @Test fun aSecondSightingAfterASuccessfulUnlockDoesNotSendAgain() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("unlock", t0)
        val sent = mutableListOf<String>()
        val dispatch = NearbyDispatch({ code -> sent += code; SendResult.SENT })
        assertEquals(DispatchOutcome.Sent("unlock", SendResult.SENT), dispatch.onDetected(arm, t0 + 1))
        assertEquals(DispatchOutcome.Idle, dispatch.onDetected(arm, t0 + 2))
        assertEquals(listOf("unlock"), sent)
        assertNull(arm.armed)
    }

    @Test fun unlockAtTheDeadlineStillFiresAndAMomentLaterExpires() {
        val arm = NearbyArm(MemoryNearbyStore())
        assertTrue(arm.arm("unlock", t0))
        assertEquals(Detection.Fire("unlock"), arm.onDetected(t0 + window))
        assertEquals(AttemptEnd.Done(SendResult.SENT), arm.finish(SendResult.SENT, t0 + window))
        assertNull(arm.armed)
        assertTrue(arm.arm("unlock", t0))
        assertEquals(Detection.Expired("unlock"), arm.onDetected(t0 + window + 1))
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0 + window + 2))
    }

    @Test fun expiryJobClearsAnUnlockThatNeverSawTheCar() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("unlock", t0)
        assertNull(arm.expireIfDue(t0 + window))
        assertEquals(Armed("unlock", t0 + window), arm.expireIfDue(t0 + window + 1))
        assertNull(arm.armed)
    }

    @Test fun cancelDisarmsUnlockBeforeTheCarAppears() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("unlock", t0)
        arm.cancel()
        assertNull(arm.armed)
        assertEquals(Detection.Idle, arm.onDetected(t0 + 1))
    }

    @Test fun anUncertainUnlockIsNotRetried() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("unlock", t0)
        var calls = 0
        val dispatch = NearbyDispatch({
            calls++
            SendResult.UNCERTAIN
        })
        assertEquals(DispatchOutcome.Sent("unlock", SendResult.UNCERTAIN), dispatch.onDetected(arm, t0 + 1))
        assertEquals(1, calls)
        assertNull(arm.armed)
    }

    @Test fun unlockFarAwayIsArmedAndNotSentUntilTheCarIsSeen() = runTest {
        val platform = RecordingPlatform(near = false)
        val sent = mutableListOf<String>()
        val controller = NearbyController(NearbyArm(MemoryNearbyStore()), NearbyDispatch({ sent += it; SendResult.SENT }), platform)
        assertEquals(ArmResult.Armed(Armed("unlock", t0 + window)), controller.arm("unlock", t0))
        assertEquals(emptyList<String>(), sent)
        assertEquals("unlock", controller.armed?.code)
        controller.onCarSeen(t0 + 1_000)
        controller.onCarSeen(t0 + 2_000)
        assertEquals(listOf("unlock"), sent)
        assertNull(controller.armed)
        assertTrue(platform.calls.any { it.startsWith("result:") })
        assertTrue("stop" in platform.calls)
    }

    @Test fun unlockNextToTheCarSendsOnceAndDoesNotKeepWatching() = runTest {
        val platform = RecordingPlatform(near = true)
        val sent = mutableListOf<String>()
        val controller = NearbyController(NearbyArm(MemoryNearbyStore()), NearbyDispatch({ sent += it; SendResult.SENT }), platform)
        assertEquals(ArmResult.Fired(DispatchOutcome.Sent("unlock", SendResult.SENT)), controller.arm("unlock", t0))
        assertEquals(listOf("unlock"), sent)
        assertNull(controller.armed)
        assertFalse(platform.calls.contains("watch"))
    }

    @Test fun unlockAfterTheWindowSendsNothing() = runTest {
        val platform = RecordingPlatform()
        val sent = mutableListOf<String>()
        val controller = NearbyController(NearbyArm(MemoryNearbyStore()), NearbyDispatch({ sent += it; SendResult.SENT }), platform)
        controller.arm("unlock", t0)
        controller.onCarSeen(t0 + window + 1)
        assertEquals(emptyList<String>(), sent)
        assertNull(controller.armed)
        assertEquals(DispatchOutcome.Expired("unlock"), platform.results.single())
    }

    @Test fun wakeAndInfotainmentStayOffTheNearbyPath() {
        val arm = NearbyArm(MemoryNearbyStore())
        listOf("wake", "climate", "horn", "door", "limit:80", "amps:16").forEach { code ->
            assertFalse(code, arm.arm(code, t0))
            assertNull(arm.armed)
        }
        assertFalse(VehicleCommand.WakeVehicle.isNearbySafe())
        assertFalse(VehicleCommand.ClimateOn.isNearbySafe())
        assertFalse(VehicleCommand.SetChargeLimit(80).isNearbySafe())
    }

    /** Records platform calls. The send itself is the only place a command can leave the watch. */
    private class RecordingPlatform(private val near: Boolean = false) : NearbyPlatform {
        val calls = mutableListOf<String>()
        val results = mutableListOf<DispatchOutcome>()
        override fun supported() = true
        override fun knownCar() = true
        override suspend fun notificationsAllowed() = true
        override suspend fun probe() = RangeReading(if (near) BleRange.HERE else BleRange.AWAY)
        override fun startWatching(): Boolean { calls += "watch"; return true }
        override fun stopWatching() { calls += "stop" }
        override fun showArmed(armed: Armed) { calls += "armed:${armed.code}" }
        override fun showRangeUnchecked(armed: Armed) { calls += "unchecked:${armed.code}" }
        override fun showResult(outcome: DispatchOutcome) { calls += "result:$outcome"; results += outcome }
        override fun clearArmed() { calls += "clear" }
        override fun scheduleExpiry(armed: Armed) { calls += "expiry" }
        override fun cancelExpiry() { calls += "cancelExpiry" }
        override fun scheduleRecheck(delayMs: Long) { calls += "recheck" }
        override fun cancelRecheck() { calls += "cancelRecheck" }
    }
}
