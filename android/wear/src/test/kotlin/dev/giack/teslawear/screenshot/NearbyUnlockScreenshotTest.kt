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
import dev.giack.teslawear.R
import dev.giack.teslawear.confirm.ConfirmScreen
import dev.giack.teslawear.confirm.ConfirmUi
import dev.giack.teslawear.confirm.Phase
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.ui.NearbySection
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.text
import dev.giack.teslawear.ui.theme.TeslaTheme
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Unlock offered under When nearby, with the doors warning. The car is known locked, so the lock
 * button resolves to Unlock. Nothing is armed and nothing is sent.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class NearbyUnlockRowScreenshotTest : RoundDeviceScreenshotTest() {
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
                    Box(Modifier.fillMaxSize().padding(top = 18.dp), contentAlignment = Alignment.TopCenter) {
                        NearbySection(
                            armedFlow = MutableStateFlow(null),
                            onCancel = {},
                            s = sampleSnapshot(),
                            now = SCREENSHOT_NOW_MS,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("nearby", "nearby_unlock", device))
    }
}

/**
 * The hold that arms Unlock. The amber line is the physical-unlock warning, in place of the
 * generic range note used for frunk, trunk and lock.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class NearbyUnlockConfirmScreenshotTest : RoundDeviceScreenshotTest() {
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
                ConfirmScreen(
                    ui = ConfirmUi(
                        label = text(R.string.command_unlock),
                        age = text(R.string.confirm_state_age, text(R.string.age_minutes, 2)),
                        phase = Phase.READY,
                        message = null,
                        nearby = true,
                        unlockRisk = true,
                    ),
                    action = QuickAction.LOCK,
                    armMode = true,
                    replacing = false,
                    onConfirm = {},
                    onArm = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("nearby", "nearby_unlock_confirm", device))
    }
}

private fun freezeClock() {
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    check(SystemClock.setCurrentTimeMillis(SCREENSHOT_NOW_MS)) { "clock rejected the screenshot time" }
}
