package dev.giack.teslawear.voice

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.giack.teslawear.R
import dev.giack.teslawear.confirm.ConfirmActivity
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.CommandFollowUp
import dev.giack.teslawear.core.CommandLinks
import dev.giack.teslawear.core.ConfirmationMode
import dev.giack.teslawear.core.ConfirmationRouting
import dev.giack.teslawear.core.LinkTarget
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.SpokenCommand
import dev.giack.teslawear.core.VoiceCommandParser
import dev.giack.teslawear.core.afterOutcome
import dev.giack.teslawear.core.stateCode
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.VehicleCommand
import dev.giack.teslawear.ui.UiText
import dev.giack.teslawear.ui.commandText
import dev.giack.teslawear.ui.outcomeText
import dev.giack.teslawear.ui.progressText
import dev.giack.teslawear.ui.string
import dev.giack.teslawear.ui.text
import dev.giack.teslawear.ui.theme.TeslaColors
import dev.giack.teslawear.ui.theme.TeslaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class VoicePhase { LISTENING, NO_RECOGNIZER, UNRECOGNIZED, SENDING, DONE, ERROR }

data class VoiceScreenUi(
    val phase: VoicePhase,
    val message: UiText? = null,
    val heard: String? = null,
)

/**
 * Voice and deep-link entry. Opening this screen never reads or wakes the car.
 * High-impact commands leave for hold-to-confirm; the rest run here with haptic feedback.
 */
class VoiceViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    private val _ui = MutableStateFlow(VoiceScreenUi(VoicePhase.LISTENING))
    val ui: StateFlow<VoiceScreenUi> = _ui

    fun noRecognizer() {
        _ui.value = VoiceScreenUi(VoicePhase.NO_RECOGNIZER, text(R.string.voice_no_recognizer))
    }

    fun unrecognized(heard: String?) {
        _ui.value = VoiceScreenUi(VoicePhase.UNRECOGNIZED, text(R.string.voice_unrecognized), heard)
    }

    fun listening() {
        _ui.value = VoiceScreenUi(VoicePhase.LISTENING, text(R.string.voice_listening))
    }

    fun execute(command: SpokenCommand) {
        viewModelScope.launch { run(command.vehicleCommand, command) }
    }

    private suspend fun run(vehicle: VehicleCommand, spoken: SpokenCommand) {
        _ui.value = VoiceScreenUi(VoicePhase.SENDING, text(R.string.progress_running, commandText(vehicle)))
        val outcome = graph.provisioned()?.router?.execute(vehicle) { progress ->
            _ui.value = _ui.value.copy(message = progressText(progress))
        } ?: RouteOutcome.AuthRequired
        Diag.i("Voice command $vehicle → $outcome")
        val failure = outcomeText(outcome)
        graph.snapshots.load()?.let { current ->
            val next = current.afterOutcome(vehicle, outcome, System.currentTimeMillis())
            if (next != current) graph.snapshots.save(next)
        }
        val done = outcome as? RouteOutcome.Done
        val fleetOrWoken = done?.result == CommandResult.Ok && vehicle.stateCode() != null &&
            (done.channel == Channel.CLOUD || outcome.woke)
        graph.appScope.launch {
            runCatching {
                graph.provisioned()?.refresher?.refresh(RefreshTrigger.AFTER_COMMAND, CommandFollowUp(vehicle, fleetOrWoken))
            }
            graph.notifySurfaces()
        }
        _ui.value = if (failure == null) {
            VoiceScreenUi(VoicePhase.DONE, commandText(vehicle))
        } else {
            VoiceScreenUi(VoicePhase.ERROR, failure)
        }
    }
}

class VoiceActivity : ComponentActivity() {
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        val vm = voiceVm ?: return@registerForActivityResult
        handleSpeech(vm, spoken)
    }
    private var voiceVm: VoiceViewModel? = null
    private var speechStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.filterTouchesWhenObscured = true
        setContent {
            TeslaTheme {
                val vm: VoiceViewModel = viewModel(factory = viewModelFactory { initializer { VoiceViewModel(application) } })
                voiceVm = vm
                val ui by vm.ui.collectAsState()
                val haptics = LocalHapticFeedback.current
                LaunchedEffect(Unit) { startFromIntent(vm) }
                LaunchedEffect(ui.phase) {
                    when (ui.phase) {
                        VoicePhase.DONE -> {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            delay(1_200)
                            finish()
                        }
                        VoicePhase.ERROR, VoicePhase.UNRECOGNIZED, VoicePhase.NO_RECOGNIZER ->
                            haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        else -> Unit
                    }
                }
                VoiceScreen(ui = ui, onRetry = { launchSpeech(vm) }, onClose = { finish() })
            }
        }
    }

    private fun startFromIntent(vm: VoiceViewModel) {
        if (speechStarted) return
        speechStarted = true
        val data = intent?.dataString
        val extra = intent?.getStringExtra(CommandLinks.EXTRA_COMMAND)
        val target = when {
            extra != null -> SpokenCommand.fromLinkId(extra)?.let { LinkTarget.Command(it) }
            data != null -> CommandLinks.parse(data)
            intent?.action == CommandLinks.ACTION_COMMAND ->
                intent.getStringExtra(CommandLinks.EXTRA_COMMAND)?.let { SpokenCommand.fromLinkId(it) }?.let { LinkTarget.Command(it) }
            else -> LinkTarget.Voice
        }
        when (target) {
            LinkTarget.Voice, null -> {
                if (target == null && data != null) vm.unrecognized(data) else launchSpeech(vm)
            }
            is LinkTarget.Command -> dispatch(vm, target.command, fromVoice = false)
        }
    }

    private fun handleSpeech(vm: VoiceViewModel, spoken: String?) {
        val command = spoken?.let { VoiceCommandParser.parse(it) }
        if (command == null) vm.unrecognized(spoken) else dispatch(vm, command, fromVoice = true)
    }

    private fun dispatch(vm: VoiceViewModel, command: SpokenCommand, fromVoice: Boolean) {
        val settings = graph.confirmation.current()
        val mode = if (fromVoice) ConfirmationRouting.forSpoken(command, settings) else ConfirmationRouting.forDeepLink(command, settings)
        if (mode == ConfirmationMode.HOLD) {
            startActivity(ConfirmActivity.intentForCommand(this, command, fromVoice = fromVoice))
            finish()
        } else {
            vm.execute(command)
        }
    }

    private fun launchSpeech(vm: VoiceViewModel) {
        val intent = speechIntent(this)
        if (intent.resolveActivity(packageManager) == null) {
            vm.noRecognizer()
            return
        }
        vm.listening()
        speech.launch(intent)
    }

    companion object {
        fun intent(ctx: Context): Intent =
            Intent(ctx, VoiceActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        fun speechIntent(ctx: Context): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, ctx.getString(R.string.voice_prompt))
    }
}

@Composable
internal fun VoiceScreen(ui: VoiceScreenUi, onRetry: () -> Unit, onClose: () -> Unit) {
    AppScaffold {
        ScreenScaffold { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                if (ui.phase == VoicePhase.LISTENING || ui.phase == VoicePhase.SENDING || ui.phase == VoicePhase.DONE) {
                    Image(
                        painterResource(R.drawable.ic_mic),
                        contentDescription = stringResource(R.string.voice_open),
                        modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(TeslaColors.Accent),
                    )
                }
                Text(
                    ui.message?.string() ?: stringResource(R.string.voice_listening),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = if (ui.phase == VoicePhase.ERROR || ui.phase == VoicePhase.UNRECOGNIZED || ui.phase == VoicePhase.NO_RECOGNIZER) {
                        TeslaColors.Red
                    } else {
                        TeslaColors.Ink
                    },
                )
                if (ui.phase == VoicePhase.UNRECOGNIZED) {
                    Text(
                        stringResource(R.string.voice_examples),
                        fontSize = 11.sp,
                        color = TeslaColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text(
                        stringResource(R.string.voice_retry),
                        fontSize = 13.sp,
                        color = TeslaColors.Accent,
                        modifier = Modifier.padding(top = 6.dp).clickable(onClick = onRetry).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (ui.phase == VoicePhase.NO_RECOGNIZER || ui.phase == VoicePhase.ERROR) {
                    Text(
                        stringResource(R.string.voice_close),
                        fontSize = 13.sp,
                        color = TeslaColors.Accent,
                        modifier = Modifier.padding(top = 6.dp).clickable(onClick = onClose).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}
