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

/** One armed command and the last moment ([deadlineMs], inclusive) it may still run. */
data class Armed(val code: String, val deadlineMs: Long) {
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

/** What a detection of the car means for the armed command. */
sealed interface Detection {
    /** Nothing armed: do nothing. */
    data object Idle : Detection
    /** Send [code] now; the arm is already cleared. */
    data class Fire(val code: String) : Detection
    /** The window closed before the car showed up; the arm is cleared and nothing is sent. */
    data class Expired(val code: String) : Detection
}

/**
 * The "when nearby" arm: off by default, one command at a time, a fixed window, one shot.
 * The deadline is checked against the clock at detection, so a late expiry job cannot let a stale
 * arm through.
 */
class NearbyArm(private val store: NearbyStore) {
    val armed: Armed? get() = store.load()

    /** Arms [code] until [nowMs] + [windowMs], replacing any armed command. False if [code] is not allowed. */
    fun arm(code: String, nowMs: Long, windowMs: Long = DEFAULT_WINDOW_MS): Boolean {
        if (NearbyCommands.command(code) == null) return false
        synchronized(store) { store.save(Armed(code, nowMs + windowMs)) }
        return true
    }

    fun cancel() = synchronized(store) { store.save(null) }

    /**
     * The car was seen. Clears the arm before returning, so the caller sends at most once even if the
     * system reports the car twice or the process dies during the send.
     */
    fun onDetected(nowMs: Long): Detection = synchronized(store) {
        val current = store.load() ?: return Detection.Idle
        store.save(null)
        if (nowMs > current.deadlineMs) Detection.Expired(current.code) else Detection.Fire(current.code)
    }

    /** Clears an arm whose window has closed and returns it; null if nothing was due. */
    fun expireIfDue(nowMs: Long): Armed? = synchronized(store) {
        val current = store.load() ?: return null
        if (nowMs <= current.deadlineMs) return null
        store.save(null)
        current
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 600_000L
    }
}

/** How a nearby send ended. */
enum class SendResult {
    SENT,
    /** Certainly not run by the car. The shot is spent anyway: no retry. */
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
 * Turns a detection into at most one send. The only way out is [send], a local Bluetooth send:
 * there is no cloud path and no wake here.
 */
class NearbyDispatch(private val send: suspend (code: String) -> SendResult) {
    suspend fun onDetected(arm: NearbyArm, nowMs: Long): DispatchOutcome =
        when (val detection = arm.onDetected(nowMs)) {
            Detection.Idle -> DispatchOutcome.Idle
            is Detection.Expired -> DispatchOutcome.Expired(detection.code)
            is Detection.Fire -> DispatchOutcome.Sent(detection.code, sendOnce(detection.code))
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
    /** The one foreground probe at arming time. */
    suspend fun carInRange(): Boolean
    /** Makes sure the system may watch for the known car, asking the user once. */
    suspend fun ensureAssociated(): Association
    fun startWatching(): Boolean
    fun stopWatching()
    fun showArmed(armed: Armed)
    fun showResult(outcome: DispatchOutcome)
    fun clearArmed()
    fun scheduleExpiry(armed: Armed)
    fun cancelExpiry()
    /** The association that appeared is the one for the car the app knows now (not an older one). */
    fun isCurrentCar(associationId: Int): Boolean
    /** Drops the system's consent to watch for any car. */
    fun forgetCar()
}

sealed interface ArmResult {
    data class Armed(val armed: dev.giack.teslawear.core.Armed) : ArmResult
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
        if (platform.carInRange()) {
            platform.stopWatching()
            platform.cancelExpiry()
            arm.arm(code, nowMs)
            // Send first: the car may leave while the consent dialog below is open.
            val outcome = dispatch.onDetected(arm, nowMs)
            platform.showResult(outcome)
            // Next to the car the system chooser can find it, so this is when the consent is easiest.
            platform.ensureAssociated()
            return ArmResult.Fired(outcome)
        }
        when (platform.ensureAssociated()) {
            Association.REFUSED -> return ArmResult.NeedsPermission
            Association.NOT_FOUND -> return ArmResult.FirstTimeNearCar
            Association.ASSOCIATED -> Unit
        }
        arm.arm(code, nowMs)
        val armed = arm.armed ?: return ArmResult.Refused
        if (!platform.startWatching()) {
            arm.cancel()
            return ArmResult.Unavailable
        }
        platform.showArmed(armed)
        platform.scheduleExpiry(armed)
        return ArmResult.Armed(armed)
    }

    /**
     * The system saw the device of [associationId]. Watching stops after the send, so the process stays
     * up while it runs. Any association other than the current car's is ignored.
     */
    suspend fun onCarAppeared(associationId: Int, nowMs: Long) {
        if (!platform.isCurrentCar(associationId)) return
        val outcome = dispatch.onDetected(arm, nowMs)
        if (outcome != DispatchOutcome.Idle) platform.showResult(outcome)
        platform.stopWatching()
        if (outcome != DispatchOutcome.Idle) platform.cancelExpiry()
    }

    /** The expiry job ran. A job that runs early (or for an arm since replaced) does nothing. */
    fun onExpiryDue(nowMs: Long) {
        val expired = arm.expireIfDue(nowMs) ?: return
        platform.stopWatching()
        platform.showResult(DispatchOutcome.Expired(expired.code))
    }

    fun cancel() {
        arm.cancel()
        platform.stopWatching()
        platform.cancelExpiry()
        platform.clearArmed()
    }

    /** Car removed: disarm, stop watching, then drop the consent. */
    fun forget() {
        cancel()
        platform.forgetCar()
    }
}
