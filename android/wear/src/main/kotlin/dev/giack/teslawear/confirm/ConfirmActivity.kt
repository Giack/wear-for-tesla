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
                Column(
                    Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val label = ui.label?.string().orEmpty()
                    Text(label, fontSize = 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
                    Text(ui.age?.string().orEmpty(), fontSize = 11.sp, color = TeslaColors.Muted, textAlign = TextAlign.Center)
                    when (ui.phase) {
                        Phase.DONE -> Image(
                            painterResource(R.drawable.ic_check), null,
                            modifier = Modifier.padding(top = 12.dp).size(64.dp), colorFilter = ColorFilter.tint(TeslaColors.Green),
                        )
                        else -> Row(
                            Modifier.padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val enabled = ui.phase == Phase.READY || ui.phase == Phase.ERROR
                            if (!armMode) {
                                HoldToConfirmButton(
                                    icon = iconFor(action), label = label, active = false, size = if (ui.nearby) 64.dp else 72.dp,
                                    enabled = enabled, onConfirmed = vm::confirm,
                                )
                            }
                            // Same 600 ms hold; arms the command shown above for when the car is near.
                            if (ui.nearby) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    HoldToConfirmButton(
                                        icon = iconFor(action), label = stringResource(R.string.nearby_arm), active = false,
                                        size = if (armMode) 72.dp else 44.dp, enabled = enabled, onConfirmed = vm::armNearby,
                                    )
                                    if (!armMode) Text(stringResource(R.string.nearby_arm), fontSize = 10.sp, color = TeslaColors.Muted)
                                }
                            }
                        }
                    }
                    val hold = if (armMode) R.string.nearby_hold else R.string.confirm_hold
                    val message = ui.message?.string()
                        ?: if (ui.phase == Phase.READY && (!armMode || ui.nearby)) stringResource(hold) else null
                    message?.let {
                        Text(
                            it, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
                            color = if (ui.phase == Phase.ERROR || ui.phase == Phase.UNCERTAIN) TeslaColors.Red else TeslaColors.Muted,
                        )
                    }
                }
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
