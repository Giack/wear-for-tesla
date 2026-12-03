package dev.giack.teslawear.nearby

import dev.giack.teslawear.AppGraph
import dev.giack.teslawear.core.Channel
import dev.giack.teslawear.core.NearbyCommands
import dev.giack.teslawear.core.RouteOutcome
import dev.giack.teslawear.core.SendResult
import dev.giack.teslawear.core.afterOutcome
import dev.giack.teslawear.core.reflects
import dev.giack.teslawear.diag.Diag
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.TransportUnavailableException

/** The nearby send: Bluetooth to the remembered car, then one Bluetooth read to update the stored state. */
class BleNearbyRadio(private val graph: AppGraph, private val nowMs: () -> Long = System::currentTimeMillis) {
    suspend fun send(code: String): SendResult {
        val cmd = NearbyCommands.command(code) ?: return SendResult.NOT_SENT
        val link = graph.provisioned()?.bleLink ?: return SendResult.NOT_SENT
        val result = try {
            link.sendLocal(cmd)
        } catch (e: TransportUnavailableException) {
            // The link failed before the command was signed and sent: it certainly did not run.
            Diag.w("Nearby $code not sent", e)
            return SendResult.NOT_SENT
        }
        Diag.i("Nearby $code → $result")
        return when (result) {
            CommandResult.Ok -> SendResult.SENT.also { runCatching { updateState(cmd) }.onFailure { Diag.w("Nearby read failed", it) } }
            is CommandResult.Failed -> SendResult.NOT_SENT
            CommandResult.Unknown -> SendResult.UNCERTAIN
        }
    }

    /** One Bluetooth read, then the command's expected state on top unless the read already shows it. */
    private suspend fun updateState(cmd: dev.giack.teslawear.protocol.VehicleCommand) {
        val link = graph.provisioned()?.bleLink ?: return
        val read = link.readStatus()
        val stored = graph.snapshots.load()
        val merged = when {
            stored != null && read != null -> stored.mergedWith(read)
            else -> read ?: stored
        } ?: return
        val next = if (read?.reflects(cmd) == true) {
            merged.copy(pendingCommand = null, actedAtMs = null, asleep = false)
        } else {
            merged.afterOutcome(cmd, RouteOutcome.Done(CommandResult.Ok, Channel.BLE), nowMs())
        }
        graph.snapshots.save(next)
    }
}
