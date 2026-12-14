package dev.giack.teslawear.nearby

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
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
import dev.giack.teslawear.core.Association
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** Gap between certain failures. Not applied before the first try. */
private const val RETRY_PAUSE_MS = 1_000L

/** What only a screen can do while arming: the two system dialogs. */
interface NearbyHost {
    /** Shows the notification permission dialog; true if granted. */
    suspend fun requestNotifications(): Boolean
    /** Shows the system's consent to watch for the car; true if the user allowed it. */
    suspend fun confirmAssociation(sender: IntentSender): Boolean
}

/**
 * The watch side of the nearby command. The system watches for the car's remembered Bluetooth address
 * (companion device presence). While it waits, the app does not scan and does not keep the radio on:
 * one check when arming, and at most one follow-up when that check could not run.
 */
class NearbyArming(private val context: Context, private val graph: AppGraph) {
    val store = NearbyCommandStore(context)
    private val arm = NearbyArm(store)
    private val radio = BleNearbyRadio(graph)
    private val presence = Mutex()

    /** The system can watch for a companion device on this watch. */
    fun supported(): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

    private fun controller(host: NearbyHost?, scope: CoroutineScope = graph.appScope) =
        NearbyController(
            arm,
            NearbyDispatch(radio::send, clock = System::currentTimeMillis, pause = { delay(RETRY_PAUSE_MS) }),
            AndroidNearbyPlatform(context, graph, host, scope),
        )

    /** After the hold: arms [cmd], or sends it at once if the car is already in range. */
    suspend fun arm(cmd: VehicleCommand, host: NearbyHost): ArmResult {
        val code = cmd.stateCode() ?: return ArmResult.Refused
        return presence.withLock { controller(host).arm(code, System.currentTimeMillis()) }
            .also { Diag.i("Nearby arm $code → $it") }
    }

    /**
     * The system saw the device of [associationId]. Serialized: a second report waits and then finds
     * nothing armed. An arm in progress holds the lock across its dialogs; a report waiting behind it is
     * still checked against the deadline when it runs.
     */
    suspend fun onCarAppeared(associationId: Int) =
        presence.withLock { controller(null).onCarAppeared(associationId, System.currentTimeMillis()) }

    /** The car left Bluetooth range. Does not send. */
    fun onCarLeft(associationId: Int) = controller(null).onCarLeft(associationId, System.currentTimeMillis())

    /** The one follow-up check, after a probe that could not run at arming. */
    suspend fun onRecheck() = presence.withLock { controller(null).onRecheck(System.currentTimeMillis()) }

    /** A process start: report a send that died in flight, or continue a certain failure that may still run. */
    suspend fun recover() = presence.withLock { controller(null).recover(System.currentTimeMillis()) }

    fun onExpiryDue() = controller(null).onExpiryDue(System.currentTimeMillis())

    fun cancel() {
        controller(null).cancel()
        Diag.i("Nearby cancelled")
    }

    /** Car removed: disarm, stop watching and drop the system's consent to watch for it. */
    fun forget() {
        controller(null).forget()
        Diag.i("Nearby forgotten")
    }
}

private class AndroidNearbyPlatform(
    private val context: Context,
    private val graph: AppGraph,
    private val host: NearbyHost?,
    private val scope: CoroutineScope,
) : NearbyPlatform {
    private val cdm: CompanionDeviceManager? get() = context.getSystemService(CompanionDeviceManager::class.java)
    private val notifications: NotificationManager get() = context.getSystemService(NotificationManager::class.java)
    private val address: String? get() = AndroidBleLink.knownCarAddress(context, graph.setup.state.car?.vin)

    override fun supported(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP) && cdm != null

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

    private fun association(): AssociationInfo? {
        val mac = address ?: return null
        return runCatching { cdm?.myAssociations?.firstOrNull { it.deviceMacAddress?.toString().equals(mac, ignoreCase = true) } }.getOrNull()
    }

    override suspend fun ensureAssociated(): Association {
        if (association() != null) return Association.ASSOCIATED
        val mac = address ?: return Association.NOT_FOUND
        val cdm = cdm ?: return Association.NOT_FOUND
        val host = host ?: return Association.REFUSED
        // A system-scanned association on the car's address: presence is then watched by the system.
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothLeDeviceFilter.Builder().setScanFilter(ScanFilter.Builder().setDeviceAddress(mac).build()).build())
            .setSingleDevice(true)
            .build()
        val done = CompletableDeferred<Association>()
        cdm.associate(request, context.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                scope.launch { if (!host.confirmAssociation(intentSender)) done.complete(Association.REFUSED) }
            }

            override fun onAssociationCreated(associationInfo: AssociationInfo) { done.complete(Association.ASSOCIATED) }

            // API 36 says why; before that, a failure is treated as "the car was not found".
            override fun onFailure(errorCode: Int, error: CharSequence?) {
                done.complete(
                    when (errorCode) {
                        CompanionDeviceManager.RESULT_USER_REJECTED, CompanionDeviceManager.RESULT_CANCELED -> Association.REFUSED
                        else -> Association.NOT_FOUND
                    },
                )
            }

            override fun onFailure(error: CharSequence?) { done.complete(Association.NOT_FOUND) }
        })
        return withTimeoutOrNull(ASSOCIATE_TIMEOUT_MS) { done.await() } ?: Association.NOT_FOUND
    }

    override fun startWatching(): Boolean {
        val cdm = cdm ?: return false
        val info = association() ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                cdm.startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(info.id).build())
            } else {
                @Suppress("DEPRECATION")
                cdm.startObservingDevicePresence(info.deviceMacAddress.toString())
            }
        }.onFailure { Diag.w("Nearby watch failed: ${it.javaClass.simpleName}") }.isSuccess
    }

    override fun stopWatching() {
        val cdm = cdm ?: return
        val info = association() ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                cdm.stopObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(info.id).build())
            } else {
                @Suppress("DEPRECATION")
                cdm.stopObservingDevicePresence(info.deviceMacAddress.toString())
            }
        }.onFailure { Diag.w("Nearby stop watching failed: ${it.javaClass.simpleName}") }
    }

    override fun isCurrentCar(associationId: Int): Boolean = association()?.id == associationId

    // Errors here can quote the car's address, so only their class is logged.
    override fun forgetCar() {
        val cdm = cdm ?: return
        runCatching { cdm.myAssociations.forEach { cdm.disassociate(it.id) } }
            .onFailure { Diag.w("Nearby disassociate failed: ${it.javaClass.simpleName}") }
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
        val body = if (unchecked) context.getString(R.string.nearby_unchecked_hint) else context.getString(R.string.nearby_notification, label)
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
                SendResult.SENT -> context.getString(R.string.nearby_fired, label(outcome.code)) to null
                SendResult.NOT_SENT -> context.getString(R.string.nearby_failed, label(outcome.code)) to null
                SendResult.UNCERTAIN -> label(outcome.code) to context.getString(R.string.outcome_unknown)
            }
        }
        channels()
        val notification = Notification.Builder(context, CHANNEL_RESULT)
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
        const val NOTIFICATION_ID = 7301
        const val EXPIRY_WORK = "nearby-expiry"
        const val RECHECK_WORK = "nearby-recheck"
        /** One check at arming. Long enough to wait out a short scan-budget pause and still look. */
        const val PROBE_MS = NearbyArm.APPEAR_LATENCY_MS
        const val ASSOCIATE_TIMEOUT_MS = 90_000L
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
