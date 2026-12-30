package dev.giack.teslawear.complication

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.annotation.StringRes
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import dev.giack.teslawear.R
import dev.giack.teslawear.confirm.ConfirmActivity
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.readComplicationSnapshot
import dev.giack.teslawear.graph
import dev.giack.teslawear.ui.MainActivity

private fun Context.activeCarName(): String? =
    applicationContext.graph.setup.state.activeName.takeIf { it.isNotBlank() }

private fun text(s: String) = PlainComplicationText.Builder(s).build()

private fun icon(context: Context, res: Int) = MonochromaticImage.Builder(Icon.createWithResource(context, res)).build()

private fun pendingTap(context: Context, tap: ComplicationTap, requestCode: Int): PendingIntent = when (tap) {
    ComplicationTap.OpenApp -> PendingIntent.getActivity(
        context, requestCode,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )
    is ComplicationTap.HoldToConfirm -> PendingIntent.getActivity(
        context, requestCode,
        ConfirmActivity.intent(context, tap.action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** Short text, a single-colour icon, and a small icon. Those are the slots common watch faces offer. */
internal fun renderStatus(
    context: Context,
    type: ComplicationType,
    content: StatusComplication,
    @StringRes descriptionRes: Int,
    carName: String? = null,
): ComplicationData? {
    val shown = content.shortText.resolve(context.resources)
    val spoken = content.spoken.resolve(context.resources)
    val name = carName?.takeIf { it.isNotBlank() }
    val description = text(
        if (name == null) context.getString(descriptionRes, spoken)
        else context.getString(R.string.complication_named, name, spoken),
    )
    val image = icon(context, glyphDrawable(content.glyph))
    val tap = pendingTap(context, content.tap, content.tap.requestCode())
    return when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(shown), description)
            .setMonochromaticImage(image)
            .setTapAction(tap)
            .build()
        ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(image, description)
            .setTapAction(tap)
            .build()
        ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(
            SmallImage.Builder(Icon.createWithResource(context, glyphDrawable(content.glyph)), SmallImageType.ICON).build(),
            description,
        ).setTapAction(tap).build()
        else -> null
    }
}

/**
 * One request code per action. A PendingIntent is matched without its extras, so two commands
 * sharing a code would share one intent, and FLAG_UPDATE_CURRENT would point both taps at the
 * last action written.
 */
internal fun ComplicationTap.requestCode(): Int = when (this) {
    ComplicationTap.OpenApp -> 0
    is ComplicationTap.HoldToConfirm -> 1 + action.ordinal
}

private fun preview(
    locked: Boolean? = null,
    climateOn: Boolean? = null,
    sentryOn: Boolean? = null,
    insideTempC: Float? = null,
    frunkOpen: Boolean? = null,
    trunkOpen: Boolean? = null,
    windowsOpen: Boolean? = null,
    chargePortOpen: Boolean? = null,
    charging: Boolean? = null,
) = Snapshot(
    locked = locked, climateOn = climateOn, sentryOn = sentryOn, insideTempC = insideTempC,
    frunkOpen = frunkOpen, trunkOpen = trunkOpen, windowsOpen = windowsOpen,
    chargePortOpen = chargePortOpen, charging = charging, updatedAtMs = 0, channel = Channel.BLE,
)

/**
 * Renders the car-battery complication. Single-car setups show icon + percentage only so compact
 * watch-face slots never hide the percentage behind a title. When multiple cars are stored and the
 * active car has a name, compact slots replace the car icon with the name (still two elements),
 * while the long slot shows all three.
 */
internal fun renderBattery(
    context: Context,
    type: ComplicationType,
    s: Snapshot?,
    carName: String? = null,
    multipleCars: Boolean = false,
): ComplicationData? {
    val c = batteryContent(s, carName = carName, multipleCars = multipleCars)
    val tap = pendingTap(context, complicationTap(ComplicationSlot.BATTERY), 0)
    val longLine = c.longText.resolve(context.resources)
    val baseDescription = context.getString(R.string.complication_battery_description, c.text)
    val spokenName = carName?.trim()?.takeIf { it.isNotEmpty() }
    val description = text(
        if (spokenName == null) baseDescription
        else context.getString(R.string.complication_named, spokenName, baseDescription),
    )
    val title = c.title?.let { text(it.resolve(context.resources)) }
    // Car glyph tells it apart from the watch's own battery complication when no car name is shown.
    val image = icon(context, R.drawable.ic_car)
    return when (type) {
        ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(c.value, 0f, 100f, description)
            .setText(text(c.text))
            .apply {
                if (title != null) setTitle(title)
                if (c.showCompactIcon) setMonochromaticImage(image)
            }
            .setTapAction(tap)
            .build()
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(c.text), description)
            .apply {
                if (title != null) setTitle(title)
                if (c.showCompactIcon) setMonochromaticImage(image)
            }
            .setTapAction(tap)
            .build()
        ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(longLine), description)
            .apply { if (title != null) setTitle(title) }
            .setMonochromaticImage(image)
            .setTapAction(tap)
            .build()
        else -> null
    }
}

/**
 * Battery: a 0–100 ring with the percentage, and the same percentage in short and long slots.
 * Push-updated only. Showing it never wakes the car.
 */
class BatteryComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val state = applicationContext.graph.setup.state
        return renderBattery(
            this,
            request.complicationType,
            readComplicationSnapshot(applicationContext.graph.snapshots),
            state.activeName.takeIf { it.isNotBlank() },
            state.hasMultipleCars,
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        renderBattery(
            this,
            type,
            Snapshot(
                batteryPct = 78,
                updatedAtMs = System.currentTimeMillis(),
                channel = Channel.BLE,
            ),
        )
}

/** Climate: cabin temperature when it is on; tap opens the hold-to-confirm toggle. */
class ClimateComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        render(request.complicationType, readComplicationSnapshot(applicationContext.graph.snapshots), activeCarName())

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        render(type, preview(climateOn = true, insideTempC = 21f))

    private fun render(type: ComplicationType, s: Snapshot?, carName: String? = null): ComplicationData? =
        renderStatus(this, type, climateComplication(s), R.string.complication_climate_description, carName)
}

/** Locked or unlocked. A tap opens the app and does not start a command. */
class LockStatusComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        render(request.complicationType, readComplicationSnapshot(applicationContext.graph.snapshots), activeCarName())

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        render(type, preview(locked = true))

    private fun render(type: ComplicationType, s: Snapshot?, carName: String? = null): ComplicationData? =
        renderStatus(this, type, lockStatusContent(s), R.string.complication_lock_status_description, carName)
}

/** Bluetooth, Fleet online, asleep, or offline. Reads the stored snapshot only. */
class ConnectionComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        render(request.complicationType, readComplicationSnapshot(applicationContext.graph.snapshots), activeCarName())

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        render(type, preview().copy(channel = Channel.BLE))

    private fun render(type: ComplicationType, s: Snapshot?, carName: String? = null): ComplicationData? =
        renderStatus(this, type, connectionContent(s), R.string.complication_connection_description, carName)
}

/** Frunk, trunk and windows: closed, or which is open. A tap opens the app and does not start a command. */
class ClosuresComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        render(request.complicationType, readComplicationSnapshot(applicationContext.graph.snapshots), activeCarName())

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        render(type, preview(frunkOpen = false, trunkOpen = false, windowsOpen = false))

    private fun render(type: ComplicationType, s: Snapshot?, carName: String? = null): ComplicationData? =
        renderStatus(this, type, closuresContent(s), R.string.complication_closures_description, carName)
}

/** Quick-command shortcuts. Each tap opens hold-to-confirm for that [QuickAction] only. */
abstract class QuickCommandComplicationService : SuspendingComplicationDataSourceService() {
    protected abstract val action: QuickAction

    @get:StringRes
    protected abstract val descriptionRes: Int

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        render(request.complicationType, readComplicationSnapshot(applicationContext.graph.snapshots), activeCarName())

    override fun getPreviewData(type: ComplicationType): ComplicationData? = render(type, previewFor(action))

    private fun render(type: ComplicationType, s: Snapshot?, carName: String? = null): ComplicationData? =
        renderStatus(this, type, commandComplicationContent(action, s), descriptionRes, carName)

    private fun previewFor(action: QuickAction): Snapshot = when (action) {
        QuickAction.LOCK -> preview(locked = true)
        QuickAction.CLIMATE -> preview(climateOn = true)
        QuickAction.SENTRY -> preview(sentryOn = true)
        QuickAction.FRUNK -> preview(frunkOpen = false)
        QuickAction.TRUNK -> preview(trunkOpen = false)
        QuickAction.CHARGE_PORT -> preview(chargePortOpen = false)
        QuickAction.CHARGING -> preview(charging = true)
        else -> preview()
    }
}

class LockCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.LOCK
    override val descriptionRes = R.string.complication_command_lock_description
}

class ClimateCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.CLIMATE
    override val descriptionRes = R.string.complication_command_climate_description
}

class SentryCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.SENTRY
    override val descriptionRes = R.string.complication_command_sentry_description
}

class FrunkCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.FRUNK
    override val descriptionRes = R.string.complication_command_frunk_description
}

class TrunkCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.TRUNK
    override val descriptionRes = R.string.complication_command_trunk_description
}

class ChargePortCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.CHARGE_PORT
    override val descriptionRes = R.string.complication_command_charge_port_description
}

class ChargingCommandComplicationService : QuickCommandComplicationService() {
    override val action = QuickAction.CHARGING
    override val descriptionRes = R.string.complication_command_charging_description
}

object ComplicationUpdates {
    val services: List<Class<out SuspendingComplicationDataSourceService>> = listOf(
        BatteryComplicationService::class.java,
        ClimateComplicationService::class.java,
        LockStatusComplicationService::class.java,
        LockCommandComplicationService::class.java,
        ClimateCommandComplicationService::class.java,
        SentryCommandComplicationService::class.java,
        ClosuresComplicationService::class.java,
        ConnectionComplicationService::class.java,
        FrunkCommandComplicationService::class.java,
        TrunkCommandComplicationService::class.java,
        ChargePortCommandComplicationService::class.java,
        ChargingCommandComplicationService::class.java,
    )

    fun requestAll(context: Context) {
        services.forEach {
            ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, it)).requestUpdateAll()
        }
    }
}
