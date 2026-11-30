package dev.giack.teslawear.confirm

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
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
import dev.giack.teslawear.core.QuickAction
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.core.RouteOutcome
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

class ConfirmViewModel(app: Application, action: QuickAction) : AndroidViewModel(app) {
    private val graph = app.graph
    val controller = ConfirmController(
        action = action,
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

    init { viewModelScope.launch { controller.resolve() } }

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
    private var associationReply: CompletableDeferred<Boolean>? = null
    private val associationLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        associationReply?.complete(it.resultCode == RESULT_OK)
    }

    /** The two system dialogs the arming may need, shown from this screen. */
    private val host = object : NearbyHost {
        override suspend fun requestNotifications(): Boolean = withContext(Dispatchers.Main) {
            CompletableDeferred<Boolean>().also { notificationReply = it; notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }.await()

        override suspend fun confirmAssociation(sender: IntentSender): Boolean = withContext(Dispatchers.Main) {
            CompletableDeferred<Boolean>().also { associationReply = it; associationLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
        }.await()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Exported for the Tile's LaunchAction: refuse touches while another app's window covers us.
        window.decorView.filterTouchesWhenObscured = true
        val action = intent.getStringExtra(EXTRA_ACTION)?.let { runCatching { QuickAction.valueOf(it) }.getOrNull() }
        if (action == null) { finish(); return }
        // Arm mode (from Home's "When nearby" row): only the arm hold, never an immediate send.
        val armMode = intent.getBooleanExtra(EXTRA_ARM, false)
        setContent {
            TeslaTheme {
                val vm: ConfirmViewModel = viewModel(factory = viewModelFactory { initializer { ConfirmViewModel(application, action) } })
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
                // Scrolls, so long messages in any language never sit under the round bezel.
                AppScaffold {
                    ScreenScaffold(scrollState = state) { padding ->
                        TransformingLazyColumn(state = state, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
                            item { Text(label, fontSize = if (ui.nearby && !armMode) 18.sp else 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, maxLines = 3) }
                            item { Text(ui.age?.string().orEmpty(), fontSize = 11.sp, color = TeslaColors.Muted, textAlign = TextAlign.Center) }
                            if (ui.nearby && canHold) {
                                // It fires on radio range, not on arrival: say so above the holds, where it is seen at rest.
                                item {
                                    Text(
                                        stringResource(R.string.nearby_range_note), fontSize = 11.sp, color = TeslaColors.Amber,
                                        textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            }
                            item {
                                when (ui.phase) {
                                    Phase.DONE -> Image(
                                        painterResource(R.drawable.ic_check), null,
                                        modifier = Modifier.padding(top = 12.dp).size(64.dp), colorFilter = ColorFilter.tint(TeslaColors.Green),
                                    )
                                    // Nothing to hold until the command is resolved, so the layout never shifts under a finger.
                                    Phase.RESOLVING -> Spacer(Modifier.height(96.dp))
                                    else -> Row(
                                        Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        // Both holds sit in same-height slots, so their captions line up.
                                        // Two holds must both sit inside the circle, so they are smaller than a lone one (both ≥ 48 dp).
                                        val slot = if (armMode || !ui.nearby) 72.dp else 52.dp
                                        if (!armMode) {
                                            HoldSlot(slot, if (ui.nearby) stringResource(R.string.nearby_now) else null) {
                                                HoldToConfirmButton(
                                                    icon = iconFor(action), label = label, active = false, size = if (ui.nearby) 52.dp else 72.dp,
                                                    enabled = canHold, onConfirmed = vm::confirm,
                                                )
                                            }
                                        }
                                        // Same 600 ms hold, marked with a stopwatch: arms the command shown above for when the car is near.
                                        if (ui.nearby) {
                                            HoldSlot(slot, stringResource(R.string.nearby_hold_caption)) {
                                                Box {
                                                    // Outlined next to the filled "Now" hold, so the two never look alike.
                                                    HoldToConfirmButton(
                                                        icon = iconFor(action), label = stringResource(R.string.nearby_arm_description, label), active = false,
                                                        size = if (armMode) 72.dp else 48.dp, enabled = canHold, outlined = !armMode,
                                                        onConfirmed = vm::armNearby,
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
                            if (ui.nearby && canHold) {
                                if (armed != null) {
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

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_ARM = "arm"

        fun intent(ctx: Context, action: QuickAction, arm: Boolean = false): Intent =
            Intent(ctx, ConfirmActivity::class.java).putExtra(EXTRA_ACTION, action.name).putExtra(EXTRA_ARM, arm)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
