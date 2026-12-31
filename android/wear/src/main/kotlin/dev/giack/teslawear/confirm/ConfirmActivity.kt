package dev.giack.teslawear.confirm

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.width
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.wear.compose.material3.Text
import dev.giack.teslawear.R
import dev.giack.teslawear.core.ArmResult
import dev.giack.teslawear.core.CommandSurface
import dev.giack.teslawear.core.ConfirmationMode
import dev.giack.teslawear.core.ConfirmationRouting
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.SpokenCommand
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.protocol.VehicleCommand
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import dev.giack.teslawear.nearby.NearbyHost
import dev.giack.teslawear.ui.HoldToConfirmButton
import dev.giack.teslawear.ui.iconFor
import dev.giack.teslawear.ui.string
import dev.giack.teslawear.ui.theme.TeslaColors
import dev.giack.teslawear.ui.theme.TeslaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ConfirmViewModel(
    app: Application,
    action: QuickAction,
    explicit: VehicleCommand? = null,
    private val armMode: Boolean = false,
    private val fromVoice: Boolean = false,
) : AndroidViewModel(app) {
    private val graph = app.graph
    val controller = ConfirmController(
        action = action,
        explicit = explicit,
        snapshot = { graph.snapshots.load() },
        refresh = { trigger -> graph.provisioned()?.refresher?.refresh(trigger) ?: graph.snapshots.load() },
        refreshAfter = { follow ->
            graph.provisioned()?.refresher?.refresh(RefreshTrigger.AFTER_COMMAND, follow)
                ?: graph.snapshots.load()
        },
        execute = { cmd, progress ->
            (graph.provisioned()?.router?.execute(cmd, progress) ?: RouteOutcome.AuthRequired).also { Diag.i("Tile command $cmd → $it") }
        },
        afterCommand = { graph.notifySurfaces() },
        save = { graph.snapshots.save(it) },
        background = { block -> graph.appScope.launch { block() } },
        armNearby = if (graph.nearby.supported()) { cmd -> host?.let { graph.nearby.arm(cmd, it) } ?: ArmResult.Unavailable } else null,
    )

    /** The screen showing the system dialogs while arming; set by the activity. */
    var host: NearbyHost? = null

    init {
        viewModelScope.launch {
            controller.resolve()
            if (armMode) return@launch
            val command = controller.resolved ?: return@launch
            val settings = graph.confirmation.current()
            val mode = when {
                fromVoice && explicit != null -> {
                    val spoken = SpokenCommand.entries.firstOrNull { it.vehicleCommand == explicit }
                    if (spoken != null) ConfirmationRouting.forSpoken(spoken, settings) else ConfirmationMode.HOLD
                }
                explicit != null -> {
                    val spoken = SpokenCommand.entries.firstOrNull { it.vehicleCommand == explicit }
                    if (spoken != null) ConfirmationRouting.forDeepLink(spoken, settings) else ConfirmationMode.HOLD
                }
                else -> ConfirmationRouting.forQuickAction(CommandSurface.TILE, action, command, settings)
            }
            if (mode == ConfirmationMode.SINGLE_TAP) controller.confirm()
        }
    }

    fun confirm() { viewModelScope.launch { controller.confirm() } }

    fun armNearby() { viewModelScope.launch { controller.armNearby() } }

    /** The command already armed, if any: a new arm replaces it. */
    val armed get() = graph.nearby.store.state
}

/** Full-screen hold-to-confirm confirmation opened from the Tile and complications. */
class ConfirmActivity : ComponentActivity() {
    private var notificationReply: CompletableDeferred<Boolean>? = null
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationReply?.complete(it)
    }

    /** The system dialog the arming may need, shown from this screen. */
    private val host = object : NearbyHost {
        override suspend fun requestNotifications(): Boolean = withContext(Dispatchers.Main) {
            CompletableDeferred<Boolean>().also { notificationReply = it; notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }.await()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Exported for the Tile's LaunchAction: refuse touches while another app's window covers us.
        window.decorView.filterTouchesWhenObscured = true
        val spoken = intent.getStringExtra(EXTRA_COMMAND)?.let { SpokenCommand.fromLinkId(it) }
        val explicit = spoken?.vehicleCommand
        val action = spoken?.let(::quickActionFor)
            ?: intent.getStringExtra(EXTRA_ACTION)?.let { runCatching { QuickAction.valueOf(it) }.getOrNull() }
        if (action == null) { finish(); return }
        // Arm mode (from Home's "When nearby" row): only the arm hold, never an immediate send.
        val armMode = intent.getBooleanExtra(EXTRA_ARM, false)
        val fromVoice = intent.getBooleanExtra(EXTRA_VOICE, false)
        setContent {
            TeslaTheme {
                val vm: ConfirmViewModel = viewModel(factory = viewModelFactory { initializer { ConfirmViewModel(application, action, explicit, armMode, fromVoice) } })
                vm.host = host
                val ui by vm.controller.ui.collectAsState()
                val haptics = LocalHapticFeedback.current
                LaunchedEffect(ui.phase) {
                    when (ui.phase) {
                        Phase.DONE -> { haptics.performHapticFeedback(HapticFeedbackType.Confirm); delay(1_200); finish() }
                        Phase.ERROR, Phase.UNCERTAIN -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        else -> Unit
                    }
                }
                val armed by vm.armed.collectAsState()
                ConfirmScreen(
                    ui = ui,
                    action = action,
                    armMode = armMode,
                    replacing = armed != null,
                    onConfirm = vm::confirm,
                    onArm = vm::armNearby,
                )
            }
        }
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_ARM = "arm"
        const val EXTRA_COMMAND = "command"
        const val EXTRA_VOICE = "voice"

        fun intent(ctx: Context, action: QuickAction, arm: Boolean = false): Intent =
            Intent(ctx, ConfirmActivity::class.java).putExtra(EXTRA_ACTION, action.name).putExtra(EXTRA_ARM, arm)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        /** Explicit command from voice or a deep link: never resolved as a toggle. */
        fun intentForCommand(ctx: Context, command: SpokenCommand, fromVoice: Boolean = false): Intent =
            Intent(ctx, ConfirmActivity::class.java)
                .putExtra(EXTRA_COMMAND, command.linkId)
                .putExtra(EXTRA_ACTION, quickActionFor(command).name)
                .putExtra(EXTRA_VOICE, fromVoice)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

internal fun quickActionFor(command: SpokenCommand): QuickAction = when (command) {
    SpokenCommand.LOCK, SpokenCommand.UNLOCK -> QuickAction.LOCK
    SpokenCommand.OPEN_FRUNK -> QuickAction.FRUNK
    SpokenCommand.OPEN_TRUNK -> QuickAction.TRUNK
    SpokenCommand.CLIMATE_ON, SpokenCommand.CLIMATE_OFF, SpokenCommand.DEFROST_ON, SpokenCommand.DEFROST_OFF -> QuickAction.CLIMATE
    SpokenCommand.CHARGE_PORT_OPEN, SpokenCommand.CHARGE_PORT_CLOSE -> QuickAction.CHARGE_PORT
    SpokenCommand.FLASH -> QuickAction.LIGHTS
    SpokenCommand.HONK -> QuickAction.HORN
}

/**
 * Hold to confirm, and the second hold that arms a nearby command. [unlockRisk] replaces the usual
 * range note with the doors-unlock warning. A screenshot can draw this without the activity.
 */
@Composable
internal fun ConfirmScreen(
    ui: ConfirmUi,
    action: QuickAction,
    armMode: Boolean,
    replacing: Boolean,
    onConfirm: () -> Unit,
    onArm: () -> Unit,
) {
    val state = rememberTransformingLazyColumnState()
    val label = ui.label?.string().orEmpty()
    val canHold = ui.phase == Phase.READY || ui.phase == Phase.ERROR
    // With two holds the captions already say which is which: no shared hint.
    val hint = when {
        ui.phase != Phase.READY -> null
        armMode && !ui.nearby -> stringResource(R.string.nearby_unavailable_now)
        armMode -> stringResource(R.string.nearby_hold)
        ui.nearby -> null
        else -> stringResource(R.string.confirm_hold)
    }
    val shown = ui.message?.string() ?: hint
    AppScaffold {
        ScreenScaffold(scrollState = state) { padding ->
            TransformingLazyColumn(state = state, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
                item { Text(label, fontSize = if (ui.nearby && !armMode) 18.sp else 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, maxLines = 3) }
                item { Text(ui.age?.string().orEmpty(), fontSize = 11.sp, color = TeslaColors.Muted, textAlign = TextAlign.Center) }
                if (ui.nearby && canHold) {
                    // It fires on radio range, not on arrival. Unlock says so in plain words: the doors open.
                    item {
                        Text(
                            stringResource(if (ui.unlockRisk) R.string.nearby_unlock_warning else R.string.nearby_range_note),
                            fontSize = 11.sp, color = TeslaColors.Amber,
                            textAlign = TextAlign.Center, maxLines = 3, modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                item {
                    when (ui.phase) {
                        Phase.DONE -> Image(
                            painterResource(R.drawable.ic_check), null,
                            modifier = Modifier.padding(top = 12.dp).size(64.dp), colorFilter = ColorFilter.tint(TeslaColors.Green),
                        )
                        Phase.RESOLVING -> Spacer(Modifier.height(96.dp))
                        else -> Row(
                            Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            val slot = if (armMode || !ui.nearby) 72.dp else 52.dp
                            if (!armMode) {
                                HoldSlot(slot, if (ui.nearby) stringResource(R.string.nearby_now) else null) {
                                    HoldToConfirmButton(
                                        icon = iconFor(action), label = label, active = false, size = if (ui.nearby) 52.dp else 72.dp,
                                        enabled = canHold, onConfirmed = onConfirm,
                                    )
                                }
                            }
                            if (ui.nearby) {
                                HoldSlot(slot, stringResource(R.string.nearby_hold_caption)) {
                                    Box {
                                        HoldToConfirmButton(
                                            icon = iconFor(action), label = stringResource(R.string.nearby_arm_description, label), active = false,
                                            size = if (armMode) 72.dp else 48.dp, enabled = canHold, outlined = !armMode,
                                            onConfirmed = onArm,
                                        )
                                        Image(
                                            painterResource(R.drawable.ic_timer), null,
                                            modifier = Modifier.align(Alignment.TopEnd).size(20.dp)
                                                .background(TeslaColors.Accent, CircleShape).padding(3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                shown?.let {
                    item {
                        Text(
                            it, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 3,
                            modifier = Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp),
                            color = if (ui.phase == Phase.ERROR || ui.phase == Phase.UNCERTAIN) TeslaColors.Red else TeslaColors.Muted,
                        )
                    }
                }
                if (ui.nearby && canHold && replacing) {
                    item {
                        Text(
                            stringResource(R.string.nearby_replaces), fontSize = 11.sp, color = TeslaColors.Amber,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A hold centred in a fixed-height slot, with an optional caption that may wrap but is never cut. */
@Composable
private fun HoldSlot(height: Dp, caption: String?, hold: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
        Box(Modifier.height(height + 4.dp), contentAlignment = Alignment.Center) { hold() }
        caption?.let {
            Text(it, fontSize = 11.sp, color = TeslaColors.Muted, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
