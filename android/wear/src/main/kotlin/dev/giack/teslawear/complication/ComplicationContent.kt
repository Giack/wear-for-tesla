package dev.giack.teslawear.complication

import androidx.annotation.DrawableRes
import androidx.wear.watchface.complications.data.CountUpTimeReference
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import dev.giack.teslawear.R
import dev.giack.teslawear.core.Age
import dev.giack.teslawear.core.ChargeInfo
import dev.giack.teslawear.core.chargeInfo
import dev.giack.teslawear.core.COMPLICATION_COMMANDS
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.ui.UiText
import dev.giack.teslawear.ui.text
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * What the car-battery complication draws from the stored snapshot.
 * [text] is the percentage on the ring and in a short slot. [title] is a lightning mark while the
 * car is charging, and nothing otherwise: the range overflowed the ring on most faces. [longText] joins the percentage, the range when it is known, and
 * a charging label. [updatedAtMs] is the instant the long slot's age counts up from; null means a
 * dash and no age.
 */
data class BatteryContent(
    val value: Float,
    val text: String,
    val rangeKm: Int?,
    val charging: Boolean,
    val title: UiText?,
    val longText: UiText,
    val updatedAtMs: Long?,
)

data class ClimateContent(val text: UiText, val on: Boolean?)

/** Which complication slot. The tap is fixed per slot: status opens the app, a command opens hold-to-confirm. */
enum class ComplicationSlot {
    BATTERY,
    CLIMATE,
    LOCK_STATUS,
    LOCK_COMMAND,
    CLIMATE_COMMAND,
    SENTRY_COMMAND,
    FRUNK_COMMAND,
    TRUNK_COMMAND,
    CHARGE_PORT_COMMAND,
    CHARGING_COMMAND,
    CLOSURES,
}

/** What a tap does. Neither value sends a command. */
sealed class ComplicationTap {
    data object OpenApp : ComplicationTap()
    data class HoldToConfirm(val action: QuickAction) : ComplicationTap()
}

/** Icon for a status or command complication. [UNKNOWN] is a dash, not a lock, fan or shield. */
enum class StatusGlyph { LOCKED, UNLOCKED, FAN, SENTRY, FRUNK, TRUNK, PLUG, BATTERY, DOOR, UNKNOWN }

/**
 * Short text is what the watch face draws. [spoken] is the longer phrase in the content description,
 * so "Asleep" can be announced while the face still shows a dash.
 */
data class StatusComplication(
    val shortText: UiText,
    val spoken: UiText,
    val glyph: StatusGlyph,
    val tap: ComplicationTap,
)

fun complicationTap(slot: ComplicationSlot): ComplicationTap = when (slot) {
    ComplicationSlot.BATTERY, ComplicationSlot.LOCK_STATUS, ComplicationSlot.CLOSURES -> ComplicationTap.OpenApp
    ComplicationSlot.CLIMATE -> ComplicationTap.HoldToConfirm(QuickAction.CLIMATE)
    ComplicationSlot.LOCK_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.LOCK)
    ComplicationSlot.CLIMATE_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.CLIMATE)
    ComplicationSlot.SENTRY_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.SENTRY)
    ComplicationSlot.FRUNK_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.FRUNK)
    ComplicationSlot.TRUNK_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.TRUNK)
    ComplicationSlot.CHARGE_PORT_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.CHARGE_PORT)
    ComplicationSlot.CHARGING_COMMAND -> ComplicationTap.HoldToConfirm(QuickAction.CHARGING)
}

@DrawableRes
fun glyphDrawable(glyph: StatusGlyph): Int = when (glyph) {
    StatusGlyph.LOCKED -> R.drawable.ic_lock
    StatusGlyph.UNLOCKED -> R.drawable.ic_unlock
    StatusGlyph.FAN -> R.drawable.ic_fan
    StatusGlyph.SENTRY -> R.drawable.ic_sentry
    StatusGlyph.FRUNK -> R.drawable.ic_frunk
    StatusGlyph.TRUNK -> R.drawable.ic_trunk
    StatusGlyph.PLUG -> R.drawable.ic_plug
    StatusGlyph.BATTERY -> R.drawable.ic_battery
    StatusGlyph.DOOR -> R.drawable.ic_door
    StatusGlyph.UNKNOWN -> R.drawable.ic_unknown
}

fun batteryContent(s: Snapshot?, nowMs: Long = System.currentTimeMillis(), carName: String? = null): BatteryContent {
    val name = carName?.takeIf { it.isNotBlank() }
    val pct = s?.batteryPct ?: return BatteryContent(
        value = 0f,
        text = NO_DATA,
        rangeKm = null,
        charging = false,
        title = null,
        longText = name?.let { UiText.Raw(it) } ?: UiText.Raw(NO_DATA),
        updatedAtMs = null,
    )
    val charging = s.charging == true
    val rangeKm = s.rangeKm
    val percent = "$pct%"
    return BatteryContent(
        value = pct.toFloat(),
        text = percent,
        rangeKm = rangeKm,
        charging = charging,
        title = if (charging) CHARGING_MARK else null,
        longText = withCarName(name, batteryLongText(percent, rangeKm, charging, s.chargeInfo(nowMs))),
        updatedAtMs = s.updatedAtMs,
    )
}

/**
 * "78% · 320 km", and a charging label on the end while the car is charging. While charging, the
 * percentage also shows the limit it is heading to ("78% → 80%"), and the label becomes the time
 * it should get there when the car gave one.
 */
private fun withCarName(name: String?, text: UiText): UiText =
    if (name == null) text else UiText.Joined(listOf(UiText.Raw(name), text), " · ")

private fun batteryLongText(percent: String, rangeKm: Int?, charging: Boolean, charge: ChargeInfo?): UiText {
    val limit = charge?.limitPct?.takeIf { charging }
    val done = charge?.doneAtMs?.takeIf { charging }
    val parts = buildList {
        add(UiText.Raw(if (limit != null) "$percent \u2192 $limit%" else percent))
        if (rangeKm != null) add(text(R.string.complication_battery_range_km, rangeKm))
        when {
            done != null -> add(text(R.string.charge_ready_at, UiText.Clock(done)))
            charging -> add(text(R.string.complication_battery_charging))
        }
    }
    return if (parts.size == 1) parts.single() else UiText.Joined(parts, " · ")
}

/**
 * Age of the saved reading, in the same steps as the rest of the app.
 * The long slot does not draw this string: it counts up from [updatedAtMs] with
 * [batteryDataAgeText], so the face advances without a new snapshot read.
 */
fun batteryDataAge(updatedAtMs: Long, nowMs: Long): Age = Age.of(updatedAtMs, nowMs)

/** Time since [updatedAtMs]. The watch face redraws it; the provider is not called again. */
fun batteryDataAgeText(updatedAtMs: Long): TimeDifferenceComplicationText =
    TimeDifferenceComplicationText.Builder(
        TimeDifferenceStyle.SHORT_SINGLE_UNIT,
        CountUpTimeReference(Instant.ofEpochMilli(updatedAtMs)),
    )
        .setMinimumTimeUnit(TimeUnit.MINUTES)
        .setDisplayAsNow(true)
        .build()

private const val NO_DATA = "--"

/** The ring's title while the car is charging. */
private val CHARGING_MARK = UiText.Raw("\u26A1")

fun climateContent(s: Snapshot?): ClimateContent {
    // Asleep data is from before the car slept, so a temperature here would be a claim we cannot make.
    if (s == null || s.asleep == true || s.climateOn == null) return ClimateContent(UiText.Raw("--"), on = null)
    return if (s.climateOn == true) {
        ClimateContent(
            (s.insideTempC ?: s.setTempC)?.let { UiText.Raw("${it.roundToInt()}°") } ?: text(R.string.complication_on),
            on = true,
        )
    } else {
        ClimateContent(text(R.string.complication_off), on = false)
    }
}

/** Car climate: the temperature when it is on, and a tap that opens hold-to-confirm. */
fun climateComplication(s: Snapshot?): StatusComplication {
    val content = climateContent(s)
    val glyph = if (content.on == null) StatusGlyph.UNKNOWN else StatusGlyph.FAN
    return StatusComplication(content.text, spoken(s, content.text, content.on != null), glyph, complicationTap(ComplicationSlot.CLIMATE))
}

/** Lock status. A tap opens the app; the Lock command complication is the one that confirms. */
fun lockStatusContent(s: Snapshot?): StatusComplication {
    val tap = complicationTap(ComplicationSlot.LOCK_STATUS)
    if (s == null || s.asleep == true || s.locked == null) return neutral(s, tap)
    val text = if (s.locked == true) text(R.string.complication_locked) else text(R.string.complication_unlocked)
    val glyph = if (s.locked == true) StatusGlyph.LOCKED else StatusGlyph.UNLOCKED
    return StatusComplication(text, text, glyph, tap)
}

/**
 * A quick command as a shortcut. The text is the known state (locked, on, open, closed), never the
 * command that a tap would send: that name is on the hold-to-confirm screen.
 * Climate here is on/off. The cabin temperature stays on [climateComplication].
 * The frunk only opens, so its tap confirms "Open frunk" whatever the state says.
 */
fun commandComplicationContent(action: QuickAction, s: Snapshot?): StatusComplication {
    val tap = if (action in COMPLICATION_COMMANDS) ComplicationTap.HoldToConfirm(action) else ComplicationTap.OpenApp
    if (s == null || s.asleep == true) return neutral(s, tap)
    return when (action) {
        QuickAction.LOCK -> state(s.locked, text(R.string.complication_locked), text(R.string.complication_unlocked), StatusGlyph.LOCKED, StatusGlyph.UNLOCKED, s, tap)
        QuickAction.CLIMATE -> state(s.climateOn, text(R.string.complication_on), text(R.string.complication_off), StatusGlyph.FAN, StatusGlyph.FAN, s, tap)
        QuickAction.SENTRY -> state(s.sentryOn, text(R.string.complication_on), text(R.string.complication_off), StatusGlyph.SENTRY, StatusGlyph.SENTRY, s, tap)
        QuickAction.FRUNK -> state(s.frunkOpen, OPEN, CLOSED, StatusGlyph.FRUNK, StatusGlyph.FRUNK, s, tap)
        QuickAction.TRUNK -> state(s.trunkOpen, OPEN, CLOSED, StatusGlyph.TRUNK, StatusGlyph.TRUNK, s, tap)
        QuickAction.CHARGE_PORT -> state(s.chargePortOpen, OPEN, CLOSED, StatusGlyph.PLUG, StatusGlyph.PLUG, s, tap)
        QuickAction.CHARGING -> state(s.charging, text(R.string.complication_on), text(R.string.complication_off), StatusGlyph.BATTERY, StatusGlyph.BATTERY, s, tap)
        else -> neutral(s, tap)
    }
}

private val OPEN = text(R.string.complication_open)
private val CLOSED = text(R.string.complication_closed)

/**
 * Frunk, trunk and windows together. "Closed" only when all three are known to be closed; any one
 * open shows "Open", and the spoken text names which. Doors and the charge port are left out: the
 * snapshot has no door state, and the port is open whenever the car charges. A tap opens the app.
 */
fun closuresContent(s: Snapshot?): StatusComplication {
    val tap = complicationTap(ComplicationSlot.CLOSURES)
    if (s == null || s.asleep == true) return neutral(s, tap)
    val closures = listOf(
        s.frunkOpen to text(R.string.action_frunk),
        s.trunkOpen to text(R.string.action_trunk),
        s.windowsOpen to text(R.string.action_windows),
    )
    val open = closures.filter { it.first == true }.map { it.second }
    return when {
        open.isNotEmpty() -> StatusComplication(
            OPEN,
            text(R.string.complication_closures_open_spoken, UiText.Joined(open, ", ")),
            StatusGlyph.DOOR,
            tap,
        )
        closures.all { it.first == false } -> StatusComplication(CLOSED, CLOSED, StatusGlyph.DOOR, tap)
        else -> neutral(s, tap)
    }
}

private fun state(
    value: Boolean?,
    onText: UiText,
    offText: UiText,
    onGlyph: StatusGlyph,
    offGlyph: StatusGlyph,
    snapshot: Snapshot,
    tap: ComplicationTap,
): StatusComplication = when (value) {
    true -> StatusComplication(onText, onText, onGlyph, tap)
    false -> StatusComplication(offText, offText, offGlyph, tap)
    null -> neutral(snapshot, tap)
}

/** A dash on the face. [spoken] says why, so the face does not show a lock, a fan or a shield as if it were current. */
private fun neutral(s: Snapshot?, tap: ComplicationTap) =
    StatusComplication(UiText.Raw("--"), spoken(s, UiText.Raw("--"), known = false), StatusGlyph.UNKNOWN, tap)

private fun spoken(s: Snapshot?, value: UiText, known: Boolean): UiText = when {
    known -> value
    s?.asleep == true -> text(R.string.complication_asleep)
    else -> text(R.string.complication_no_data)
}
