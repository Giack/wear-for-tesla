package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.Domain
import dev.giack.teslawear.protocol.VehicleCommand
import kotlin.coroutines.cancellation.CancellationException

/**
 * Commands that may run on their own when the car comes into Bluetooth range: VCSEC only, so nothing
 * in the car has to be woken first. Unlock stays out (it would unlock with no look at the watch at that
 * moment), and so do the driver door (Fleet only for the watch's key) and every infotainment command.
 */
fun VehicleCommand.isNearbySafe(): Boolean = when (this) {
    VehicleCommand.OpenFrunk, VehicleCommand.OpenTrunk, VehicleCommand.CloseTrunk, VehicleCommand.Lock -> domain == Domain.VCSEC
    else -> false
}

/** The allow-list by [stateCode], the form the armed command is stored in. */
object NearbyCommands {
    private val ALLOWED: Map<String, VehicleCommand> =
        listOf(VehicleCommand.OpenFrunk, VehicleCommand.OpenTrunk, VehicleCommand.CloseTrunk, VehicleCommand.Lock)
            .filter { it.isNearbySafe() }
            .associateBy { it.stateCode()!! }

    val CODES: Set<String> = ALLOWED.keys

    /** The command for [code], or null when it is not on the allow-list. */
    fun command(code: String): VehicleCommand? = ALLOWED[code]
}

/**
 * One armed command and the last moment ([deadlineMs], inclusive) it may still run.
 * [failures] counts sends that certainly did not run. [inFlight] is set before a send and cleared
 * when that send's result is known, so a process killed mid-send cannot send again.
 */
data class Armed(
    val code: String,
    val deadlineMs: Long,
    val failures: Int = 0,
    val inFlight: Boolean = false,
) {
    /** Whole minutes left, rounded up (9 min 1 s shows as 10); 0 once the deadline has passed. */
    fun minutesLeft(nowMs: Long): Int =
        if (nowMs >= deadlineMs) 0 else ((deadlineMs - nowMs + 59_999) / 60_000).toInt()
}

/** Where the armed command lives, so a restarted process still knows it (and still knows it fired). */
interface NearbyStore {
    fun load(): Armed?
    /** Must be durable when it returns: the one-shot guarantee relies on it. Null clears it. */
    fun save(armed: Armed?)
}

class MemoryNearbyStore(private var armed: Armed? = null) : NearbyStore {
    override fun load(): Armed? = armed
    override fun save(armed: Armed?) { this.armed = armed }
}

/** What one check for the car found. [BleRange.UNCHECKED] means the check did not run, not that the car is away. */
enum class BleRange { HERE, AWAY, UNCHECKED }

/** [recheckInMs] is when a single follow-up check can run, if the first one could not. */
data class RangeReading(val range: BleRange, val recheckInMs: Long? = null)

/** What a detection of the car means for the armed command. */
sealed interface Detection {
    /** Nothing to send: nothing is armed, or a send is already in progress. */
    data object Idle : Detection
    /** Send [code] now. The arm stays, marked in flight, until [NearbyArm.finish]. */
    data class Fire(val code: String) : Detection
    /** The window closed before the car showed up; the arm is cleared and nothing is sent. */
    data class Expired(val code: String) : Detection
    /** The window closed after a send that certainly did not run. The arm is cleared. */
    data class Failed(val code: String) : Detection
    /**
     * A previous process died during a send. The arm is cleared. The command may have reached the car,
     * so it must not be sent again.
     */
    data class Interrupted(val code: String) : Detection
}

/** How [NearbyArm.finish] left the arm. */
sealed interface AttemptEnd {
    data class Done(val result: SendResult) : AttemptEnd
    /** A certain failure, retries left, and the window still open. */
    data object Retry : AttemptEnd
}

/**
 * The "when nearby" arm: off by default, one command at a time, a fixed window, one shot.
 * The deadline is checked against the clock at detection, so a late expiry job cannot let a stale
 * arm through. A certain failure may be tried again, at most [MAX_RETRIES] times, and only while the
 * window is still open. A result that might have run is never tried again.
 */
class NearbyArm(private val store: NearbyStore) {
    val armed: Armed? get() = store.load()

    /** True while this instance has a send that [finish] has not recorded yet. */
    private var claimed = false

    /** Arms [code] until [nowMs] + [windowMs], replacing any armed command. False if [code] is not allowed. */
    fun arm(code: String, nowMs: Long, windowMs: Long = DEFAULT_WINDOW_MS): Boolean {
        if (NearbyCommands.command(code) == null) return false
        synchronized(store) {
            claimed = false
            store.save(Armed(code, nowMs + windowMs))
        }
        return true
    }

    fun cancel() = synchronized(store) {
        claimed = false
        store.save(null)
    }

    /**
     * The car was seen, or a retry is due. A second call while a send is in flight does nothing, so two
     * reports cannot both send. An in-flight flag left by a dead process is [Detection.Interrupted].
     */
    fun onDetected(nowMs: Long): Detection = synchronized(store) {
        val current = store.load() ?: return Detection.Idle
        if (current.inFlight) {
            if (claimed) return Detection.Idle
            claimed = false
            store.save(null)
            return Detection.Interrupted(current.code)
        }
        if (nowMs > current.deadlineMs) {
            val failed = current.failures > 0
            store.save(null)
            return if (failed) Detection.Failed(current.code) else Detection.Expired(current.code)
        }
        claimed = true
        store.save(current.copy(inFlight = true))
        Detection.Fire(current.code)
    }

    /**
     * Records the result of the send [onDetected] handed out. [SendResult.NOT_SENT] keeps the arm when
     * another try is allowed; anything that might have run clears it.
     */
    fun finish(result: SendResult, nowMs: Long): AttemptEnd = synchronized(store) {
        val current = store.load()
        claimed = false
        if (current == null) return AttemptEnd.Done(result)
        when (result) {
            SendResult.SENT, SendResult.UNCERTAIN -> {
                store.save(null)
                AttemptEnd.Done(result)
            }
            SendResult.NOT_SENT -> {
                val failures = current.failures + 1
                if (failures <= MAX_RETRIES && nowMs <= current.deadlineMs) {
                    store.save(current.copy(failures = failures, inFlight = false))
                    AttemptEnd.Retry
                } else {
                    store.save(null)
                    AttemptEnd.Done(SendResult.NOT_SENT)
                }
            }
        }
    }

    /**
     * An in-flight arm whose send died with the process. Null when nothing was interrupted, or when
     * this instance is the one sending. Clears the arm: the command is not sent again.
     */
    fun recoverInterrupted(): String? = synchronized(store) {
        val current = store.load() ?: return null
        if (!current.inFlight || claimed) return null
        store.save(null)
        current.code
    }

    /** Clears an arm whose window has closed and returns it; null if nothing was due or a send is in flight. */
    fun expireIfDue(nowMs: Long): Armed? = synchronized(store) {
        val current = store.load() ?: return null
        if (current.inFlight || nowMs <= current.deadlineMs) return null
        store.save(null)
        current
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 600_000L
        /** Extra attempts after a send that certainly did not run. The window still applies. */
        const val MAX_RETRIES = 2
        /** A simulated car that has just come into range is sent within this long. The first try is not delayed. */
        const val APPEAR_LATENCY_MS = 10_000L
    }
}

/** How a nearby send ended. */
enum class SendResult {
    SENT,
    /** Certainly not run by the car. Retried at most [NearbyArm.MAX_RETRIES] times, inside the window. */
    NOT_SENT,
    /** May or may not have run. Never retried. */
    UNCERTAIN,
}

sealed interface DispatchOutcome {
    data object Idle : DispatchOutcome
    data class Expired(val code: String) : DispatchOutcome
    data class Sent(val code: String, val result: SendResult) : DispatchOutcome
}

/**
 * Turns a detection into one send, plus at most [NearbyArm.MAX_RETRIES] retries when the send certainly
 * did not run and the window is still open. [pause] runs only between those retries, never before the
 * first try. There is no cloud path and no wake here.
 */
class NearbyDispatch(
    private val send: suspend (code: String) -> SendResult,
    private val clock: (() -> Long)? = null,
    private val pause: suspend () -> Unit = {},
) {
    suspend fun onDetected(arm: NearbyArm, nowMs: Long): DispatchOutcome {
        var now = nowMs
        while (true) {
            when (val detection = arm.onDetected(now)) {
                Detection.Idle -> return DispatchOutcome.Idle
                is Detection.Expired -> return DispatchOutcome.Expired(detection.code)
                is Detection.Failed -> return DispatchOutcome.Sent(detection.code, SendResult.NOT_SENT)
                is Detection.Interrupted -> return DispatchOutcome.Sent(detection.code, SendResult.UNCERTAIN)
                is Detection.Fire -> {
                    val result = sendOnce(detection.code)
                    clock?.invoke()?.let { now = it }
                    when (val end = arm.finish(result, now)) {
                        is AttemptEnd.Done -> return DispatchOutcome.Sent(detection.code, end.result)
                        AttemptEnd.Retry -> {
                            pause()
                            clock?.invoke()?.let { now = it }
                        }
                    }
                }
            }
        }
    }

    private suspend fun sendOnce(code: String): SendResult = try {
        send(code)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // It may have reached the car before failing: report it as uncertain, never retry.
        SendResult.UNCERTAIN
    }
}

/** How the one-time consent to watch for the car went. */
enum class Association { ASSOCIATED, REFUSED, NOT_FOUND }

/** The watch side of the nearby command: consent, presence watching, notifications, expiry job. */
interface NearbyPlatform {
    /** The watch can have the system watch for a device (companion device setup). */
    fun supported(): Boolean
    /** A car address was saved by an earlier Bluetooth contact; nothing is scanned to find one. */
    fun knownCar(): Boolean
    /** Asks for the notification permission if needed; true once granted. */
    suspend fun notificationsAllowed(): Boolean
    /** One check at arming time: here, away, or not checked. Not a scan loop. */
    suspend fun probe(): RangeReading
    /** Makes sure the system may watch for the known car, asking the user once. */
    suspend fun ensureAssociated(): Association
    fun startWatching(): Boolean
    fun stopWatching()
    fun showArmed(armed: Armed)
    /** Armed, and the watch could not tell whether the car was already in range. */
    fun showRangeUnchecked(armed: Armed)
    fun showResult(outcome: DispatchOutcome)
    fun clearArmed()
    fun scheduleExpiry(armed: Armed)
    fun cancelExpiry()
    /** One later check, when [delayMs] has passed. Replaces any check already scheduled. */
    fun scheduleRecheck(delayMs: Long)
    fun cancelRecheck()
    /** The association that appeared is the one for the car the app knows now (not an older one). */
    fun isCurrentCar(associationId: Int): Boolean
    /** Drops the system's consent to watch for any car. */
    fun forgetCar()
}

sealed interface ArmResult {
    data class Armed(val armed: dev.giack.teslawear.core.Armed) : ArmResult
    /** Armed, but the watch could not tell whether the car was already here. The user is told. */
    data class ArmedUnconfirmed(val armed: dev.giack.teslawear.core.Armed) : ArmResult
    /** The car was already in range: the command went out at once. */
    data class Fired(val outcome: DispatchOutcome) : ArmResult
    /** Not on the allow-list. */
    data object Refused : ArmResult
    /** This watch cannot watch for the car. */
    data object Unavailable : ArmResult
    /** No car address saved yet. */
    data object NoCar : ArmResult
    /**
     * No consent to watch for the car yet, and the system could not find it to ask: its chooser scans
     * for the car, so the first arm has to happen next to it.
     */
    data object FirstTimeNearCar : ArmResult
    /** Notifications or the association were refused. */
    data object NeedsPermission : ArmResult
}

/** Arms, fires, expires and cancels the nearby command; every step is one of [platform]'s. */
class NearbyController(
    private val arm: NearbyArm,
    private val dispatch: NearbyDispatch,
    private val platform: NearbyPlatform,
) {
    val armed: Armed? get() = arm.armed

    suspend fun arm(code: String, nowMs: Long): ArmResult {
        if (NearbyCommands.command(code) == null) return ArmResult.Refused
        if (!platform.supported()) return ArmResult.Unavailable
        if (!platform.knownCar()) return ArmResult.NoCar
        if (!platform.notificationsAllowed()) return ArmResult.NeedsPermission
        val seen = platform.probe()
        return when (seen.range) {
            BleRange.HERE -> fireNow(code, nowMs)
            BleRange.AWAY -> armForLater(code, nowMs, recheckInMs = null, unchecked = false)
            BleRange.UNCHECKED -> armForLater(code, nowMs, seen.recheckInMs, unchecked = true)
        }
    }

    /** The car is here. Send before the consent dialog: the car may leave while that dialog is open. */
    private suspend fun fireNow(code: String, nowMs: Long): ArmResult {
        platform.stopWatching()
        platform.cancelExpiry()
        platform.cancelRecheck()
        arm.arm(code, nowMs)
        val outcome = dispatch.onDetected(arm, nowMs)
        if (outcome != DispatchOutcome.Idle) platform.showResult(outcome)
        platform.ensureAssociated()
        return ArmResult.Fired(outcome)
    }

    private suspend fun armForLater(code: String, nowMs: Long, recheckInMs: Long?, unchecked: Boolean): ArmResult {
        when (platform.ensureAssociated()) {
            Association.REFUSED -> return ArmResult.NeedsPermission
            Association.NOT_FOUND -> return ArmResult.FirstTimeNearCar
            Association.ASSOCIATED -> Unit
        }
        if (!arm.arm(code, nowMs)) return ArmResult.Refused
        val armedNow = arm.armed ?: return ArmResult.Refused
        if (!platform.startWatching()) {
            arm.cancel()
            return ArmResult.Unavailable
        }
        if (unchecked) platform.showRangeUnchecked(armedNow) else platform.showArmed(armedNow)
        platform.scheduleExpiry(armedNow)
        if (unchecked && recheckInMs != null && recheckInMs > 0L && nowMs + recheckInMs <= armedNow.deadlineMs) {
            platform.scheduleRecheck(recheckInMs)
        }
        return if (unchecked) ArmResult.ArmedUnconfirmed(armedNow) else ArmResult.Armed(armedNow)
    }

    /**
     * The system saw the device of [associationId]. Watching stops after the send, so the process stays
     * up while it runs. Any association other than the current car's is ignored. A second report finds
     * nothing left to send.
     */
    suspend fun onCarAppeared(associationId: Int, nowMs: Long) {
        if (!platform.isCurrentCar(associationId)) return
        val outcome = dispatch.onDetected(arm, nowMs)
        if (outcome != DispatchOutcome.Idle) platform.showResult(outcome)
        platform.stopWatching()
        if (outcome != DispatchOutcome.Idle) {
            platform.cancelExpiry()
            platform.cancelRecheck()
        }
    }

    /**
     * The car left range. Leaving does not send. The arm stays until the car comes back, the window
     * ends, or the user cancels. A leave after the deadline drops the arm the same way the expiry job does.
     */
    fun onCarLeft(associationId: Int, nowMs: Long) {
        if (!platform.isCurrentCar(associationId)) return
        val current = arm.armed ?: return
        if (nowMs > current.deadlineMs) onExpiryDue(nowMs)
    }

    /**
     * One follow-up check scheduled at arming, when the first check could not run. It does not schedule
     * another. Finding the car sends once; not finding it leaves the system watch in place.
     */
    suspend fun onRecheck(nowMs: Long) {
        val current = arm.armed ?: return
        if (nowMs > current.deadlineMs) {
            onExpiryDue(nowMs)
            return
        }
        when (platform.probe().range) {
            BleRange.HERE -> {
                val outcome = dispatch.onDetected(arm, nowMs)
                if (outcome != DispatchOutcome.Idle) {
                    platform.showResult(outcome)
                    platform.stopWatching()
                    platform.cancelExpiry()
                    platform.cancelRecheck()
                }
            }
            BleRange.AWAY -> platform.cancelRecheck()
            BleRange.UNCHECKED -> Unit
        }
    }

    /**
     * After a process start: a send that died in flight is reported as uncertain and not repeated.
     * A certain failure that still has tries left is continued once, if the car is here now.
     */
    suspend fun recover(nowMs: Long) {
        arm.recoverInterrupted()?.let { code ->
            platform.showResult(DispatchOutcome.Sent(code, SendResult.UNCERTAIN))
            platform.stopWatching()
            platform.cancelExpiry()
            platform.cancelRecheck()
            return
        }
        val pending = arm.armed ?: return
        if (pending.failures == 0 || nowMs > pending.deadlineMs) return
        if (platform.probe().range != BleRange.HERE) return
        val outcome = dispatch.onDetected(arm, nowMs)
        if (outcome != DispatchOutcome.Idle) {
            platform.showResult(outcome)
            platform.stopWatching()
            platform.cancelExpiry()
            platform.cancelRecheck()
        }
    }

    /** The expiry job ran. A job that runs early (or for an arm since replaced) does nothing. */
    fun onExpiryDue(nowMs: Long) {
        arm.recoverInterrupted()?.let { code ->
            platform.stopWatching()
            platform.cancelRecheck()
            platform.showResult(DispatchOutcome.Sent(code, SendResult.UNCERTAIN))
            return
        }
        val expired = arm.expireIfDue(nowMs) ?: return
        platform.stopWatching()
        platform.cancelRecheck()
        val outcome = if (expired.failures > 0) DispatchOutcome.Sent(expired.code, SendResult.NOT_SENT)
            else DispatchOutcome.Expired(expired.code)
        platform.showResult(outcome)
    }

    fun cancel() {
        arm.cancel()
        platform.stopWatching()
        platform.cancelExpiry()
        platform.cancelRecheck()
        platform.clearArmed()
    }

    /** Car removed: disarm, stop watching, then drop the consent. */
    fun forget() {
        cancel()
        platform.forgetCar()
    }
}
