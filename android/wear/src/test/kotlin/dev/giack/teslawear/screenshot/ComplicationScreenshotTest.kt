package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Context
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import dev.giack.teslawear.R
import dev.giack.teslawear.complication.batteryContent
import dev.giack.teslawear.complication.closuresContent
import dev.giack.teslawear.complication.lockStatusContent
import dev.giack.teslawear.complication.renderStatus
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Battery, lock and closures. The battery line is the long slot (percentage, range, and the
 * charging label) with the ticking age left off: that age is a watch-face counter and would
 * change the golden every minute. Lock and closures use the same short-text data the services publish.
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

/** Charging, so the long line includes the translated "Charging" label as well as the percentage. */
private fun batteryData(context: Context): LongTextComplicationData {
    val content = batteryContent(
        sampleSnapshot().copy(charging = true),
        nowMs = SCREENSHOT_NOW_MS,
    )
    val line = content.longText.resolve(context.resources)
    val description = context.getString(R.string.complication_battery_description, line)
    return LongTextComplicationData.Builder(
        PlainComplicationText.Builder(line).build(),
        PlainComplicationText.Builder(description).build(),
    )
        .setMonochromaticImage(
            MonochromaticImage.Builder(Icon.createWithResource(context, R.drawable.ic_car)).build(),
        )
        .build()
}
