package dev.giack.teslawear.nearby

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.content.Intent
import android.os.Build
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Bound by the system when the watched car comes into Bluetooth range. The service also starts itself
 * for the length of the send, so the process stays up if the system unbinds before the send finishes.
 * It never starts watching by itself: only an arm does. The send keeps running if the binding drops.
 */
class CarPresenceService : CompanionDeviceService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var latestStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        return START_NOT_STICKY
    }

    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (Build.VERSION.SDK_INT < 36) return
        when (event.event) {
            DevicePresenceEvent.EVENT_BLE_APPEARED -> appeared(event.associationId)
            DevicePresenceEvent.EVENT_BLE_DISAPPEARED -> left(event.associationId)
            else -> Unit
        }
    }

    @Deprecated("Replaced by onDevicePresenceEvent on API 36")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) appeared(associationInfo.id)
    }

    @Deprecated("Replaced by onDevicePresenceEvent on API 36")
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) left(associationInfo.id)
    }

    /** Only the current car's association counts; an older one is ignored by the controller. */
    private fun appeared(associationId: Int) {
        Diag.i("Nearby: device in range")
        val pinned = runCatching { startService(Intent(this, CarPresenceService::class.java)) }.isSuccess
        scope.launch {
            try {
                graph.nearby.onCarAppeared(associationId)
            } finally {
                if (pinned) runCatching { stopSelf(latestStartId) }
            }
        }
    }

    private fun left(associationId: Int) {
        Diag.i("Nearby: device left range")
        scope.launch { graph.nearby.onCarLeft(associationId) }
    }
}
