package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Context
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import dev.giack.teslawear.R
import dev.giack.teslawear.complication.batteryContent
import dev.giack.teslawear.complication.closuresContent
import dev.giack.teslawear.complication.connectionContent
import dev.giack.teslawear.complication.lockStatusContent
import dev.giack.teslawear.complication.renderStatus
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Battery, lock, closures and connection. The battery shots are the ring and the long slot, both
 * showing only the percentage. Lock, closures and connection use the short-text data the services publish.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ComplicationScreenshotTest : RoundDeviceScreenshotTest() {
    override fun render(device: WearDevice) {
        val context = screenshotContext()
        context.assertScreenshotLocale(device)
        val failures = mutableListOf<Throwable>()
        listOf(
            "battery" to { batteryData(context) },
            "battery-ring" to { batteryRing(context) },
            "connection" to {
                renderStatus(
                    context,
                    ComplicationType.SHORT_TEXT,
                    connectionContent(sampleSnapshot()),
                    R.string.complication_connection_description,
                )!!
            },
            "lock" to {
                renderStatus(
                    context,
                    ComplicationType.SHORT_TEXT,
                    lockStatusContent(sampleSnapshot()),
                    R.string.complication_lock_status_description,
                )!!
            },
            "closures" to {
                renderStatus(
                    context,
                    ComplicationType.SHORT_TEXT,
                    closuresContent(sampleSnapshot()),
                    R.string.complication_closures_description,
                )!!
            },
        ).forEach { (name, data) ->
            try {
                renderComplication(context, data(), device).record(goldenFile("complications", name, device))
            } catch (error: Throwable) {
                failures += error
            }
        }
        failures.firstOrNull()?.let { throw it }
    }
}

/** Long slot: only the percentage, even while the sample car is charging. */
private fun batteryData(context: Context): LongTextComplicationData {
    val content = batteryContent(
        sampleSnapshot().copy(charging = true),
        nowMs = SCREENSHOT_NOW_MS,
    )
    val line = content.longText.resolve(context.resources)
    val description = context.getString(R.string.complication_battery_description, content.text)
    return LongTextComplicationData.Builder(
        PlainComplicationText.Builder(line).build(),
        PlainComplicationText.Builder(description).build(),
    )
        .setMonochromaticImage(
            MonochromaticImage.Builder(Icon.createWithResource(context, R.drawable.ic_car)).build(),
        )
        .build()
}

private fun batteryRing(context: Context): RangedValueComplicationData {
    val content = batteryContent(sampleSnapshot(), nowMs = SCREENSHOT_NOW_MS)
    val description = context.getString(R.string.complication_battery_description, content.text)
    return RangedValueComplicationData.Builder(
        content.value,
        0f,
        100f,
        PlainComplicationText.Builder(description).build(),
    )
        .setText(PlainComplicationText.Builder(content.text).build())
        .setMonochromaticImage(
            MonochromaticImage.Builder(Icon.createWithResource(context, R.drawable.ic_car)).build(),
        )
        .build()
}
