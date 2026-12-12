package dev.giack.teslawear.core

/**
 * What the watch can say about charging from the stored snapshot. [limitPct] is the charge limit.
 * [doneAtMs] is set only while the car is charging and the estimate is still ahead of now: a time
 * already past would claim a finish the watch never saw.
 */
data class ChargeInfo(val limitPct: Int?, val charging: Boolean, val doneAtMs: Long?)

fun Snapshot.chargeInfo(nowMs: Long): ChargeInfo? {
    val isCharging = charging == true && asleep != true
    if (chargeLimitPct == null && !isCharging) return null
    val done = chargeDoneAtMs?.takeIf { isCharging && it > nowMs }
    return ChargeInfo(chargeLimitPct, isCharging, done)
}

/** Minutes left as the car reports them, turned into a finish time. Zero or less means no estimate. */
fun chargeDoneAt(minutes: Int?, nowMs: Long): Long? = minutes?.takeIf { it > 0 }?.let { nowMs + it * 60_000L }
