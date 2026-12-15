package dev.giack.teslawear.nearby

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.graph
import kotlinx.coroutines.launch

/**
 * Woken by the system's Bluetooth scan when it sees the armed car. Not exported: only the app's own
 * explicit PendingIntent reaches it. The broadcast is kept open for the send, so the process stays up;
 * if the process dies mid-send anyway, the arm is reported as uncertain at the next start, never resent.
 */
class NearbyScanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val error = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0)
        if (error != 0) {
            Diag.w("Nearby scan error $error")
            return
        }
        val results = intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java)
        if (results.isNullOrEmpty()) return
        Diag.i("Nearby: car seen by the system scan")
        val pending = goAsync()
        context.graph.appScope.launch {
            try {
                context.graph.nearby.onCarSeen()
            } finally {
                pending.finish()
            }
        }
    }
}
