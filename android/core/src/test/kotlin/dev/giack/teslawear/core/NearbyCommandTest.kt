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
        assertEquals(Detection.Fire("trunk-off"), NearbyArm(store).onDetected(t0 + 1))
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

    @Test fun onlyFrunkTrunkAndLockAreNearbySafe() {
        assertEquals(
            setOf<VehicleCommand>(VehicleCommand.OpenFrunk, VehicleCommand.OpenTrunk, VehicleCommand.CloseTrunk, VehicleCommand.Lock),
            everyCommand.filter { it.isNearbySafe() }.toSet(),
        )
    }

    @Test fun unsafeCommandsAreRefused() {
        listOf(
            VehicleCommand.Unlock, VehicleCommand.ClimateOn, VehicleCommand.UnlatchDriverDoor, VehicleCommand.Honk, VehicleCommand.WakeVehicle,
        ).forEach { assertFalse("$it", it.isNearbySafe()) }
        val arm = NearbyArm(MemoryNearbyStore())
        listOf("unlock", "climate", "door", "horn", "wake", "", "temp:21.0", "port").forEach { code ->
            assertFalse(code, arm.arm(code, t0))
            assertNull(code, arm.armed)
        }
    }

    @Test fun refusingAnUnsafeCommandKeepsTheArmedOne() {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        assertFalse(arm.arm("unlock", t0 + 1))
        assertEquals("frunk", arm.armed?.code)
    }

    @Test fun everyNearbySafeCommandIsVcsecAndHasACode() {
        everyCommand.filter { it.isNearbySafe() }.forEach { cmd ->
            assertEquals("$cmd", Domain.VCSEC, cmd.domain)
            assertEquals(cmd, NearbyCommands.command(cmd.stateCode()!!))
        }
        assertEquals(setOf("frunk", "trunk", "trunk-off", "lock"), NearbyCommands.CODES)
    }

    @Test fun aBleLinkWithoutALocalSendFails() = runTest {
        assertEquals(CommandResult.Failed("local send not supported"), FakeBle().sendLocal(VehicleCommand.OpenFrunk))
    }

    @Test fun dispatchDisarmsBeforeSendingAndSendsOnce() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("frunk", t0)
        val sent = mutableListOf<String>()
        val armedDuringSend = mutableListOf<Armed?>()
        val dispatch = NearbyDispatch { code -> sent += code; armedDuringSend += arm.armed; SendResult.SENT }
        assertEquals(DispatchOutcome.Sent("frunk", SendResult.SENT), dispatch.onDetected(arm, t0 + 1))
        assertEquals(DispatchOutcome.Idle, dispatch.onDetected(arm, t0 + 2))
        assertEquals(listOf("frunk"), sent)
        assertEquals(listOf<Armed?>(null), armedDuringSend)
    }

    @Test fun dispatchAfterTheDeadlineDoesNotSend() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("lock", t0)
        var calls = 0
        val dispatch = NearbyDispatch { calls++; SendResult.SENT }
        assertEquals(DispatchOutcome.Expired("lock"), dispatch.onDetected(arm, t0 + window + 1))
        assertEquals(0, calls)
    }

    @Test fun aFailedSendIsNotRetried() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("trunk", t0)
        var calls = 0
        val dispatch = NearbyDispatch { calls++; SendResult.NOT_SENT }
        assertEquals(DispatchOutcome.Sent("trunk", SendResult.NOT_SENT), dispatch.onDetected(arm, t0 + 1))
        assertEquals(DispatchOutcome.Idle, dispatch.onDetected(arm, t0 + 2))
        assertEquals(1, calls)
    }

    @Test fun aSendThatThrowsIsUncertainAndStaysDisarmed() = runTest {
        val arm = NearbyArm(MemoryNearbyStore())
        arm.arm("trunk", t0)
        val dispatch = NearbyDispatch { throw IllegalStateException("link down") }
        assertEquals(DispatchOutcome.Sent("trunk", SendResult.UNCERTAIN), dispatch.onDetected(arm, t0 + 1))
        assertNull(arm.armed)
    }
}
