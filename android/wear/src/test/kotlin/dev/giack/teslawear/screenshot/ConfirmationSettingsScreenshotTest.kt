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
import dev.giack.teslawear.core.ConfirmationSettings
import dev.giack.teslawear.ui.ConfirmationSettingsContent
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.theme.TeslaTheme
import java.util.TimeZone
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Default confirmation settings: every eligible command is Hold, and Unlock is not offered. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ConfirmationSettingsScreenshotTest : RoundDeviceScreenshotTest() {
    @get:Rule
    val composeRule = AndroidComposeTestRule<ActivityScenarioRule<ScreenshotHostActivity>, ScreenshotHostActivity>(
        ActivityScenarioRule(Intent(ApplicationProvider.getApplicationContext(), ScreenshotHostActivity::class.java)),
    ) { rule ->
        var host: ScreenshotHostActivity? = null
        rule.scenario.onActivity { host = it }
        checkNotNull(host)
    }

    override fun render(device: WearDevice) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        check(SystemClock.setCurrentTimeMillis(SCREENSHOT_NOW_MS)) { "clock rejected the screenshot time" }
        screenshotContext().assertScreenshotLocale(device)
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    ConfirmationSettingsContent(settings = ConfirmationSettings.DEFAULT, onCycle = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("settings", "confirmation", device))
    }
}
