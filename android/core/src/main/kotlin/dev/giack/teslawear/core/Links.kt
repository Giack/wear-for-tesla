package dev.giack.teslawear.core

import dev.giack.teslawear.core.fleet.VehicleApi
import dev.giack.teslawear.protocol.CommandResult
import dev.giack.teslawear.protocol.CommandRunner
import dev.giack.teslawear.protocol.VehicleCommand

/** Direct Bluetooth path to the car. */
interface BleLink {
    suspend fun isReachable(timeoutMs: Long): Boolean

    /**
     * One check for the nearby command. The default cannot tell "not checked" from "away"; a link that
     * can (a skipped scan) overrides it. Not a scan loop, and it does not wake the car.
     */
    suspend fun presence(timeoutMs: Long): RangeReading =
        RangeReading(if (isReachable(timeoutMs)) BleRange.HERE else BleRange.AWAY)

    /**
     * Wakes infotainment over VCSEC (`RKE_ACTION_WAKE_VEHICLE`) when the watch is connected
     * or in range. False when Bluetooth cannot reach the car, so the caller uses Fleet `wake_up`.
     * Links that do not implement it never pretend the car was woken.
     */
    suspend fun wakeIfNear(): Boolean = false

    val commands: CommandRunner

    /**
     * Sends a VCSEC command straight over Bluetooth for the nearby command: no wake, no cloud.
     * Links that cannot do this fail, so a fake never pretends a command was sent.
     */
    suspend fun sendLocal(cmd: VehicleCommand): CommandResult = CommandResult.Failed("local send not supported")

    /** Status readable without waking the car; null if nothing could be read. */
    suspend fun readStatus(): Snapshot?
    /**
     * Like [readStatus] but without scanning: connects straight to the car seen last time (scans
     * return nothing in the background). Null if no car is known or it is out of range.
     */
    suspend fun readKnownCarStatus(): Snapshot? = null
}

/** Fleet API path to the car. */
interface CloudLink {
    val commands: CommandRunner
    val api: VehicleApi
    val vin: String
}

interface SnapshotRepository {
    suspend fun load(): Snapshot?
    suspend fun save(s: Snapshot)
}
