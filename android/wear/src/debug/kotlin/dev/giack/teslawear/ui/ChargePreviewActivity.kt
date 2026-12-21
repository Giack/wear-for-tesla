package dev.giack.teslawear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.wear.compose.material3.AppScaffold
import dev.giack.teslawear.ui.theme.TeslaTheme

/**
 * Debug-only screen of the charge controls, so an emulator can show them without a paired car.
 * The buttons do not send a command. Release builds do not include this activity.
 */
class ChargePreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ampsPending = intent.getBooleanExtra(EXTRA_AMPS, false)
        setContent {
            TeslaTheme {
                AppScaffold {
                    ChargeControls(
                        limitPct = 80,
                        pendingLimit = if (ampsPending) null else 90,
                        amps = 16,
                        pendingAmps = if (ampsPending) 10 else null,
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

    companion object {
        const val EXTRA_AMPS = "amps"
    }
}
