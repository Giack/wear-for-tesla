package dev.giack.teslawear.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import dev.giack.teslawear.R
import dev.giack.teslawear.core.RefreshTrigger
import dev.giack.teslawear.find.WatchFindCarSession
import dev.giack.teslawear.graph
import dev.giack.teslawear.ui.theme.TeslaColors
import kotlinx.coroutines.launch

class FindCarViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    val controller = FindCarController(
        fleetEnabled = { graph.setup.state.fleetEnabled },
        snapshot = { graph.snapshots.load() },
        refresh = { trigger ->
            // The compass never refreshes on its own. This is the home screen's manual refresh.
            check(trigger == RefreshTrigger.MANUAL) { "Find my car refreshes only when you tap Refresh" }
            graph.provisioned()?.refresher?.refresh(trigger) ?: graph.snapshots.load()
        },
    )

    fun refresh() = viewModelScope.launch {
        controller.refreshNow()
        graph.notifySurfaces()
    }
}

@Composable
fun FindCarScreen(vm: FindCarViewModel) {
    val ui by vm.controller.ui.collectAsState()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        val allowed = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        vm.controller.onPermission(allowed)
    }
    LaunchedEffect(Unit) {
        vm.controller.open()
        val hardware = WatchFindCarSession(context).hardware()
        vm.controller.onHardware(hardware.gps, hardware.compass)
        if (hasLocationPermission(context)) {
            vm.controller.onPermission(true)
        } else if (vm.controller.ui.value.block != FindCarBlock.BLE_ONLY) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }
    DisposableEffect(ui.tracking) {
        if (!ui.tracking) {
            onDispose { }
        } else {
            val session = WatchFindCarSession(context)
            session.start(onFix = vm.controller::onUserFix, onHeading = vm.controller::onHeading)
            onDispose { session.stop() }
        }
    }
    DisposableEffect(Unit) {
        onDispose { vm.controller.clearUserFix() }
    }
    FindCarContent(
        ui = ui,
        onRefresh = vm::refresh,
        onAllow = {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        },
    )
}

@Composable
internal fun FindCarContent(ui: FindCarUi, onRefresh: () -> Unit, onAllow: () -> Unit) {
    val direction = stringResource(R.string.find_car_direction)
    ScreenScaffold { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val dial = (maxHeight * 0.34f).coerceIn(48.dp, 80.dp)
            val arrow = ui.arrowDegrees
            val distance = ui.distance
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth(0.78f)) {
                if (arrow != null && distance != null) {
                    CompassDial(arrow, direction, Modifier.padding(top = 2.dp).size(dial))
                    Text(
                        distance.string(),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraLight,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                } else {
                    Text(
                        stringResource(R.string.find_car_title),
                        fontSize = 11.sp,
                        letterSpacing = 0.4.sp,
                        color = TeslaColors.Muted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    ui.message?.let { message ->
                        Text(
                            message.string(),
                            fontSize = 12.sp,
                            color = TeslaColors.Ink,
                            textAlign = TextAlign.Center,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                if (ui.showRefresh) {
                    TextButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth().height(28.dp)) {
                        Text(stringResource(R.string.home_refresh), fontSize = 12.sp, maxLines = 1, color = TeslaColors.Muted)
                    }
                }
                if (ui.showAllow) {
                    TextButton(onClick = onAllow, modifier = Modifier.fillMaxWidth().height(32.dp)) {
                        Text(stringResource(R.string.find_car_allow), fontSize = 12.sp, maxLines = 1, color = TeslaColors.Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompassDial(degrees: Float, description: String, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = description }) {
        val c = center
        val radius = size.minDimension / 2f
        drawCircle(TeslaColors.Chip, radius = radius, center = c)
        drawCircle(
            TeslaColors.Muted.copy(alpha = 0.85f),
            radius = radius - 1.dp.toPx(),
            center = c,
            style = Stroke(width = 1.5.dp.toPx()),
        )
        val tickOuter = 5.dp.toPx()
        for (step in 0 until 12) {
            rotate(step * 30f, c) {
                val major = step % 3 == 0
                val color = when {
                    step == 0 -> TeslaColors.Accent
                    major -> TeslaColors.Ink
                    else -> TeslaColors.Muted
                }
                drawLine(
                    color = color,
                    start = Offset(c.x, c.y - radius + tickOuter),
                    end = Offset(c.x, c.y - radius + tickOuter + if (major) 9.dp.toPx() else 5.dp.toPx()),
                    strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        rotate(degrees, c) {
            val path = Path().apply {
                moveTo(c.x, c.y - radius * 0.58f)
                lineTo(c.x - radius * 0.16f, c.y + radius * 0.2f)
                lineTo(c.x, c.y + radius * 0.04f)
                lineTo(c.x + radius * 0.16f, c.y + radius * 0.2f)
                close()
            }
            drawPath(path, TeslaColors.Accent)
        }
        drawCircle(TeslaColors.Ink, radius = 3.dp.toPx(), center = c)
    }
}

private fun hasLocationPermission(context: android.content.Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
}
