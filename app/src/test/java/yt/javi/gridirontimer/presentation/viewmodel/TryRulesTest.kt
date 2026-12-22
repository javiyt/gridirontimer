package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TryRulesTest {

    private fun reading(period: Int, gameClockMs: Long, clockRunning: Boolean) =
        EventCapture.Reading(period, gameClockMs, clockRunning, 5_000L)

    @Test
    fun `a running clock in the touchdown period keeps its own game time`() {
        // Flag: TD at 07:10 with the clock still running, try tapped at 06:53.
        val resolved = TryRules.resolveReading(
            reading(period = 1, gameClockMs = 413_000L, clockRunning = true),
            TimerState.Running,
            touchdownPeriod = 1,
        )
        assertEquals(1, resolved.period)
        assertEquals(413_000L, resolved.gameClockMs)
        assertTrue(resolved.clockRunning)
        assertEquals(5_000L, resolved.capturedAtMs)
    }

    @Test
    fun `a paused clock in the touchdown period keeps the shared displayed time`() {
        // Tackle: the TD paused the clock; the try shares the displayed time but not the instant.
        val resolved = TryRules.resolveReading(
            reading(period = 1, gameClockMs = 430_000L, clockRunning = false),
            TimerState.Paused,
            touchdownPeriod = 1,
        )
        assertEquals(1, resolved.period)
        assertEquals(430_000L, resolved.gameClockMs)
        assertFalse(resolved.clockRunning)
    }

    @Test
    fun `a finished period clamps the try to the touchdown period at zero`() {
        // The period ended (Finished, e.g. halftime pending) before the official tapped the try.
        val resolved = TryRules.resolveReading(
            reading(period = 1, gameClockMs = 0L, clockRunning = false),
            TimerState.Finished,
            touchdownPeriod = 1,
        )
        assertEquals(1, resolved.period)
        assertEquals(0L, resolved.gameClockMs)
        assertFalse(resolved.clockRunning)
    }

    @Test
    fun `an advanced period never reads the next period preset as the try time`() {
        // The period moved on and the game clock holds the next period's preset while Idle.
        val resolved = TryRules.resolveReading(
            reading(period = 2, gameClockMs = 480_000L, clockRunning = false),
            TimerState.Idle,
            touchdownPeriod = 1,
        )
        assertEquals(1, resolved.period) // the expired period, not the next one
        assertEquals(0L, resolved.gameClockMs) // never the 08:00 preset
        assertFalse(resolved.clockRunning)
    }

    @Test
    fun `an idle clock clamps even within the touchdown period`() {
        val resolved = TryRules.resolveReading(
            reading(period = 2, gameClockMs = 480_000L, clockRunning = false),
            TimerState.Idle,
            touchdownPeriod = 2,
        )
        assertEquals(2, resolved.period)
        assertEquals(0L, resolved.gameClockMs)
    }

    @Test
    fun `a running clock in a different period clamps to the touchdown period at zero`() {
        val resolved = TryRules.resolveReading(
            reading(period = 2, gameClockMs = 470_000L, clockRunning = true),
            TimerState.Running,
            touchdownPeriod = 1,
        )
        assertEquals(1, resolved.period)
        assertEquals(0L, resolved.gameClockMs)
        assertFalse(resolved.clockRunning)
    }
}