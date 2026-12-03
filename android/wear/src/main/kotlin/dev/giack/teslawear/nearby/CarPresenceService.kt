package dev.giack.teslawear.nearby

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import kotlinx.coroutines.launch

/**
 * Bound by the system when the watched car comes into Bluetooth range, which keeps the process up for
 * the send. It never starts watching by itself: only an arm does.
 */
class CarPresenceService : CompanionDeviceService() {
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (Build.VERSION.SDK_INT >= 36 && event.event == DevicePresenceEvent.EVENT_BLE_APPEARED) appeared(event.associationId)
    }

    @Deprecated("Replaced by onDevicePresenceEvent on API 36")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < 36) appeared(associationInfo.id)
    }

    /** Only the current car's association counts; an older one is ignored by the controller. */
    private fun appeared(associationId: Int) {
        Diag.i("Nearby: device in range")
        // App scope: the send must not be cut short if the system unbinds this service meanwhile.
        graph.appScope.launch { graph.nearby.onCarAppeared(associationId) }
    }
}
