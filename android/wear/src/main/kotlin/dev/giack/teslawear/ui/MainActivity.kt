package dev.giack.teslawear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.AppScaffold
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import dev.giack.teslawear.core.setup.OnboardingStep
import dev.giack.teslawear.setup.CarSelectScreen
import dev.giack.teslawear.setup.OnboardingScreen
import dev.giack.teslawear.setup.OnboardingViewModel
import dev.giack.teslawear.setup.SetupScreen
import dev.giack.teslawear.setup.SetupViewModel
import dev.giack.teslawear.ui.theme.TeslaTheme
import dev.giack.teslawear.voice.VoiceActivity

class MainActivity : ComponentActivity() {
    private val setup: SetupViewModel by viewModels()
    private val home: HomeViewModel by viewModels()
    private val findCar: FindCarViewModel by viewModels()
    private val onboarding: OnboardingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.filterTouchesWhenObscured = true
        setContent {
            TeslaTheme {
                AppScaffold {
                    val setupUi by setup.ui.collectAsState()
                    val homeUi by home.controller.ui.collectAsState()
                    val findUi by findCar.controller.ui.collectAsState()
                    val onboardingUi by onboarding.ui.collectAsState()
                    var showSetup by remember { mutableStateOf(false) }
                    var showAbout by remember { mutableStateOf(false) }
                    var showTile by remember { mutableStateOf(false) }
                    var showConfirmation by remember { mutableStateOf(false) }
                    var showCars by remember { mutableStateOf(false) }
                    var showFindCar by remember { mutableStateOf(false) }
                    val onboarded = onboardingUi.step == OnboardingStep.DONE
                    // onResume opens Home on every launch; this covers only onboarding finishing on screen.
                    var wasOnboarded by remember { mutableStateOf(onboarded) }
                    LaunchedEffect(onboarded) {
                        if (onboarded && !wasOnboarded) { setup.reload(); home.open() }
                        wasOnboarded = onboarded
                    }
                    // Leaving Settings: the car's model or paint may have changed, so Home redraws the car.
                    var wasInSetup by remember { mutableStateOf(showSetup) }
                    LaunchedEffect(showSetup) {
                        if (wasInSetup && !showSetup && onboarded) home.reloadFrames()
                        wasInSetup = showSetup
                    }
                    BackHandler(enabled = showTile) { showTile = false }
                    BackHandler(enabled = showConfirmation) { showConfirmation = false }
                    BackHandler(enabled = onboarded && showSetup && !showAbout && !showTile && !showConfirmation && !showCars) { showSetup = false }
                    BackHandler(enabled = showAbout) { showAbout = false }
                    BackHandler(enabled = showCars || setupUi.needsCarChoice) {
                        if (!setupUi.needsCarChoice) showCars = false
                    }
                    BackHandler(
                        enabled = showFindCar && !showSetup && !showAbout && !showTile && !showConfirmation && !showCars && !setupUi.needsCarChoice,
                    ) { showFindCar = false }
                    when {
                        showCars || setupUi.needsCarChoice -> CarSelectScreen(onSelected = {
                            setup.reload()
                            showCars = false
                            home.showCached()
                            home.reloadFrames()
                        })
                        !onboarded -> OnboardingScreen(onboarding)
                        showTile -> TileCommandsScreen()
                        showConfirmation -> ConfirmationSettingsScreen()
                        showAbout -> AboutScreen()
                        // Fleet mode needs the Tesla login before Home can read anything remotely.
                        showSetup || (setupUi.fleet && !setupUi.loggedIn) || homeUi.authRequired || findUi.authRequired -> SetupScreen(
                            setup,
                            onCarRemoved = {
                                showSetup = false
                                showTile = false
                                showConfirmation = false
                                showCars = false
                                showFindCar = false
                                onboarding.reload()
                            },
                            onOpenAbout = { showAbout = true },
                            onOpenTile = { showTile = true },
                            onOpenCars = { showCars = true },
                            onOpenConfirmation = { showConfirmation = true },
                        )
                        showFindCar -> FindCarScreen(findCar)
                        else -> HomeScreen(
                            home,
                            onOpenSetup = { showSetup = true },
                            onOpenFindCar = { showFindCar = true },
                            onOpenVoice = { startActivity(VoiceActivity.intent(this@MainActivity)) },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        onboarding.reload()
        setup.reload()
        if (onboarding.ui.value.step == OnboardingStep.DONE) home.open()
    }
}
