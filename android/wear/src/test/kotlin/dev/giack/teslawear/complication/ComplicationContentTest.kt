package dev.giack.teslawear.complication

import dev.giack.teslawear.R
import dev.giack.teslawear.core.Age
import dev.giack.teslawear.core.COMPLICATION_COMMANDS
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.ui.UiText
import dev.giack.teslawear.ui.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.concurrent.TimeUnit

class ComplicationContentTest {
    private fun snap(
        battery: Int? = null,
        range: Int? = null,
        locked: Boolean? = null,
        climateOn: Boolean? = null,
        sentryOn: Boolean? = null,
        inside: Float? = null,
        asleep: Boolean? = null,
        charging: Boolean? = null,
        frunk: Boolean? = null,
        trunk: Boolean? = null,
        windows: Boolean? = null,
        port: Boolean? = null,
        updatedAtMs: Long = 0,
    ) = Snapshot(
        batteryPct = battery, rangeKm = range, locked = locked, climateOn = climateOn, sentryOn = sentryOn,
        insideTempC = inside, asleep = asleep, charging = charging, frunkOpen = frunk, trunkOpen = trunk,
        windowsOpen = windows, chargePortOpen = port, updatedAtMs = updatedAtMs, channel = Channel.CLOUD,
    )

    private val open = text(R.string.complication_open)
    private val closed = text(R.string.complication_closed)

    private val dash = UiText.Raw("--")
    private val bolt = UiText.Raw("\u26A1")
    private fun range(km: Int) = text(R.string.complication_battery_range_km, km)
    private fun chargingLabel() = text(R.string.complication_battery_charging)

    @Test fun batteryRingShowsOnlyThePercentNotTheRange() {
        val shown = batteryContent(snap(battery = 78, range = 320))
        assertEquals(78f, shown.value)
        assertEquals("78%", shown.text)
        assertEquals(320, shown.rangeKm)
        assertEquals(false, shown.charging)
        // The range overflowed the ring on most faces; it stays in the long slot.
        assertNull(shown.title)
        assertEquals(UiText.Joined(listOf(UiText.Raw("78%"), range(320)), " · "), shown.longText)
    }

    @Test fun batteryChargingTitlesTheRingWithALightningMarkAndKeepsTheRangeOnTheLongLine() {
        val shown = batteryContent(snap(battery = 78, range = 320, charging = true))
        assertEquals(true, shown.charging)
        assertEquals(bolt, shown.title)
        assertEquals(
            UiText.Joined(listOf(UiText.Raw("78%"), range(320), chargingLabel()), " · "),
            shown.longText,
        )
    }

    @Test fun batteryChargingShowsTheLimitAndWhenItShouldGetThere() {
        val s = snap(battery = 62, range = 250, charging = true).copy(chargeLimitPct = 80, chargeDoneAtMs = 5_000_000)
        val shown = batteryContent(s, nowMs = 1_000)
        assertEquals("62%", shown.text)
        assertEquals(
            UiText.Joined(listOf(UiText.Raw("62% \u2192 80%"), range(250), text(R.string.charge_ready_at, UiText.Clock(5_000_000))), " · "),
            shown.longText,
        )
        // Past the estimate: the limit stays, the time gives way to the plain charging label.
        val late = batteryContent(s, nowMs = 6_000_000)
        assertEquals(UiText.Joined(listOf(UiText.Raw("62% \u2192 80%"), range(250), chargingLabel()), " · "), late.longText)
    }

    @Test fun batteryNotChargingLeavesTheLimitOut() {
        val s = snap(battery = 62, range = 250, charging = false).copy(chargeLimitPct = 80)
        assertEquals(UiText.Joined(listOf(UiText.Raw("62%"), range(250)), " · "), batteryContent(s).longText)
    }

    @Test fun batteryChargingWithoutRangeStillLabelsTheLongLine() {
        val shown = batteryContent(snap(battery = 64, charging = true))
        assertNull(shown.rangeKm)
        assertEquals(bolt, shown.title)
        assertEquals(UiText.Joined(listOf(UiText.Raw("64%"), chargingLabel()), " · "), shown.longText)
    }

    @Test fun batteryMissingRangeHasNoTitle() {
        val shown = batteryContent(snap(battery = 78, charging = false))
        assertNull(shown.rangeKm)
        assertNull(shown.title)
        assertEquals(UiText.Raw("78%"), shown.longText)
        assertEquals("78%", shown.text)
    }

    @Test fun batteryLongTextNamesTheActiveCar() {
        val plain = batteryContent(snap(battery = 78, range = 320))
        val named = batteryContent(snap(battery = 78, range = 320), carName = "Rosso")
        assertEquals(UiText.Joined(listOf(UiText.Raw("Rosso"), plain.longText), " · "), named.longText)
        assertEquals(UiText.Raw("Rosso"), batteryContent(null, carName = "Rosso").longText)
        assertEquals(plain.longText, batteryContent(snap(battery = 78, range = 320), carName = " ").longText)
    }

    @Test fun batteryWithoutSnapshotIsADashWithNoAge() {
        val shown = batteryContent(null)
        assertEquals(0f, shown.value)
        assertEquals("--", shown.text)
        assertNull(shown.rangeKm)
        assertEquals(false, shown.charging)
        assertNull(shown.title)
        assertEquals(dash, shown.longText)
        assertNull(shown.updatedAtMs)
    }

    @Test fun batteryWithoutAPercentIsADashEvenWhenTheSnapshotHasARange() {
        val shown = batteryContent(snap(range = 320, charging = true, updatedAtMs = 5))
        assertEquals("--", shown.text)
        assertEquals(dash, shown.longText)
        assertNull(shown.title)
        assertNull(shown.updatedAtMs)
    }

    @Test fun batteryAgeFollowsTheSnapshotClock() {
        val updated = 1_700_000_000_000L
        val shown = batteryContent(snap(battery = 78, range = 320, updatedAtMs = updated))
        assertEquals(updated, shown.updatedAtMs)
        val at = shown.updatedAtMs!!
        assertEquals(Age.Now, batteryDataAge(at, at + 30_000))
        assertEquals(Age.Minutes(5), batteryDataAge(at, at + 5 * 60_000))
        assertEquals(Age.Hours(2), batteryDataAge(at, at + 2 * 3_600_000))
        assertEquals(Age.Yesterday, batteryDataAge(at, at + 26 * 3_600_000))
        assertEquals(Age.Days(3), batteryDataAge(at, at + 3 * 24 * 3_600_000))
    }

    @Test fun batteryAgeTextCountsUpFromTheReadingAndChangesWithoutANewSnapshot() {
        val updated = Instant.parse("2026-12-08T12:00:00Z")
        val age = batteryDataAgeText(updated.toEpochMilli())
        // The minute floor is not a Kotlin property on this library build; the text staying put
        // inside one minute, and changing on the next, is that floor.
        assertEquals(TimeUnit.MINUTES, age.javaClass.getMethod("getMinimumTimeUnit").invoke(age))
        // The text is a live difference from the reading, so it changes as the clock moves
        // and stays put inside one minute of precision. No new snapshot is involved.
        val sameMinute = updated.plusSeconds(70)
        assertTrue(age.returnsSameText(sameMinute, sameMinute.plusSeconds(20)))
        assertFalse(age.returnsSameText(sameMinute, updated.plusSeconds(130)))
    }

    @Test fun climateOnShowsCabinTemperature() =
        assertEquals(ClimateContent(UiText.Raw("21°"), on = true), climateContent(snap(climateOn = true, inside = 21.4f)))

    @Test fun climateOff() = assertEquals(ClimateContent(text(R.string.complication_off), on = false), climateContent(snap(climateOn = false, inside = 18f)))

    @Test fun climateUnknown() = assertEquals(ClimateContent(dash, on = null), climateContent(null))

    @Test fun climateAsleepDoesNotShowTheOldTemperature() {
        val shown = climateComplication(snap(climateOn = true, inside = 21.4f, asleep = true))
        assertEquals(dash, shown.shortText)
        assertEquals(StatusGlyph.UNKNOWN, shown.glyph)
        assertEquals(text(R.string.complication_asleep), shown.spoken)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CLIMATE), shown.tap)
    }

    @Test fun climateTapOpensHoldToConfirm() =
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CLIMATE), climateComplication(snap(climateOn = true, inside = 21f)).tap)

    @Test fun lockStatusShowsLockedAndUnlocked() {
        val locked = lockStatusContent(snap(locked = true))
        assertEquals(text(R.string.complication_locked), locked.shortText)
        assertEquals(StatusGlyph.LOCKED, locked.glyph)
        assertEquals(R.drawable.ic_lock, glyphDrawable(locked.glyph))
        assertEquals(ComplicationTap.OpenApp, locked.tap)

        val unlocked = lockStatusContent(snap(locked = false))
        assertEquals(text(R.string.complication_unlocked), unlocked.shortText)
        assertEquals(StatusGlyph.UNLOCKED, unlocked.glyph)
        assertEquals(R.drawable.ic_unlock, glyphDrawable(unlocked.glyph))
        assertEquals(ComplicationTap.OpenApp, unlocked.tap)
    }

    @Test fun lockStatusWithNoDataIsNeutral() {
        val shown = lockStatusContent(null)
        assertEquals(dash, shown.shortText)
        assertEquals(StatusGlyph.UNKNOWN, shown.glyph)
        assertEquals(text(R.string.complication_no_data), shown.spoken)
        assertEquals(R.drawable.ic_unknown, glyphDrawable(shown.glyph))
        assertNotEquals(R.drawable.ic_lock, glyphDrawable(shown.glyph))
        assertEquals(ComplicationTap.OpenApp, shown.tap)
    }

    @Test fun lockStatusAsleepHidesTheOldLock() {
        val shown = lockStatusContent(snap(locked = false, asleep = true))
        assertEquals(dash, shown.shortText)
        assertEquals(StatusGlyph.UNKNOWN, shown.glyph)
        assertEquals(text(R.string.complication_asleep), shown.spoken)
        assertEquals(ComplicationTap.OpenApp, shown.tap)
    }

    @Test fun lockStatusWithUnknownFieldIsNeutral() {
        val shown = lockStatusContent(snap())
        assertEquals(dash, shown.shortText)
        assertEquals(text(R.string.complication_no_data), shown.spoken)
        assertEquals(StatusGlyph.UNKNOWN, shown.glyph)
    }

    @Test fun lockCommandShowsStateAndConfirmsLock() {
        val locked = commandComplicationContent(QuickAction.LOCK, snap(locked = true))
        assertEquals(text(R.string.complication_locked), locked.shortText)
        assertEquals(StatusGlyph.LOCKED, locked.glyph)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.LOCK), locked.tap)

        val unlocked = commandComplicationContent(QuickAction.LOCK, snap(locked = false))
        assertEquals(text(R.string.complication_unlocked), unlocked.shortText)
        assertEquals(StatusGlyph.UNLOCKED, unlocked.glyph)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.LOCK), unlocked.tap)
    }

    @Test fun climateCommandShowsOnOffNotTheTemperature() {
        val on = commandComplicationContent(QuickAction.CLIMATE, snap(climateOn = true, inside = 21.4f))
        assertEquals(text(R.string.complication_on), on.shortText)
        assertEquals(StatusGlyph.FAN, on.glyph)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CLIMATE), on.tap)

        val off = commandComplicationContent(QuickAction.CLIMATE, snap(climateOn = false, inside = 18f))
        assertEquals(text(R.string.complication_off), off.shortText)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CLIMATE), off.tap)
    }

    @Test fun sentryCommandShowsOnOffAndConfirmsSentry() {
        val armed = commandComplicationContent(QuickAction.SENTRY, snap(sentryOn = true))
        assertEquals(text(R.string.complication_on), armed.shortText)
        assertEquals(StatusGlyph.SENTRY, armed.glyph)
        assertEquals(R.drawable.ic_sentry, glyphDrawable(armed.glyph))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.SENTRY), armed.tap)

        val idle = commandComplicationContent(QuickAction.SENTRY, snap(sentryOn = false))
        assertEquals(text(R.string.complication_off), idle.shortText)
        assertEquals(StatusGlyph.SENTRY, idle.glyph)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.SENTRY), idle.tap)
    }

    @Test fun commandComplicationsAreNeutralWithoutDataOrWhileAsleep() {
        COMPLICATION_COMMANDS.forEach { action ->
            val missing = commandComplicationContent(action, null)
            assertEquals(dash, missing.shortText)
            assertEquals(StatusGlyph.UNKNOWN, missing.glyph)
            assertEquals(text(R.string.complication_no_data), missing.spoken)
            assertEquals(ComplicationTap.HoldToConfirm(action), missing.tap)

            val asleep = commandComplicationContent(
                action,
                snap(locked = false, climateOn = true, sentryOn = true, frunk = true, trunk = true, port = true, charging = true, asleep = true),
            )
            assertEquals(dash, asleep.shortText)
            assertEquals(StatusGlyph.UNKNOWN, asleep.glyph)
            assertEquals(text(R.string.complication_asleep), asleep.spoken)
            assertEquals(ComplicationTap.HoldToConfirm(action), asleep.tap)

            val unknownField = commandComplicationContent(action, snap())
            assertEquals(dash, unknownField.shortText)
            assertEquals(text(R.string.complication_no_data), unknownField.spoken)
            assertEquals(ComplicationTap.HoldToConfirm(action), unknownField.tap)
        }
    }

    @Test fun frunkTrunkAndPortShowOpenOrClosedAndConfirmTheirOwnCommand() {
        listOf(
            Triple(QuickAction.FRUNK, StatusGlyph.FRUNK, R.drawable.ic_frunk),
            Triple(QuickAction.TRUNK, StatusGlyph.TRUNK, R.drawable.ic_trunk),
            Triple(QuickAction.CHARGE_PORT, StatusGlyph.PLUG, R.drawable.ic_plug),
        ).forEach { (action, glyph, drawable) ->
            fun of(value: Boolean) = when (action) {
                QuickAction.FRUNK -> snap(frunk = value)
                QuickAction.TRUNK -> snap(trunk = value)
                else -> snap(port = value)
            }
            val opened = commandComplicationContent(action, of(true))
            assertEquals(action.name, open, opened.shortText)
            assertEquals(action.name, glyph, opened.glyph)
            assertEquals(action.name, drawable, glyphDrawable(opened.glyph))
            assertEquals(action.name, ComplicationTap.HoldToConfirm(action), opened.tap)

            val shut = commandComplicationContent(action, of(false))
            assertEquals(action.name, closed, shut.shortText)
            assertEquals(action.name, ComplicationTap.HoldToConfirm(action), shut.tap)
        }
    }

    @Test fun anotherCarsFieldDoesNotStandInForTheFrunk() {
        // The trunk being open says nothing about the frunk.
        val shown = commandComplicationContent(QuickAction.FRUNK, snap(trunk = true))
        assertEquals(dash, shown.shortText)
        assertEquals(StatusGlyph.UNKNOWN, shown.glyph)
    }

    @Test fun chargingCommandShowsOnOffAndConfirmsCharging() {
        val on = commandComplicationContent(QuickAction.CHARGING, snap(charging = true))
        assertEquals(text(R.string.complication_on), on.shortText)
        assertEquals(StatusGlyph.BATTERY, on.glyph)
        assertEquals(R.drawable.ic_battery, glyphDrawable(on.glyph))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CHARGING), on.tap)

        val off = commandComplicationContent(QuickAction.CHARGING, snap(charging = false))
        assertEquals(text(R.string.complication_off), off.shortText)
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CHARGING), off.tap)
    }

    @Test fun closuresAreClosedOnlyWhenFrunkTrunkAndWindowsAreAllKnownClosed() {
        val shut = closuresContent(snap(frunk = false, trunk = false, windows = false))
        assertEquals(closed, shut.shortText)
        assertEquals(closed, shut.spoken)
        assertEquals(StatusGlyph.DOOR, shut.glyph)
        assertEquals(R.drawable.ic_door, glyphDrawable(shut.glyph))
        assertEquals(ComplicationTap.OpenApp, shut.tap)

        // One unknown closure is not "Closed".
        val partly = closuresContent(snap(frunk = false, trunk = false))
        assertEquals(dash, partly.shortText)
        assertEquals(StatusGlyph.UNKNOWN, partly.glyph)
        assertEquals(text(R.string.complication_no_data), partly.spoken)
    }

    @Test fun closuresNameWhatIsOpen() {
        val shown = closuresContent(snap(frunk = true, trunk = false, windows = true))
        assertEquals(open, shown.shortText)
        assertEquals(StatusGlyph.DOOR, shown.glyph)
        assertEquals(
            text(
                R.string.complication_closures_open_spoken,
                UiText.Joined(listOf(text(R.string.action_frunk), text(R.string.action_windows)), ", "),
            ),
            shown.spoken,
        )
        // An open trunk is enough even when the rest is unknown.
        assertEquals(open, closuresContent(snap(trunk = true)).shortText)
        // The charge port does not count: it is open whenever the car charges.
        assertEquals(closed, closuresContent(snap(frunk = false, trunk = false, windows = false, port = true)).shortText)
    }

    @Test fun closuresAreNeutralWithoutDataOrWhileAsleep() {
        assertEquals(text(R.string.complication_no_data), closuresContent(null).spoken)
        val asleep = closuresContent(snap(frunk = true, asleep = true))
        assertEquals(dash, asleep.shortText)
        assertEquals(text(R.string.complication_asleep), asleep.spoken)
        assertEquals(ComplicationTap.OpenApp, asleep.tap)
    }

    @Test fun eachConfirmTapHasItsOwnRequestCode() {
        // Extras do not tell PendingIntents apart, so a shared code would send one tap to another command.
        val codes = QuickAction.entries.map { ComplicationTap.HoldToConfirm(it).requestCode() } + ComplicationTap.OpenApp.requestCode()
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test fun aCommandOutsideTheListDoesNotConfirm() {
        val shown = commandComplicationContent(QuickAction.HORN, snap(locked = true))
        assertEquals(ComplicationTap.OpenApp, shown.tap)
        assertEquals(dash, shown.shortText)
    }

    @Test fun eachSlotTapIsTheAppOrHoldToConfirm() {
        assertEquals(ComplicationTap.OpenApp, complicationTap(ComplicationSlot.BATTERY))
        assertEquals(ComplicationTap.OpenApp, complicationTap(ComplicationSlot.LOCK_STATUS))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CLIMATE), complicationTap(ComplicationSlot.CLIMATE))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.LOCK), complicationTap(ComplicationSlot.LOCK_COMMAND))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CLIMATE), complicationTap(ComplicationSlot.CLIMATE_COMMAND))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.SENTRY), complicationTap(ComplicationSlot.SENTRY_COMMAND))
        assertEquals(ComplicationTap.OpenApp, complicationTap(ComplicationSlot.CLOSURES))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.FRUNK), complicationTap(ComplicationSlot.FRUNK_COMMAND))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.TRUNK), complicationTap(ComplicationSlot.TRUNK_COMMAND))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CHARGE_PORT), complicationTap(ComplicationSlot.CHARGE_PORT_COMMAND))
        assertEquals(ComplicationTap.HoldToConfirm(QuickAction.CHARGING), complicationTap(ComplicationSlot.CHARGING_COMMAND))
    }
}

