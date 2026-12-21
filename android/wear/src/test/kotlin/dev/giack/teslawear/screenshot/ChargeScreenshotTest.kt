package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.wear.compose.material3.AppScaffold
import com.github.takahirom.roborazzi.captureRoboImage
import dev.giack.teslawear.ui.ChargeControls
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.theme.TeslaTheme
import java.util.TimeZone
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The charge limit and charging current controls, with a change waiting for the hold.
 * One image shows the limit ready to send, the other the current. The car is not commanded here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ChargeLimitScreenshotTest : RoundDeviceScreenshotTest() {
    @get:Rule
    val composeRule = AndroidComposeTestRule<ActivityScenarioRule<ScreenshotHostActivity>, ScreenshotHostActivity>(
        ActivityScenarioRule(Intent(ApplicationProvider.getApplicationContext(), ScreenshotHostActivity::class.java)),
    ) { rule ->
        var host: ScreenshotHostActivity? = null
        rule.scenario.onActivity { host = it }
        checkNotNull(host)
    }

    override fun render(device: WearDevice) {
        freezeClock()
        screenshotContext().assertScreenshotLocale(device)
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    Box(
                        Modifier.fillMaxSize().padding(top = 14.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        ChargeControls(
                                limitPct = 80,
                                pendingLimit = 90,
                                amps = 16,
                                pendingAmps = null,
                                busy = false,
                                onAdjustLimit = {},
                                onAdjustAmps = {},
                                onConfirmLimit = {},
                                onConfirmAmps = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("charge", "charge_limit", device))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ChargeCurrentScreenshotTest : RoundDeviceScreenshotTest() {
    @get:Rule
    val composeRule = AndroidComposeTestRule<ActivityScenarioRule<ScreenshotHostActivity>, ScreenshotHostActivity>(
        ActivityScenarioRule(Intent(ApplicationProvider.getApplicationContext(), ScreenshotHostActivity::class.java)),
    ) { rule ->
        var host: ScreenshotHostActivity? = null
        rule.scenario.onActivity { host = it }
        checkNotNull(host)
    }

    override fun render(device: WearDevice) {
        freezeClock()
        screenshotContext().assertScreenshotLocale(device)
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    Box(
                        Modifier.fillMaxSize().padding(top = 14.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        ChargeControls(
                                limitPct = 80,
                                pendingLimit = null,
                                amps = 16,
                                pendingAmps = 10,
                                busy = false,
                                onAdjustLimit = {},
                                onAdjustAmps = {},
                                onConfirmLimit = {},
                                onConfirmAmps = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("charge", "charge_current", device))
    }
}

private fun freezeClock() {
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    check(SystemClock.setCurrentTimeMillis(SCREENSHOT_NOW_MS)) { "clock rejected the screenshot time" }
}
