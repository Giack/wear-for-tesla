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
data class Armed(val code: String, val deadlineMs: Long)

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
        store.save(Armed(code, nowMs + windowMs))
        return true
    }

    fun cancel() = store.save(null)

    /** The car was seen. Clears the arm before returning, so the caller sends at most once. */
    fun onDetected(nowMs: Long): Detection {
        val current = store.load() ?: return Detection.Idle
        store.save(null)
        return if (nowMs > current.deadlineMs) Detection.Expired(current.code) else Detection.Fire(current.code)
    }

    /** Clears an arm whose window has closed; true if it did. */
    fun expireIfDue(nowMs: Long): Boolean {
        val current = store.load() ?: return false
        if (nowMs <= current.deadlineMs) return false
        store.save(null)
        return true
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
