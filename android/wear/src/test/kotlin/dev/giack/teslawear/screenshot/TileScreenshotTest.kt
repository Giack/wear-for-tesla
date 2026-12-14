package dev.giack.teslawear.screenshot

import android.app.Application
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Tile's ProtoLayout, inflated with the tiles renderer (no emulator). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class TileScreenshotTest : RoundDeviceScreenshotTest() {
    override fun render(device: WearDevice) {
        val context = screenshotContext()
        context.assertScreenshotLocale(device)
        renderTile(context, device).record(goldenFile("tile", "tile", device))
    }
}
