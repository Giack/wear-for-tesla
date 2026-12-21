package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.wear.compose.material3.AppScaffold
import com.github.takahirom.roborazzi.captureRoboImage
import dev.giack.teslawear.R
import dev.giack.teslawear.ui.FindCarBlock
import dev.giack.teslawear.ui.FindCarContent
import dev.giack.teslawear.ui.FindCarUi
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.text
import dev.giack.teslawear.ui.theme.TeslaTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class FindCarCompassScreenshotTest : RoundDeviceScreenshotTest() {
    @get:Rule
    val composeRule = AndroidComposeTestRule<ActivityScenarioRule<ScreenshotHostActivity>, ScreenshotHostActivity>(
        ActivityScenarioRule(Intent(ApplicationProvider.getApplicationContext(), ScreenshotHostActivity::class.java)),
    ) { rule ->
        var host: ScreenshotHostActivity? = null
        rule.scenario.onActivity { host = it }
        checkNotNull(host)
    }

    override fun render(device: WearDevice) {
        freezeFindCarClock()
        screenshotContext().assertScreenshotLocale(device)
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    FindCarContent(
                        ui = FindCarUi(
                            distance = text(R.string.find_car_meters, 120),
                            arrowDegrees = 32f,
                            showRefresh = true,
                        ),
                        onRefresh = {},
                        onAllow = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("findcar", "compass", device))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class FindCarUnavailableScreenshotTest : RoundDeviceScreenshotTest() {
    @get:Rule
    val composeRule = AndroidComposeTestRule<ActivityScenarioRule<ScreenshotHostActivity>, ScreenshotHostActivity>(
        ActivityScenarioRule(Intent(ApplicationProvider.getApplicationContext(), ScreenshotHostActivity::class.java)),
    ) { rule ->
        var host: ScreenshotHostActivity? = null
        rule.scenario.onActivity { host = it }
        checkNotNull(host)
    }

    override fun render(device: WearDevice) {
        freezeFindCarClock()
        screenshotContext().assertScreenshotLocale(device)
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    FindCarContent(
                        ui = FindCarUi(
                            block = FindCarBlock.NO_CAR_LOCATION,
                            message = text(R.string.find_car_no_location),
                            showRefresh = true,
                        ),
                        onRefresh = {},
                        onAllow = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("findcar", "compass_unavailable", device))
    }
}

private fun freezeFindCarClock() {
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    check(SystemClock.setCurrentTimeMillis(SCREENSHOT_NOW_MS)) { "clock rejected the screenshot time" }
}
