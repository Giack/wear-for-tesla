package dev.giack.teslawear.nearby

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.giack.teslawear.graph

/** "Cancel" on the armed notification (and a tap on it). Not exported: only the app's own PendingIntent reaches it. */
class NearbyCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.graph.nearby.cancel()
    }
}
