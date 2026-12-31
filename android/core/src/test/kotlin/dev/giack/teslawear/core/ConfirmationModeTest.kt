package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.VehicleCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConfirmationModeTest {
    @Test fun everyCommandDefaultsToHoldIncludingAfterUpgrade() {
        val upgraded = ConfirmationSettings.migrate(null)
        QuickAction.entries.forEach { action ->
            assertEquals(ConfirmationMode.HOLD, ConfirmationSettings.DEFAULT.mode(action), action.name)
            assertEquals(ConfirmationMode.HOLD, upgraded.mode(action), action.name)
        }
        assertEquals(ConfirmationMode.HOLD, ConfirmationSettings.migrate("").mode(QuickAction.FRUNK))
        assertEquals(ConfirmationMode.HOLD, ConfirmationSettings.migrate("not-a-setting").mode(QuickAction.TRUNK))
    }

    @Test fun eligibleCommandsMayBeSetToSingleTap() {
        val chosen = ConfirmationSettings.DEFAULT
            .with(QuickAction.FRUNK, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.TRUNK, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.LOCK, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.LIGHTS, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.HORN, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.CHARGE_PORT, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.CLIMATE, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.SENTRY, ConfirmationMode.SINGLE_TAP)
        ConfirmationPolicy.ELIGIBLE.forEach { action ->
            assertEquals(ConfirmationMode.SINGLE_TAP, chosen.mode(action), action.name)
        }
        assertEquals(
            chosen,
            ConfirmationSettings.migrate(chosen.encode()),
        )
    }

    @Test fun unlockAndDriverDoorNeverOfferSingleTap() {
        assertFalse(ConfirmationPolicy.allowsSingleTap(QuickAction.UNLATCH_DOOR))
        assertFalse(ConfirmationPolicy.allowsSingleTapName("unlock"))
        assertFalse(ConfirmationPolicy.allowsSingleTapName("door"))
        val tampered = ConfirmationSettings.migrate("unlock=tap,door=tap,unlatch_door=tap,lock=tap")
        assertEquals(ConfirmationMode.HOLD, tampered.mode(QuickAction.UNLATCH_DOOR))
        assertEquals(ConfirmationMode.SINGLE_TAP, tampered.mode(QuickAction.LOCK))
        val refused = ConfirmationSettings.DEFAULT.with(QuickAction.UNLATCH_DOOR, ConfirmationMode.SINGLE_TAP)
        assertEquals(ConfirmationMode.HOLD, refused.mode(QuickAction.UNLATCH_DOOR))
        assertEquals(ConfirmationSettings.DEFAULT.encode(), refused.encode())
    }

    @Test fun unknownOrNewCommandsStayOnHold() {
        assertFalse(ConfirmationPolicy.allowsSingleTap(QuickAction.WINDOWS))
        assertFalse(ConfirmationPolicy.allowsSingleTap(QuickAction.CHARGING))
        assertFalse(ConfirmationPolicy.allowsSingleTapName("windows"))
        assertFalse(ConfirmationPolicy.allowsSingleTapName("future_command"))
        val stored = ConfirmationSettings.migrate("windows=tap,charging=tap,future_command=tap,frunk=tap")
        assertEquals(ConfirmationMode.HOLD, stored.mode(QuickAction.WINDOWS))
        assertEquals(ConfirmationMode.HOLD, stored.mode(QuickAction.CHARGING))
        assertEquals(ConfirmationMode.SINGLE_TAP, stored.mode(QuickAction.FRUNK))
        val refused = ConfirmationSettings.DEFAULT.with(QuickAction.WINDOWS, ConfirmationMode.SINGLE_TAP)
        assertEquals(ConfirmationMode.HOLD, refused.mode(QuickAction.WINDOWS))
    }

    @Test fun resolvedUnlockAlwaysHoldsEvenWhenLockIsSingleTap() {
        val tapLock = ConfirmationSettings.DEFAULT.with(QuickAction.LOCK, ConfirmationMode.SINGLE_TAP)
        assertEquals(
            ConfirmationMode.HOLD,
            ConfirmationPolicy.effective(QuickAction.LOCK, VehicleCommand.Unlock, tapLock),
        )
        assertEquals(
            ConfirmationMode.SINGLE_TAP,
            ConfirmationPolicy.effective(QuickAction.LOCK, VehicleCommand.Lock, tapLock),
        )
        assertEquals(
            ConfirmationMode.HOLD,
            ConfirmationPolicy.effective(QuickAction.UNLATCH_DOOR, VehicleCommand.UnlatchDriverDoor, tapLock),
        )
        val locked = Snapshot(locked = true, updatedAtMs = 1L, channel = Channel.BLE)
        val resolved = ToggleResolver.resolve(QuickAction.LOCK, locked, 1L)
        assertEquals(VehicleCommand.Unlock, resolved.command)
        assertEquals(ConfirmationMode.HOLD, ConfirmationPolicy.effective(QuickAction.LOCK, resolved.command, tapLock))
    }

    @Test fun tileHomeAndComplicationRoutingFollowThePerCommandMode() {
        val settings = ConfirmationSettings.DEFAULT.with(QuickAction.FRUNK, ConfirmationMode.SINGLE_TAP)
        assertEquals(
            ConfirmationMode.SINGLE_TAP,
            ConfirmationRouting.forQuickAction(CommandSurface.TILE, QuickAction.FRUNK, VehicleCommand.OpenFrunk, settings),
        )
        assertEquals(
            ConfirmationMode.SINGLE_TAP,
            ConfirmationRouting.forQuickAction(CommandSurface.HOME, QuickAction.FRUNK, VehicleCommand.OpenFrunk, settings),
        )
        assertEquals(
            ConfirmationMode.SINGLE_TAP,
            ConfirmationRouting.forQuickAction(CommandSurface.COMPLICATION, QuickAction.FRUNK, VehicleCommand.OpenFrunk, settings),
        )
        assertEquals(
            ConfirmationMode.HOLD,
            ConfirmationRouting.forQuickAction(CommandSurface.TILE, QuickAction.TRUNK, VehicleCommand.OpenTrunk, settings),
        )
        assertEquals(
            ConfirmationMode.HOLD,
            ConfirmationRouting.forQuickAction(CommandSurface.HOME, QuickAction.LOCK, VehicleCommand.Unlock, settings.with(QuickAction.LOCK, ConfirmationMode.SINGLE_TAP)),
        )
        assertEquals(
            ConfirmationMode.HOLD,
            ConfirmationRouting.forQuickAction(CommandSurface.HOME, QuickAction.WINDOWS, VehicleCommand.VentWindows, settings),
        )
    }

    @Test fun voiceKeepsHoldForUnlockFrunkAndTrunkWhileDeepLinksFollowTheSetting() {
        val tapFrunk = ConfirmationSettings.DEFAULT
            .with(QuickAction.FRUNK, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.TRUNK, ConfirmationMode.SINGLE_TAP)
            .with(QuickAction.LOCK, ConfirmationMode.SINGLE_TAP)
        assertEquals(ConfirmationMode.HOLD, ConfirmationRouting.forSpoken(SpokenCommand.UNLOCK, tapFrunk))
        assertEquals(ConfirmationMode.HOLD, ConfirmationRouting.forSpoken(SpokenCommand.OPEN_FRUNK, tapFrunk))
        assertEquals(ConfirmationMode.HOLD, ConfirmationRouting.forSpoken(SpokenCommand.OPEN_TRUNK, tapFrunk))
        assertEquals(ConfirmationMode.HOLD, ConfirmationRouting.forDeepLink(SpokenCommand.UNLOCK, tapFrunk))
        assertEquals(ConfirmationMode.SINGLE_TAP, ConfirmationRouting.forDeepLink(SpokenCommand.OPEN_FRUNK, tapFrunk))
        assertEquals(ConfirmationMode.SINGLE_TAP, ConfirmationRouting.forDeepLink(SpokenCommand.OPEN_TRUNK, tapFrunk))
        assertEquals(ConfirmationMode.HOLD, ConfirmationRouting.forDeepLink(SpokenCommand.OPEN_FRUNK, ConfirmationSettings.DEFAULT))
        assertEquals(ConfirmationMode.SINGLE_TAP, ConfirmationRouting.forDeepLink(SpokenCommand.LOCK, ConfirmationSettings.DEFAULT))
        assertEquals(ConfirmationMode.SINGLE_TAP, ConfirmationRouting.forSpoken(SpokenCommand.LOCK, ConfirmationSettings.DEFAULT))
        assertTrue(SpokenCommand.UNLOCK.requiresConfirmation)
        assertTrue(SpokenCommand.OPEN_FRUNK.requiresConfirmation)
        assertTrue(SpokenCommand.OPEN_TRUNK.requiresConfirmation)
    }

    @Test fun nearbyArmingAlwaysHolds() {
        val tap = ConfirmationSettings.DEFAULT.with(QuickAction.FRUNK, ConfirmationMode.SINGLE_TAP)
        assertEquals(
            ConfirmationMode.HOLD,
            ConfirmationRouting.forQuickAction(CommandSurface.NEARBY_ARM, QuickAction.FRUNK, VehicleCommand.OpenFrunk, tap),
        )
    }
}
