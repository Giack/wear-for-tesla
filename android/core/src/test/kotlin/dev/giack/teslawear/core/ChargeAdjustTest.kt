package dev.giack.teslawear.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ChargeAdjustTest {
    @Test fun chargeLimitClampsTo50And100() {
        assertEquals(50, ChargeAdjust.clampPercent(0))
        assertEquals(50, ChargeAdjust.clampPercent(49))
        assertEquals(50, ChargeAdjust.clampPercent(50))
        assertEquals(80, ChargeAdjust.clampPercent(80))
        assertEquals(100, ChargeAdjust.clampPercent(100))
        assertEquals(100, ChargeAdjust.clampPercent(140))
    }

    @Test fun chargeLimitStepsByFiveAndStaysInsideTheRange() {
        assertEquals(85, ChargeAdjust.stepPercent(80, +1))
        assertEquals(75, ChargeAdjust.stepPercent(80, -1))
        assertEquals(100, ChargeAdjust.stepPercent(96, +1))
        assertEquals(100, ChargeAdjust.stepPercent(100, +3))
        assertEquals(50, ChargeAdjust.stepPercent(50, -4))
        assertEquals(55, ChargeAdjust.stepPercent(20, +1))
        assertEquals(87, ChargeAdjust.stepPercent(82, +1))
        assertEquals(50, ChargeAdjust.stepPercent(48, -20))
    }

    @Test fun chargingCurrentUsesTheCarsMaximumInsideTheSafeRange() {
        assertEquals(32, ChargeAdjust.maxAmps(32))
        assertEquals(5, ChargeAdjust.maxAmps(1))
        assertEquals(48, ChargeAdjust.maxAmps(80))
        assertEquals(48, ChargeAdjust.maxAmps(null))
        assertEquals(5, ChargeAdjust.maxAmps(0))
    }

    @Test fun chargingCurrentStepsByOneAmpAndClamps() {
        assertEquals(17, ChargeAdjust.stepAmps(16, +1, 32))
        assertEquals(15, ChargeAdjust.stepAmps(16, -1, 32))
        assertEquals(32, ChargeAdjust.stepAmps(32, +1, 32))
        assertEquals(5, ChargeAdjust.stepAmps(5, -1, 32))
        assertEquals(6, ChargeAdjust.stepAmps(1, +1, 32))
        assertEquals(48, ChargeAdjust.stepAmps(40, +20, null))
        assertEquals(41, ChargeAdjust.stepAmps(40, +1, 80))
        assertEquals(5, ChargeAdjust.clampAmps(0, 32))
        assertEquals(32, ChargeAdjust.clampAmps(40, 32))
    }
}
