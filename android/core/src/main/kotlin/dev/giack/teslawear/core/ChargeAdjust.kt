package dev.giack.teslawear.core

/**
 * Bounds for the charge limit and the charging current the watch will send.
 * Stepping never leaves these bounds. Nothing here talks to the car: a command is sent only after
 * the user confirms.
 */
object ChargeAdjust {
    const val MIN_PERCENT = 50
    const val MAX_PERCENT = 100
    const val PERCENT_STEP = 5

    /** Draft when the car has not reported a limit. Not sent until the user steps and confirms. */
    const val DEFAULT_PERCENT = 80

    const val MIN_AMPS = 5

    /** Highest AC current offered when the car reports no maximum of its own. */
    const val ABSOLUTE_MAX_AMPS = 48
    const val AMPS_STEP = 1

    /** Draft when the car has not reported a current. The safe floor, not a guess at the car's setting. */
    const val DEFAULT_AMPS = MIN_AMPS

    fun clampPercent(percent: Int): Int = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)

    /** [deltaSteps] is how many [PERCENT_STEP] taps, negative to lower. An out-of-range [current] is pulled in first. */
    fun stepPercent(current: Int, deltaSteps: Int): Int =
        clampPercent(clampPercent(current) + deltaSteps * PERCENT_STEP)

    /**
     * Highest amps offered for this car. A reported maximum outside [MIN_AMPS]..[ABSOLUTE_MAX_AMPS]
     * is pulled back into that range. No report means [ABSOLUTE_MAX_AMPS].
     */
    fun maxAmps(reportedMax: Int?): Int =
        reportedMax?.coerceIn(MIN_AMPS, ABSOLUTE_MAX_AMPS) ?: ABSOLUTE_MAX_AMPS

    fun clampAmps(amps: Int, reportedMax: Int?): Int = amps.coerceIn(MIN_AMPS, maxAmps(reportedMax))

    /** [deltaSteps] is how many 1 A taps. An out-of-range [current] is pulled in before the step. */
    fun stepAmps(current: Int, deltaSteps: Int, reportedMax: Int?): Int =
        clampAmps(clampAmps(current, reportedMax) + deltaSteps * AMPS_STEP, reportedMax)
}
