package dev.giack.teslawear.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChargeInfoTest {
    private val now = 1_792_238_400_000L
    private fun snap(charging: Boolean? = null, limit: Int? = null, doneAt: Long? = null, asleep: Boolean? = null) =
        Snapshot(charging = charging, chargeLimitPct = limit, chargeDoneAtMs = doneAt, asleep = asleep, updatedAtMs = now, channel = Channel.BLE)

    @Test fun chargingShowsTheLimitAndAFinishStillAhead() =
        assertEquals(ChargeInfo(80, true, now + 60_000), snap(true, 80, now + 60_000).chargeInfo(now))

    @Test fun aFinishAlreadyPastIsDropped() =
        assertEquals(ChargeInfo(80, true, null), snap(true, 80, now - 1).chargeInfo(now))

    @Test fun notChargingKeepsOnlyTheLimit() =
        assertEquals(ChargeInfo(80, false, null), snap(false, 80, now + 60_000).chargeInfo(now))

    @Test fun anAsleepCarIsNotCharging() =
        assertEquals(ChargeInfo(80, false, null), snap(true, 80, now + 60_000, asleep = true).chargeInfo(now))

    @Test fun nothingKnownIsNull() = assertNull(snap(false).chargeInfo(now))

    @Test fun minutesBecomeAnAbsoluteFinish() {
        assertEquals(now + 90 * 60_000L, chargeDoneAt(90, now))
        assertNull(chargeDoneAt(0, now))
        assertNull(chargeDoneAt(null, now))
    }

    @Test fun mergeKeepsTheEstimateWhileChargingAndDropsItWhenChargingStops() {
        val older = snap(true, 80, now + 60_000)
        assertEquals(now + 60_000, older.mergedWith(snap(charging = true)).chargeDoneAtMs)
        assertEquals(now + 60_000, older.mergedWith(snap()).chargeDoneAtMs)
        assertNull(older.mergedWith(snap(charging = false)).chargeDoneAtMs)
        assertEquals(80, older.mergedWith(snap(charging = false)).chargeLimitPct)
        assertEquals(90, older.mergedWith(snap(limit = 90)).chargeLimitPct)
    }

    @Test fun mergeKeepsTheChargingCurrentUntilANewerOneArrives() {
        val older = snap().copy(chargingAmps = 16, chargingAmpsMax = 32)
        assertEquals(16, older.mergedWith(snap()).chargingAmps)
        assertEquals(32, older.mergedWith(snap()).chargingAmpsMax)
        assertEquals(10, older.mergedWith(snap().copy(chargingAmps = 10)).chargingAmps)
        assertEquals(48, older.mergedWith(snap().copy(chargingAmpsMax = 48)).chargingAmpsMax)
    }
}
