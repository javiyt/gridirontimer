package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Clock policy for the try that follows a touchdown (#86). A try never moves the clock: the TD
 * clock policy already applied at the touchdown, and the try only captures whatever the clock
 * shows at the instant of the outcome tap. The one rule here keeps the sequence attached to the
 * right period when the game moved on before the official tapped the outcome.
 */
internal object TryRules {
    /**
     * Resolves the [reading] captured at the outcome tap against the game clock state and the
     * touchdown's period.
     *
     * While the clock is running or paused in the touchdown's own period the captured reading is
     * kept as is: a Flag try carries its own game time (07:10 then 06:53) and a paused Tackle try
     * shares the displayed time while keeping its own tap instant and sequence.
     *
     * When the period has ended — the clock is finished or idle, or the period has already moved
     * on — the sequence belongs to the expired period at 00:00. A halftime countdown or the next
     * period's preset is never read as the try time.
     */
    fun resolveReading(
        reading: EventCapture.Reading,
        gameState: TimerState,
        touchdownPeriod: Int,
    ): EventCapture.Reading = when {
        gameState == TimerState.Finished ||
            gameState == TimerState.Idle ||
            reading.period != touchdownPeriod ->
            reading.copy(period = touchdownPeriod, gameClockMs = 0L, clockRunning = false)
        else -> reading
    }
}