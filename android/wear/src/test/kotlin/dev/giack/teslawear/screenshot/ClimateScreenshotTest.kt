package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.wear.compose.material3.AppScaffold
import com.github.takahirom.roborazzi.captureRoboImage
import dev.giack.teslawear.protocol.ClimateKeeperMode
import dev.giack.teslawear.ui.ClimateKeeperControls
import dev.giack.teslawear.ui.WinterClimateControls
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.theme.TeslaTheme
import java.util.TimeZone
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Winter climate card: max defrost, heated wheel, and front seats.
 * Sample data only; the car is not commanded here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ClimateScreenshotTest : RoundDeviceScreenshotTest() {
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
        val snapshot = sampleSnapshot().copy(
            climateOn = true,
            insideTempC = 19.5f,
            setTempC = 21f,
            maxDefrostOn = false,
            steeringWheelHeater = true,
            steeringWheelHeaterSupported = true,
            seatHeaterLeft = 2,
            seatHeaterRight = 1,
            autoSeatClimateLeft = false,
            autoSeatClimateRight = false,
            seatHeatersSupported = true,
            autoSeatClimateSupported = true,
            climateKeeper = ClimateKeeperMode.OFF,
        )
        composeRule.setContent {
            TeslaTheme {
                AppScaffold {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        WinterClimateControls(
                            s = snapshot,
                            busy = false,
                            pendingSeatLeft = null,
                            pendingSeatRight = null,
                            onToggleMaxDefrost = {},
                            onToggleSteeringWheel = {},
                            onCycleSeat = {},
                            onConfirmSeat = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("climate", "climate", device))
    }
}

/**
 * Climate Keeper selector: Off, Keep, Dog, Camp. Sample data only.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KeeperScreenshotTest : RoundDeviceScreenshotTest() {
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
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        ClimateKeeperControls(
                            selected = ClimateKeeperMode.DOG,
                            confirm = null,
                            busy = false,
                            onSelect = {},
                            onConfirm = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("climate", "keeper", device))
    }
}
