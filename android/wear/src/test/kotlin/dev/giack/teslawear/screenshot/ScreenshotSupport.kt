package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.renderer.TileRenderer
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.rendering.ComplicationDrawable
import com.github.takahirom.roborazzi.captureRoboImage
import dev.giack.teslawear.R
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.ConnectionStatus
import dev.giack.teslawear.core.Snapshot
import dev.giack.teslawear.core.setup.CarModel
import dev.giack.teslawear.core.usage.BudgetLevel
import dev.giack.teslawear.tile.TileIds
import dev.giack.teslawear.tile.buildTileModel
import dev.giack.teslawear.tile.carTileLayout
import java.io.File
import java.util.concurrent.Executor
import java.util.function.Consumer
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Fixed clock so "updated 2 min ago" does not move between runs. */
internal const val SCREENSHOT_NOW_MS = 1_700_000_000_000L

/**
 * Fictional car state for screenshots. No VIN, token or location: the fields are the ones the
 * screens draw, and the numbers are made up.
 */
internal fun sampleSnapshot(): Snapshot = Snapshot(
    batteryPct = 78,
    rangeKm = 312,
    locked = true,
    climateOn = true,
    insideTempC = 21.4f,
    setTempC = 21f,
    chargeLimitPct = 80,
    charging = false,
    sentryOn = false,
    frunkOpen = false,
    trunkOpen = false,
    windowsOpen = false,
    updatedAtMs = SCREENSHOT_NOW_MS - 2 * 60_000,
    channel = Channel.BLE,
    connection = ConnectionStatus.BLUETOOTH,
)

enum class ScreenshotLocale {
    EN,
    IT,
}

data class WearDevice(val widthDp: Int, val locale: ScreenshotLocale) {
    val fileTag: String
        get() = when (locale) {
            ScreenshotLocale.EN -> "en"
            ScreenshotLocale.IT -> "it"
        }
}

internal fun screenshotContext(): Context = ApplicationProvider.getApplicationContext<Application>()

/** Fails the test when the device qualifier did not select the strings for [device]. */
internal fun Context.assertScreenshotLocale(device: WearDevice) {
    val refresh = getString(R.string.home_refresh)
    when (device.locale) {
        ScreenshotLocale.EN -> check("Refresh" in refresh) { "English resources were not selected: $refresh" }
        ScreenshotLocale.IT -> check("Aggiorna" in refresh) { "Italian resources were not selected: $refresh" }
    }
}

internal fun goldenFile(group: String, name: String, device: WearDevice): File {
    val file = File("src/test/snapshots/$group/${name}_${device.fileTag}_${device.widthDp}.png")
    file.parentFile?.mkdirs()
    return file
}

internal fun Bitmap.record(file: File) {
    captureRoboImage(file)
}

/** ProtoLayout tile, the same layout the Tile service publishes, on a round black screen. */
internal fun renderTile(context: Context, device: WearDevice): Bitmap {
    val snapshot = sampleSnapshot()
    val model = buildTileModel(
        snapshot,
        nowMs = SCREENSHOT_NOW_MS,
        meterLevel = BudgetLevel.OK,
        model = CarModel.MODEL_Y,
    )
    val layout = LayoutElementBuilders.Layout.Builder()
        .setRoot(carTileLayout(context, model, snapshot.locked))
        .build()
    val resources = ResourceBuilders.Resources.Builder()
        .setVersion("screenshot")
        .addIdToImageMapping(TileIds.CAR, androidImage(R.drawable.car_silhouette))
        .apply { TileIds.icons.forEach { (id, res) -> addIdToImageMapping(id, androidImage(res)) } }
        .build()
    val px = device.widthDp
    val parent = FrameLayout(context)
    parent.layoutParams = ViewGroup.LayoutParams(px, px)
    val renderer = TileRenderer.Builder(context, Executor { it.run() }, Consumer { }).build()
    renderer.inflateAsync(layout, resources, parent).get()
    val spec = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
    parent.measure(spec, spec)
    parent.layout(0, 0, px, px)
    return drawRound(px) { parent.draw(it) }
}

/** A complication drawn the way a watch face slot draws it, centred on a round screen. */
internal fun renderComplication(context: Context, data: ComplicationData, device: WearDevice): Bitmap {
    val px = device.widthDp
    val drawable = ComplicationDrawable(context)
    val style = drawable.activeStyle
    style.backgroundColor = Color.BLACK
    style.textColor = 0xFFF4F4F5.toInt()
    style.titleColor = 0xFF8B8B92.toInt()
    style.iconColor = 0xFFF4F4F5.toInt()
    style.rangedValuePrimaryColor = 0xFF3FBF6F.toInt()
    style.rangedValueSecondaryColor = 0xFF1D1D21.toInt()
    val slot = (px * 0.72f).toInt()
    val inset = (px - slot) / 2
    drawable.setBounds(inset, inset, inset + slot, inset + slot)
    drawable.setComplicationData(data, false)
    return drawRound(px) { drawable.draw(it) }
}

private fun drawRound(px: Int, draw: (Canvas) -> Unit): Bitmap {
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.BLACK)
    canvas.save()
    val path = Path().apply {
        addCircle(px / 2f, px / 2f, px / 2f, Path.Direction.CW)
    }
    canvas.clipPath(path)
    draw(canvas)
    canvas.restore()
    return bitmap
}

private fun androidImage(res: Int): ResourceBuilders.ImageResource =
    ResourceBuilders.ImageResource.Builder()
        .setAndroidResourceByResId(
            ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build(),
        )
        .build()

/**
 * One test per round size and locale. Qualifiers are constants because Robolectric reads them
 * from the annotation before the activity exists.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    application = Application::class,
    instrumentedPackages = ["androidx.wear.compose.materialcore"],
)
abstract class RoundDeviceScreenshotTest {
    @Test
    @Config(sdk = [34], application = Application::class, instrumentedPackages = ["androidx.wear.compose.materialcore"], qualifiers = "en-rUS-w192dp-h192dp-round-notnight-mdpi")
    fun smallEnglish() = render(WearDevice(192, ScreenshotLocale.EN))

    @Test
    @Config(sdk = [34], application = Application::class, instrumentedPackages = ["androidx.wear.compose.materialcore"], qualifiers = "it-rIT-w192dp-h192dp-round-notnight-mdpi")
    fun smallItalian() = render(WearDevice(192, ScreenshotLocale.IT))

    @Test
    @Config(sdk = [34], application = Application::class, instrumentedPackages = ["androidx.wear.compose.materialcore"], qualifiers = "en-rUS-w227dp-h227dp-round-notnight-mdpi")
    fun largeEnglish() = render(WearDevice(227, ScreenshotLocale.EN))

    @Test
    @Config(sdk = [34], application = Application::class, instrumentedPackages = ["androidx.wear.compose.materialcore"], qualifiers = "it-rIT-w227dp-h227dp-round-notnight-mdpi")
    fun largeItalian() = render(WearDevice(227, ScreenshotLocale.IT))

    protected abstract fun render(device: WearDevice)
}
