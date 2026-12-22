package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Captures the game clock state atomically at the instant of a tap, before any clock is changed or
 * a form is opened. A rendered tick can be stale, so a running clock is read from the scheduler's
 * deadline rather than the last rendered value. Watch-side capture policy; the shared data contract
 * in [MatchEvent] only stores the result.
 */
internal object EventCapture {
    /** The immutable values captured in one operation. */
    internal data class Reading(
        val period: Int,
        val gameClockMs: Long,
        val clockRunning: Boolean,
        val capturedAtMs: Long,
    )

    /**
     * Reads [gameClock] and [scheduler] back to back so the period, exact remaining game time,
     * running state and wall-clock instant all describe the same instant.
     */
    fun read(
        gameClock: TimerViewModel,
        scheduler: CountdownScheduler,
        period: Int,
        capturedAtMs: Long,
    ): Reading {
        val snapshot = gameClock.snapshot()
        val nowMs = scheduler.now()
        val gameClockMs = if (snapshot.state == TimerState.Running) {
            (snapshot.valueMs - nowMs).coerceAtLeast(0L)
        } else {
            snapshot.valueMs
        }
        return Reading(period, gameClockMs, snapshot.state == TimerState.Running, capturedAtMs)
    }
}