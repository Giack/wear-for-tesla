package dev.giack.teslawear.ble

/** A presence check: scan for [scanTimeoutMs], or skip and try once more after [recheckInMs]. */
data class ProbePlan(val scanTimeoutMs: Long?, val recheckInMs: Long?)

/**
 * Android silently returns no results to an app that starts more than [maxStarts] scans in [windowMs],
 * so the car would look out of range. Tracks this app's scan starts to stay within the limit.
 */
class ScanBudget(
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val maxStarts: Int = 5,
    private val windowMs: Long = 30_000,
) {
    private val starts = ArrayDeque<Long>()

    /**
     * Books a scan of [timeoutMs]: returns how long to wait before starting it, or null (nothing booked)
     * when the wait would leave less than [MIN_SCAN_MS] of scanning. Checking and booking are one step,
     * so callers asking at the same moment cannot overbook.
     */
    @Synchronized
    fun reserve(timeoutMs: Long): Long? {
        val now = nowMs()
        while (starts.isNotEmpty() && now - starts.first() >= windowMs) starts.removeFirst()
        val wait = if (starts.size < maxStarts) 0 else starts.first() + windowMs - now
        if (timeoutMs - wait < MIN_SCAN_MS) return null
        if (starts.size >= maxStarts) starts.removeFirst()
        starts.addLast(now + wait)
        return wait
    }

    /** How long until a scan can be reserved, or 0 if one can start now. Does not reserve a slot. */
    @Synchronized
    fun retryAfterMs(): Long {
        val now = nowMs()
        while (starts.isNotEmpty() && now - starts.first() >= windowMs) starts.removeFirst()
        if (starts.size < maxStarts) return 0
        return (starts.first() + windowMs - now).coerceAtLeast(0)
    }

    /**
     * How to spend [timeoutMs]: one scan of at most [scanCapMs], after waiting for a free slot, or no
     * scan and the moment a later one can start. Waiting that would leave less than [MIN_SCAN_MS] is
     * not a scan.
     */
    @Synchronized
    fun planProbe(timeoutMs: Long, scanCapMs: Long): ProbePlan {
        val wait = retryAfterMs()
        val scanMs = (timeoutMs - wait).coerceAtMost(scanCapMs)
        return if (scanMs < MIN_SCAN_MS) ProbePlan(scanTimeoutMs = null, recheckInMs = wait.takeIf { it > 0 })
        else ProbePlan(scanTimeoutMs = wait + scanMs, recheckInMs = null)
    }

    companion object {
        const val MIN_SCAN_MS = 1_000L

        /** The limit applies to the whole app, so every scanner shares one budget. */
        val shared = ScanBudget()
    }
}
