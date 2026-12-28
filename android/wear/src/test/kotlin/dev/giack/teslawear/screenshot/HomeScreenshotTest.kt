package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.wear.compose.material3.AppScaffold
import com.github.takahirom.roborazzi.captureRoboImage
import dev.giack.teslawear.core.setup.CarModel
import dev.giack.teslawear.core.usage.BudgetLevel
import dev.giack.teslawear.ui.HomeContent
import dev.giack.teslawear.ui.HomeController
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.UsageInfo
import dev.giack.teslawear.ui.theme.TeslaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import java.util.TimeZone
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class HomeScreenshotTest : RoundDeviceScreenshotTest() {
    @get:Rule
    val composeRule = AndroidComposeTestRule<ActivityScenarioRule<ScreenshotHostActivity>, ScreenshotHostActivity>(
        ActivityScenarioRule(
            Intent(
                ApplicationProvider.getApplicationContext(),
                ScreenshotHostActivity::class.java,
            ),
        ),
    ) { rule ->
        var host: ScreenshotHostActivity? = null
        rule.scenario.onActivity { host = it }
        checkNotNull(host)
    }

    override fun render(device: WearDevice) {
        // Paused looper (Compose's rule) ignores ShadowSystemClock.setNanoTime. The paused clock
        // follows SystemClock, and TimeText reads System.currentTimeMillis, so both stay put.
        // UTC so the drawn clock does not follow the machine's zone.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        check(SystemClock.setCurrentTimeMillis(SCREENSHOT_NOW_MS)) { "clock rejected the screenshot time" }
        check(SystemClock.uptimeMillis() == SCREENSHOT_NOW_MS) {
            "clock was not frozen: ${SystemClock.uptimeMillis()}"
        }
        val context = screenshotContext()
        context.assertScreenshotLocale(device)
        val snapshot = sampleSnapshot()
        val controller = HomeController(
            refresh = { snapshot },
            snapshot = { snapshot },
            execute = { _, _ -> error("a screenshot does not send a command") },
            usage = { UsageInfo(usd = 0.42, budgetUsd = 10.0, level = BudgetLevel.OK) },
            scope = CoroutineScope(SupervisorJob()),
            nowMs = { SCREENSHOT_NOW_MS },
        )
        runBlocking { controller.open() }
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    val ui by controller.ui.collectAsState()
                    HomeContent(
                        ui = ui,
                        frames = null,
                        model = CarModel.MODEL_Y,
                        nearbySupported = false,
                        nearbyArmed = MutableStateFlow(null),
                        onOpenSetup = {},
                        onRefresh = {},
                        onSend = {},
                        onAdjustTemp = {},
                        onAdjustChargeLimit = {},
                        onAdjustChargingAmps = {},
                        onConfirmChargeLimit = {},
                        onConfirmChargingAmps = {},
                        onToggleMaxDefrost = {},
                        onToggleSteeringWheel = {},
                        onCycleSeat = {},
                        onConfirmSeat = {},
                        onSelectKeeper = {},
                        onConfirmKeeper = {},
                        onCancelNearby = {},
                        onOpenFindCar = {},
                        onOpenVoice = {},
                        now = SCREENSHOT_NOW_MS,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("home", "home", device))
    }
}
