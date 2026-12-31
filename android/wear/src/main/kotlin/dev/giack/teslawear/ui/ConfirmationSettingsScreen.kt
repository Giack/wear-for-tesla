package dev.giack.teslawear.ui

import android.app.Application
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.giack.teslawear.R
import dev.giack.teslawear.core.ConfirmationMode
import dev.giack.teslawear.core.ConfirmationPolicy
import dev.giack.teslawear.core.ConfirmationSettings
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.graph
import dev.giack.teslawear.ui.theme.TeslaColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Edits Hold / Single tap per eligible command. Unlock and the driver door are not listed. */
class ConfirmationSettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    private val _settings = MutableStateFlow(graph.confirmation.current())
    val settings: StateFlow<ConfirmationSettings> = _settings

    fun cycle(action: QuickAction) {
        _settings.value = graph.confirmation.cycle(action)
    }
}

@Composable
fun ConfirmationSettingsScreen(vm: ConfirmationSettingsViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    ConfirmationSettingsContent(settings = settings, onCycle = vm::cycle)
}

/** Settings list without the view model, so a screenshot can draw the default Hold choices. */
@Composable
internal fun ConfirmationSettingsContent(
    settings: ConfirmationSettings,
    onCycle: (QuickAction) -> Unit,
) {
    val state = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { ListHeader { Text(stringResource(R.string.confirm_settings_title)) } }
            item {
                Text(
                    stringResource(R.string.confirm_settings_hint),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    color = TeslaColors.Muted,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
            ConfirmationPolicy.ELIGIBLE.forEach { action ->
                item {
                    val mode = settings.mode(action)
                    Button(onClick = { onCycle(action) }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(
                                R.string.confirm_settings_row,
                                stringResource(actionName(action)),
                                stringResource(modeLabel(mode)),
                            ),
                            maxLines = 2,
                        )
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.confirm_settings_unlock_note),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    color = TeslaColors.Muted,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
    }
}

private fun modeLabel(mode: ConfirmationMode): Int = when (mode) {
    ConfirmationMode.HOLD -> R.string.confirm_settings_hold
    ConfirmationMode.SINGLE_TAP -> R.string.confirm_settings_tap
}
