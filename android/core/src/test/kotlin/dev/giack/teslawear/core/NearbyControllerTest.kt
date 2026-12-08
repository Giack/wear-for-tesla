package dev.giack.teslawear.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyControllerTest {
    private val t0 = 5_000_000L
    private val window = NearbyArm.DEFAULT_WINDOW_MS

    /** Records every platform call in order, so tests can check what happened and when. */
    private class FakePlatform(
        var supported: Boolean = true,
        var knownCar: Boolean = true,
        var notifications: Boolean = true,
        var near: Boolean = false,
        var association: Association = Association.ASSOCIATED,
        var watchStarts: Boolean = true,
        var currentCarId: Int = CAR_ID,
        var unchecked: Boolean = false,
        var recheckInMs: Long? = null,
    ) : NearbyPlatform {
        val calls = mutableListOf<String>()
        var probes = 0
        override fun supported() = supported
        override fun knownCar() = knownCar
        override suspend fun notificationsAllowed(): Boolean { calls += "notifications"; return notifications }
        override suspend fun probe(): RangeReading {
            probes++
            calls += "probe"
            return when {
                unchecked -> RangeReading(BleRange.UNCHECKED, recheckInMs)
                near -> RangeReading(BleRange.HERE)
                else -> RangeReading(BleRange.AWAY)
            }
        }
        override suspend fun ensureAssociated(): Association { calls += "associate"; return association }
        override fun startWatching(): Boolean { calls += "watch"; return watchStarts }
        override fun stopWatching() { calls += "stop" }
        override fun showArmed(armed: Armed) { calls += "armed:${armed.code}" }
        override fun showRangeUnchecked(armed: Armed) { calls += "unchecked:${armed.code}" }
        override fun showResult(outcome: DispatchOutcome) { calls += "result:$outcome" }
        override fun clearArmed() { calls += "clear" }
        override fun scheduleExpiry(armed: Armed) { calls += "expiry:${armed.deadlineMs}" }
        override fun cancelExpiry() { calls += "cancelExpiry" }
        override fun scheduleRecheck(delayMs: Long) { calls += "recheck:$delayMs" }
        override fun cancelRecheck() { calls += "cancelRecheck" }
        override fun isCurrentCar(associationId: Int) = associationId == currentCarId
        override fun forgetCar() { calls += "disassociate" }
    }

    private class Sender(var result: SendResult = SendResult.SENT) {
        val sent = mutableListOf<String>()
        var log: MutableList<String>? = null
        suspend fun send(code: String): SendResult { sent += code; log?.add("send:$code"); return result }
    }

    private companion object { const val CAR_ID = 7 }

    private fun controller(platform: FakePlatform, sender: Sender = Sender(), store: NearbyStore = MemoryNearbyStore()) =
        NearbyController(NearbyArm(store), NearbyDispatch(sender::send), platform).also { sender.log = platform.calls }

    @Test fun armingFarAwayWatchesForTheCarAndSchedulesExpiry() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        assertEquals(ArmResult.Armed(Armed("frunk", t0 + window)), c.arm("frunk", t0))
        assertEquals(listOf("notifications", "probe", "associate", "watch", "armed:frunk", "expiry:${t0 + window}"), p.calls)
        assertEquals(emptyList<String>(), s.sent)
        assertEquals("frunk", c.armed?.code)
    }

    @Test fun armingNextToTheCarFiresAtOnceWithoutWatching() = runTest {
        val p = FakePlatform(near = true)
        val s = Sender()
        val c = controller(p, s)
        val result = c.arm("lock", t0)
        assertEquals(ArmResult.Fired(DispatchOutcome.Sent("lock", SendResult.SENT)), result)
        assertEquals(listOf("lock"), s.sent)
        assertTrue("watch" !in p.calls)
        assertNull(c.armed)
    }

    @Test fun nextToTheCarItFiresEvenIfTheAssociationIsRefused() = runTest {
        val p = FakePlatform(near = true, association = Association.REFUSED)
        val s = Sender()
        assertEquals(ArmResult.Fired(DispatchOutcome.Sent("frunk", SendResult.SENT)), controller(p, s).arm("frunk", t0))
        assertEquals(listOf("frunk"), s.sent)
    }

    @Test fun nextToTheCarItSendsBeforeAskingForConsent() = runTest {
        // The consent dialog can take a while; the car may leave meanwhile, so the send goes first.
        val p = FakePlatform(near = true)
        controller(p).arm("frunk", t0)
        assertTrue(p.calls.indexOf("send:frunk") < p.calls.indexOf("associate"))
    }

    @Test fun anotherAssociationAppearingIsIgnored() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("frunk", t0)
        p.calls.clear()
        c.onCarAppeared(CAR_ID + 1, t0 + 1)
        assertEquals(emptyList<String>(), s.sent)
        assertEquals(emptyList<String>(), p.calls)
        assertEquals("frunk", c.armed?.code)
    }

    @Test fun forgettingTheCarDisarmsStopsWatchingAndDropsTheConsent() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("frunk", t0)
        p.calls.clear()
        c.forget()
        assertNull(c.armed)
        assertEquals(listOf("stop", "cancelExpiry", "cancelRecheck", "clear", "disassociate"), p.calls)
        c.onCarAppeared(CAR_ID, t0 + 1)
        assertEquals(emptyList<String>(), s.sent)
    }

    @Test fun theExpiryJobAfterASendDoesNothing() = runTest {
        val p = FakePlatform()
        val c = controller(p)
        c.arm("frunk", t0)
        c.onCarAppeared(CAR_ID, t0 + 1)
        p.calls.clear()
        c.onExpiryDue(t0 + window + 1)
        // No "expired" notification may replace the "sent" one.
        assertEquals(emptyList<String>(), p.calls)
    }

    @Test fun cancellingDuringTheSendStillSendsOnceAndStaysDisarmed() = runTest {
        val p = FakePlatform()
        lateinit var c: NearbyController
        val sent = mutableListOf<String>()
        c = NearbyController(NearbyArm(MemoryNearbyStore()), NearbyDispatch({ code -> sent += code; c.cancel(); SendResult.SENT }), p)
        c.arm("trunk", t0)
        c.onCarAppeared(CAR_ID, t0 + 1)
        c.onCarAppeared(CAR_ID, t0 + 2)
        assertEquals(listOf("trunk"), sent)
        assertNull(c.armed)
    }

    @Test fun oneProbeOnlyEvenWhenItFindsNothing() = runTest {
        val p = FakePlatform(near = false)
        controller(p).arm("trunk", t0)
        assertEquals(1, p.probes)
    }

    @Test fun unsupportedWatchesDoNotArm() = runTest {
        val p = FakePlatform(supported = false)
        val c = controller(p)
        assertEquals(ArmResult.Unavailable, c.arm("frunk", t0))
        assertEquals(emptyList<String>(), p.calls)
        assertNull(c.armed)
    }

    @Test fun withoutAKnownCarNothingIsScannedOrAssociated() = runTest {
        val p = FakePlatform(knownCar = false)
        val c = controller(p)
        assertEquals(ArmResult.NoCar, c.arm("frunk", t0))
        assertEquals(emptyList<String>(), p.calls)
        assertNull(c.armed)
    }

    @Test fun withoutNotificationsItDoesNotArm() = runTest {
        val p = FakePlatform(notifications = false)
        val c = controller(p)
        assertEquals(ArmResult.NeedsPermission, c.arm("frunk", t0))
        assertEquals(listOf("notifications"), p.calls)
        assertNull(c.armed)
    }

    @Test fun aRefusedAssociationDoesNotArm() = runTest {
        val p = FakePlatform(association = Association.REFUSED)
        val c = controller(p)
        assertEquals(ArmResult.NeedsPermission, c.arm("frunk", t0))
        assertNull(c.armed)
        assertTrue("watch" !in p.calls)
    }

    @Test fun anAssociationThatCannotFindTheCarDoesNotArm() = runTest {
        val p = FakePlatform(association = Association.NOT_FOUND)
        val c = controller(p)
        // The system chooser needs the car in range: the first arm has to happen next to it.
        assertEquals(ArmResult.FirstTimeNearCar, c.arm("frunk", t0))
        assertNull(c.armed)
    }

    @Test fun ifWatchingCannotStartTheArmIsUndone() = runTest {
        val p = FakePlatform(watchStarts = false)
        val c = controller(p)
        assertEquals(ArmResult.Unavailable, c.arm("frunk", t0))
        assertNull(c.armed)
    }

    @Test fun unsafeCommandsAreRefusedBeforeAnyPlatformCall() = runTest {
        val p = FakePlatform()
        listOf("unlock", "climate", "horn", "door", "wake").forEach {
            assertEquals(ArmResult.Refused, controller(p).arm(it, t0))
        }
        assertEquals(emptyList<String>(), p.calls)
    }

    @Test fun theCarAppearingSendsOnceThenStopsWatching() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("frunk", t0)
        p.calls.clear()
        c.onCarAppeared(CAR_ID, t0 + 1_000)
        c.onCarAppeared(CAR_ID, t0 + 2_000)
        assertEquals(listOf("frunk"), s.sent)
        // Watching stops only after the send, so the system keeps the process up while it runs.
        assertEquals(
            listOf("send:frunk", "result:${DispatchOutcome.Sent("frunk", SendResult.SENT)}", "stop", "cancelExpiry", "cancelRecheck", "stop"),
            p.calls,
        )
    }

    @Test fun theCarAppearingAfterTheDeadlineSendsNothing() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("lock", t0)
        p.calls.clear()
        c.onCarAppeared(CAR_ID, t0 + window + 1)
        assertEquals(emptyList<String>(), s.sent)
        assertEquals(listOf("result:${DispatchOutcome.Expired("lock")}", "stop", "cancelExpiry", "cancelRecheck"), p.calls)
    }

    @Test fun aFailedSendIsRetriedAtMostTwiceAndNotSentOnlyAtTheEnd() = runTest {
        val p = FakePlatform()
        val s = Sender(SendResult.NOT_SENT)
        val c = controller(p, s)
        c.arm("trunk", t0)
        p.calls.clear()
        c.onCarAppeared(CAR_ID, t0 + 1)
        c.onCarAppeared(CAR_ID, t0 + 2)
        assertEquals(listOf("trunk", "trunk", "trunk"), s.sent)
        assertEquals(1, p.calls.count { it.startsWith("result:") })
        assertTrue("result:${DispatchOutcome.Sent("trunk", SendResult.NOT_SENT)}" in p.calls)
        assertNull(c.armed)
    }

    @Test fun theExpiryJobDisarmsAndStopsWatching() = runTest {
        val p = FakePlatform()
        val c = controller(p)
        c.arm("frunk", t0)
        p.calls.clear()
        c.onExpiryDue(t0 + window + 1)
        assertNull(c.armed)
        assertEquals(listOf("stop", "cancelRecheck", "result:${DispatchOutcome.Expired("frunk")}"), p.calls)
    }

    @Test fun anEarlyExpiryJobLeavesTheArmAlone() = runTest {
        val p = FakePlatform()
        val c = controller(p)
        c.arm("frunk", t0)
        p.calls.clear()
        c.onExpiryDue(t0 + window)
        assertEquals("frunk", c.armed?.code)
        assertEquals(emptyList<String>(), p.calls)
    }

    @Test fun cancelDisarmsAndStopsEverything() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("frunk", t0)
        p.calls.clear()
        c.cancel()
        assertNull(c.armed)
        assertEquals(listOf("stop", "cancelExpiry", "cancelRecheck", "clear"), p.calls)
        c.onCarAppeared(CAR_ID, t0 + 1)
        assertEquals(emptyList<String>(), s.sent)
    }

    @Test fun aSecondArmReplacesTheFirst() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("frunk", t0)
        c.arm("lock", t0 + 1)
        c.onCarAppeared(CAR_ID, t0 + 2)
        assertEquals(listOf("lock"), s.sent)
    }

    @Test fun firingNextToTheCarClearsAnEarlierArm() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("frunk", t0)
        p.near = true
        p.calls.clear()
        c.arm("lock", t0 + 1)
        assertTrue("stop" in p.calls && "cancelExpiry" in p.calls)
        assertEquals(listOf("lock"), s.sent)
        c.onCarAppeared(CAR_ID, t0 + 2)
        assertEquals(listOf("lock"), s.sent)
    }

    @Test fun alreadyNearFiresOnceAndLeavingOrReappearingDoesNot() = runTest {
        val p = FakePlatform(near = true)
        val s = Sender()
        val c = controller(p, s)
        assertEquals(ArmResult.Fired(DispatchOutcome.Sent("frunk", SendResult.SENT)), c.arm("frunk", t0))
        c.onCarLeft(CAR_ID, t0 + 1)
        c.onCarAppeared(CAR_ID, t0 + 2)
        assertEquals(listOf("frunk"), s.sent)
    }

    @Test fun approachThenLeaveThenReappearDispatchesOnce() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("trunk", t0)
        c.onCarLeft(CAR_ID, t0 + 1)
        assertEquals(emptyList<String>(), s.sent)
        assertEquals("trunk", c.armed?.code)
        c.onCarAppeared(CAR_ID, t0 + 2)
        c.onCarLeft(CAR_ID, t0 + 3)
        c.onCarAppeared(CAR_ID, t0 + 4)
        assertEquals(listOf("trunk"), s.sent)
    }

    @Test fun theCommandFiresWithinTenSecondsOfTheCarEnteringRange() = runTest {
        val p = FakePlatform()
        val s = Sender()
        val c = controller(p, s)
        c.arm("lock", t0)
        val entered = t0 + 30_000
        val reported = entered + 1_500
        c.onCarAppeared(CAR_ID, reported)
        assertEquals(listOf("lock"), s.sent)
        assertTrue(reported - entered <= NearbyArm.APPEAR_LATENCY_MS)
    }

    @Test fun anUncheckedProbeArmsAndSaysSoAndSchedulesOneRecheck() = runTest {
        val p = FakePlatform(unchecked = true, recheckInMs = 12_000)
        val s = Sender()
        val c = controller(p, s)
        val result = c.arm("frunk", t0)
        assertEquals(ArmResult.ArmedUnconfirmed(Armed("frunk", t0 + window)), result)
        assertTrue("unchecked:frunk" in p.calls)
        assertTrue("recheck:12000" in p.calls)
        assertEquals(emptyList<String>(), s.sent)
        assertEquals("frunk", c.armed?.code)
    }

    @Test fun theRecheckFiresOnceWhenTheCarIsAlreadyHere() = runTest {
        val p = FakePlatform(unchecked = true, recheckInMs = 8_000)
        val s = Sender()
        val c = controller(p, s)
        c.arm("lock", t0)
        p.unchecked = false
        p.near = true
        c.onRecheck(t0 + 8_000)
        c.onRecheck(t0 + 9_000)
        c.onCarAppeared(CAR_ID, t0 + 10_000)
        assertEquals(listOf("lock"), s.sent)
    }

    @Test fun aSecondUncheckedRecheckIsNotScheduled() = runTest {
        val p = FakePlatform(unchecked = true, recheckInMs = 8_000)
        val c = controller(p)
        c.arm("frunk", t0)
        p.calls.clear()
        c.onRecheck(t0 + 8_000)
        assertTrue(p.calls.none { it.startsWith("recheck:") })
        assertEquals("frunk", c.armed?.code)
    }

    @Test fun anUncertainSendIsNotRetried() = runTest {
        val p = FakePlatform()
        val s = Sender(SendResult.UNCERTAIN)
        val c = controller(p, s)
        c.arm("frunk", t0)
        c.onCarAppeared(CAR_ID, t0 + 1)
        c.onCarAppeared(CAR_ID, t0 + 2)
        assertEquals(listOf("frunk"), s.sent)
        assertTrue("result:${DispatchOutcome.Sent("frunk", SendResult.UNCERTAIN)}" in p.calls)
    }
}
