package dev.giack.teslawear.screenshot

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.github.takahirom.roborazzi.captureRoboImage
import dev.giack.teslawear.R
import dev.giack.teslawear.ui.ScreenshotHostActivity
import dev.giack.teslawear.ui.text
import dev.giack.teslawear.ui.theme.TeslaTheme
import dev.giack.teslawear.voice.VoicePhase
import dev.giack.teslawear.voice.VoiceScreen
import dev.giack.teslawear.voice.VoiceScreenUi
import java.util.TimeZone
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Unrecognized speech: examples, nothing sent, the car stays asleep. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class VoiceScreenshotTest : RoundDeviceScreenshotTest() {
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
                VoiceScreen(
                    ui = VoiceScreenUi(
                        phase = VoicePhase.UNRECOGNIZED,
                        message = text(R.string.voice_unrecognized),
                        heard = "play music",
                    ),
                    onRetry = {},
                    onClose = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(goldenFile("voice", "voice_unrecognized", device))
    }
}
