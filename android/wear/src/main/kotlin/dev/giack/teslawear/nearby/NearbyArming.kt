package dev.giack.teslawear.nearby

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.giack.teslawear.AppGraph
import dev.giack.teslawear.R
import dev.giack.teslawear.ble.AndroidBleLink
import dev.giack.teslawear.core.ArmResult
import dev.giack.teslawear.core.Armed
import dev.giack.teslawear.core.BleRange
import dev.giack.teslawear.core.DispatchOutcome
import dev.giack.teslawear.core.NearbyArm
import dev.giack.teslawear.core.NearbyCommands
import dev.giack.teslawear.core.NearbyController
import dev.giack.teslawear.core.NearbyDispatch
import dev.giack.teslawear.core.NearbyPlatform
import dev.giack.teslawear.core.RangeReading
import dev.giack.teslawear.core.SendResult
import dev.giack.teslawear.core.stateCode
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import dev.giack.teslawear.protocol.VehicleCommand
import dev.giack.teslawear.ui.MainActivity
import dev.giack.teslawear.ui.commandText
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** Gap between certain failures. Not applied before the first try. */
private const val RETRY_PAUSE_MS = 1_000L

/** What only a screen can do while arming: the notification permission dialog. */
interface NearbyHost {
    /** Shows the notification permission dialog; true if granted. */
    suspend fun requestNotifications(): Boolean
}

/**
 * The watch side of the nearby command. While a command is armed, the system scans for the car's
 * remembered Bluetooth address and wakes [NearbyScanReceiver] when it sees it: the filter runs in the
 * Bluetooth controller, and the app itself keeps no scan or process alive. Not companion device presence:
 * Wear OS refuses companion associations to third-party apps ("3p apps are not allowed to create
 * associations on watch"). The scan stops when the arm is settled, cancelled or expired.
 */
class NearbyArming(private val context: Context, private val graph: AppGraph) {
    val store = NearbyCommandStore(context)
    private val arm = NearbyArm(store)
    private val radio = BleNearbyRadio(graph)
    private val presence = Mutex()

    /** The watch has Bluetooth LE, so the system can scan for the car. */
    fun supported(): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private fun controller(host: NearbyHost?) =
        NearbyController(
            arm,
            NearbyDispatch(radio::send, clock = System::currentTimeMillis, pause = { delay(RETRY_PAUSE_MS) }),
            AndroidNearbyPlatform(context, graph, host),
        )

    /** After the hold: arms [cmd], or sends it at once if the car is already in range. */
    suspend fun arm(cmd: VehicleCommand, host: NearbyHost): ArmResult {
        val code = cmd.stateCode() ?: return ArmResult.Refused
        return presence.withLock { controller(host).arm(code, System.currentTimeMillis()) }
            .also { Diag.i("Nearby arm $code → $it") }
    }

    /**
     * The system's scan saw the car. Serialized: the scan reports it many times, and every report after
     * the first waits and then finds nothing armed. An arm in progress holds the lock across its dialog;
     * a report waiting behind it is still checked against the deadline when it runs.
     */
    suspend fun onCarSeen() = presence.withLock { controller(null).onCarSeen(System.currentTimeMillis()) }

    /** The one follow-up check, after a probe that could not run at arming. */
    suspend fun onRecheck() = presence.withLock { controller(null).onRecheck(System.currentTimeMillis()) }

    /** A process start: report a send that died in flight, or continue a certain failure that may still run. */
    suspend fun recover() = presence.withLock { controller(null).recover(System.currentTimeMillis()) }

    fun onExpiryDue() = controller(null).onExpiryDue(System.currentTimeMillis())

    fun cancel() {
        controller(null).cancel()
        Diag.i("Nearby cancelled")
    }

    /** Car removed: disarm and stop the system's scan for it. */
    fun forget() {
        controller(null).cancel()
        Diag.i("Nearby forgotten")
    }
}

private class AndroidNearbyPlatform(
    private val context: Context,
    private val graph: AppGraph,
    private val host: NearbyHost?,
) : NearbyPlatform {
    private val scanner: BluetoothLeScanner?
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
    private val notifications: NotificationManager get() = context.getSystemService(NotificationManager::class.java)
    private val address: String? get() = AndroidBleLink.knownCarAddress(context, graph.setup.state.car?.vin)

    override fun supported(): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    override fun knownCar(): Boolean = address != null

    override suspend fun notificationsAllowed(): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            host?.requestNotifications() == true

    /**
     * One check. A skipped scan is [BleRange.UNCHECKED], not "the car is away", so an already-near car
     * is not armed in silence. A failure of the check is the same: say so.
     */
    override suspend fun probe(): RangeReading =
        runCatching { graph.provisioned()?.bleLink?.presence(PROBE_MS) ?: RangeReading(BleRange.UNCHECKED, null) }
            .getOrDefault(RangeReading(BleRange.UNCHECKED, null))

    private fun canScan(): Boolean =
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    /** Explicit, so only the app's receiver gets the results; mutable, so the system can attach them. */
    private fun scanIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, SCAN_REQUEST, Intent(context, NearbyScanReceiver::class.java),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * The system scans for the car's address and wakes the receiver when it sees it. The filter is what
     * lets the scan go on with the screen off. Balanced mode: a car walked up to is seen in a few seconds.
     * Errors can quote the car's address, so only their class is logged.
     */
    @SuppressLint("MissingPermission")
    override fun startWatching(): Boolean {
        val mac = address ?: return false
        if (!canScan()) return false
        val scanner = scanner ?: return false
        val filter = ScanFilter.Builder().setDeviceAddress(mac).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
        val code = runCatching { scanner.startScan(listOf(filter), settings, scanIntent()) }
            .onFailure { Diag.w("Nearby scan failed: ${it.javaClass.simpleName}") }
            .getOrNull() ?: return false
        if (code != 0) Diag.w("Nearby scan refused: $code")
        return code == 0
    }

    @SuppressLint("MissingPermission")
    override fun stopWatching() {
        if (!canScan()) return
        val scanner = scanner ?: return
        runCatching { scanner.stopScan(scanIntent()) }
            .onFailure { Diag.w("Nearby scan stop failed: ${it.javaClass.simpleName}") }
    }

    private fun label(code: String): String =
        NearbyCommands.command(code)?.let { commandText(it).resolve(context.resources) } ?: code

    /** Armed: low importance, so it does not buzz while the user is still looking at the screen. Results: default. */
    private fun channels() {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ARMED, context.getString(R.string.nearby_channel_armed), NotificationManager.IMPORTANCE_LOW),
        )
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULT, context.getString(R.string.nearby_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        // Higher than the other results: an unlock is easy to miss, and this channel is what pops it up.
        // No new permission: the watch's own notification UI is the buzz and the card.
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_UNLOCK, context.getString(R.string.nearby_channel_unlock), NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancelIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, NearbyCancelReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    override fun showArmed(armed: Armed) = showArmedNotification(armed, unchecked = false)

    override fun showRangeUnchecked(armed: Armed) = showArmedNotification(armed, unchecked = true)

    private fun showArmedNotification(armed: Armed, unchecked: Boolean) {
        channels()
        val label = label(armed.code)
        val remaining = (armed.deadlineMs - System.currentTimeMillis()).coerceAtLeast(0)
        val body = when {
            unchecked -> context.getString(R.string.nearby_unchecked_hint)
            NearbyCommands.command(armed.code) == VehicleCommand.Unlock -> context.getString(R.string.nearby_unlock_warning)
            else -> context.getString(R.string.nearby_notification, label)
        }
        val notification = Notification.Builder(context, CHANNEL_ARMED)
            .setSmallIcon(R.drawable.ic_car)
            .setContentTitle(context.getString(R.string.nearby_armed, label))
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // The time left, counted down by the system; the notification goes away at the deadline.
            .setWhen(armed.deadlineMs).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setTimeoutAfter(remaining)
            // A tap opens the app; only the explicit action cancels, so a stray touch cannot drop the arm.
            .setContentIntent(openAppIntent())
            .addAction(Notification.Action.Builder(null, context.getString(R.string.nearby_cancel), cancelIntent()).build())
            .build()
        notify(notification)
    }

    override fun showResult(outcome: DispatchOutcome) {
        val (title, body) = when (outcome) {
            DispatchOutcome.Idle -> return
            is DispatchOutcome.Expired -> NearbyCommands.command(outcome.code)
                ?.let { context.getString(R.string.nearby_expired_command, commandText(it).resolve(context.resources)) }
                .orEmpty().ifEmpty { context.getString(R.string.nearby_expired) } to null
            is DispatchOutcome.Sent -> when (outcome.result) {
                SendResult.SENT -> context.getString(R.string.nearby_fired, label(outcome.code)) to
                    if (NearbyCommands.command(outcome.code) == VehicleCommand.Unlock) context.getString(R.string.nearby_unlock_fired) else null
                SendResult.NOT_SENT -> context.getString(R.string.nearby_failed, label(outcome.code)) to null
                SendResult.UNCERTAIN -> label(outcome.code) to context.getString(R.string.outcome_unknown)
            }
        }
        channels()
        val unlockSent = outcome is DispatchOutcome.Sent &&
            outcome.result == SendResult.SENT &&
            NearbyCommands.command(outcome.code) == VehicleCommand.Unlock
        val notification = Notification.Builder(context, if (unlockSent) CHANNEL_UNLOCK else CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_car)
            .setContentTitle(title)
            .apply { body?.let(::setContentText) }
            .setOngoing(false)
            .setAutoCancel(true)
            .setTimeoutAfter(RESULT_SHOWN_MS)
            .build()
        notify(notification)
    }

    private fun notify(notification: Notification) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        notifications.notify(NOTIFICATION_ID, notification)
    }

    override fun clearArmed() = notifications.cancel(NOTIFICATION_ID)

    override fun scheduleExpiry(armed: Armed) {
        val delay = (armed.deadlineMs - System.currentTimeMillis()).coerceAtLeast(0) + EXPIRY_SLACK_MS
        val request = OneTimeWorkRequestBuilder<NearbyExpiryWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(EXPIRY_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelExpiry() {
        WorkManager.getInstance(context).cancelUniqueWork(EXPIRY_WORK)
    }

    override fun scheduleRecheck(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<NearbyRecheckWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(RECHECK_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelRecheck() {
        WorkManager.getInstance(context).cancelUniqueWork(RECHECK_WORK)
    }

    private companion object {
        const val CHANNEL_RESULT = "nearby_command"
        const val CHANNEL_ARMED = "nearby_armed"
        const val CHANNEL_UNLOCK = "nearby_unlock"
        const val NOTIFICATION_ID = 7301
        const val SCAN_REQUEST = 1
        const val EXPIRY_WORK = "nearby-expiry"
        const val RECHECK_WORK = "nearby-recheck"
        /** One check at arming. Long enough to wait out a short scan-budget pause and still look. */
        const val PROBE_MS = NearbyArm.APPEAR_LATENCY_MS
        /** The job runs after the deadline, never on it, so it always finds the arm due. */
        const val EXPIRY_SLACK_MS = 5_000L
        const val RESULT_SHOWN_MS = 5 * 60_000L
    }
}

/** Clears an arm whose window closed without the car showing up. Late is fine: a detection checks the deadline itself. */
class NearbyExpiryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.graph.nearby.onExpiryDue()
        return Result.success()
    }
}

/** The single follow-up presence check. It does not schedule another one. */
class NearbyRecheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.graph.nearby.onRecheck()
        return Result.success()
    }
}
