package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryEstimatorTest {

    @Test
    fun `drain stays null until two distinct samples span the minimum window`() {
        val estimator = BatteryEstimator(minWindowMs = 60_000L)
        assertNull(estimator.drainPercentPerHour()) // no samples yet
        estimator.record(0L, 50)
        assertNull(estimator.drainPercentPerHour()) // a single sample has no slope
        estimator.record(30_000L, 50) // repeated level ignored
        assertNull(estimator.drainPercentPerHour())
        estimator.record(30_000L, 49) // span 30s is under the 60s minimum window
        assertNull(estimator.drainPercentPerHour())
    }

    @Test
    fun `drain computes the slope across the window`() {
        val estimator = BatteryEstimator(minWindowMs = 60_000L)
        estimator.record(0L, 50)
        estimator.record(120_000L, 48) // 2 percent over 2 minutes -> 60 percent per hour
        assertEquals(60.0, estimator.drainPercentPerHour()!!, 0.0001)
    }

    @Test
    fun `repeats of the current level do not reset the observation window`() {
        val estimator = BatteryEstimator(minWindowMs = 60_000L)
        estimator.record(0L, 50)
        estimator.record(60_000L, 50) // ignored
        estimator.record(120_000L, 50) // ignored
        estimator.record(180_000L, 47) // slope spans the whole flat period, 0..180s
        // 3 percent over 3 minutes -> 60 percent per hour
        assertEquals(60.0, estimator.drainPercentPerHour()!!, 0.0001)
    }

    @Test
    fun `estimate uses the observed drain and is null without one`() {
        val estimator = BatteryEstimator(minWindowMs = 60_000L)
        assertNull(estimator.estimateRemainingMinutes(48))
        estimator.record(0L, 50)
        estimator.record(120_000L, 48) // 60 percent per hour
        // 48 percent at 60 percent per hour -> 48 minutes
        assertEquals(48, estimator.estimateRemainingMinutes(48))
    }

    @Test
    fun `samples older than the retention window are dropped`() {
        val estimator = BatteryEstimator(minWindowMs = 60_000L, maxAgeMs = 300_000L)
        estimator.record(0L, 90) // ages out of the 5 minute retention window
        estimator.record(600_000L, 50) // 10 minutes later; the 0L sample is now stale
        // Only the newest sample remains, so there is no slope to report.
        assertNull(estimator.drainPercentPerHour())
    }

    @Test
    fun `reset clears every sample`() {
        val estimator = BatteryEstimator(minWindowMs = 60_000L)
        estimator.record(0L, 50)
        estimator.record(120_000L, 48)
        estimator.reset()
        assertNull(estimator.drainPercentPerHour())
    }
}