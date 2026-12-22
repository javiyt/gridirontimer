package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Estimates remaining runtime from observed battery consumption. (time, level) samples are
 * recorded as battery broadcasts arrive; the drain rate is the slope between the oldest
 * sample still inside the retention window and the newest. Pure and unit-testable.
 */
class BatteryEstimator(
    private val minWindowMs: Long = MIN_WINDOW_MS,
    private val maxAgeMs: Long = MAX_AGE_MS
) {
    private class Sample(val timeMs: Long, val level: Int)

    private val samples = ArrayDeque<Sample>()

    /**
     * Records a (time, level) sample. Repeats of the current level are ignored so a battery
     * that sits flat does not push older samples out of the window; the slope then spans the
     * whole flat period, which is exactly the observed consumption.
     */
    fun record(timeMs: Long, level: Int) {
        if (level < 0) return
        if (samples.lastOrNull()?.level == level) return
        samples.addLast(Sample(timeMs, level))
        val cutoff = timeMs - maxAgeMs
        while (samples.firstOrNull() != null && samples.first().timeMs < cutoff) {
            samples.removeFirst()
        }
    }

    /** Observed drain in percent per hour, or null when there is not enough data yet. */
    fun drainPercentPerHour(): Double? {
        val oldest = samples.firstOrNull() ?: return null
        val newest = samples.lastOrNull() ?: return null
        val elapsedMs = newest.timeMs - oldest.timeMs
        if (elapsedMs < minWindowMs) return null
        val drain = (oldest.level - newest.level) * (3_600_000.0 / elapsedMs)
        return if (drain > 0.0 && drain.isFinite()) drain else null
    }

    /** Estimated whole minutes left at [level], or null when the drain rate is unknown. */
    fun estimateRemainingMinutes(level: Int): Int? {
        val drain = drainPercentPerHour() ?: return null
        return BatteryRules.estimateRemainingMinutes(level, drain)
    }

    /** Drops every recorded sample. */
    fun reset() {
        samples.clear()
    }

    companion object {
        /** Minimum span between samples required before an estimate is produced. */
        const val MIN_WINDOW_MS = 5 * 60_000L

        /** Samples older than this are discarded so the rate tracks recent consumption. */
        const val MAX_AGE_MS = 6 * 3_600_000L
    }
}