package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Clock policy and scoring rules for touchdown and try capture (#85, #86). The official taps TD as
 * the score happens: the mode-specific clock policy is applied immediately from the captured
 * snapshot, and points are derived from the event store so a touchdown is only ever counted once
 * and a try only ever resolves once.
 */
internal object TouchdownRules {
    /** Points awarded for a confirmed touchdown. */
    const val TOUCHDOWN_POINTS = 6

    /** Key under which a touchdown (or try) event stores the scorer's jersey number. */
    const val EVENT_VALUE_JERSEY = "jersey"

    /**
     * Whether a touchdown captured with [gameClockMs] remaining should pause the game clock.
     *
     * Tackle always pauses. Flag pauses only inside the final window of either half — when the
     * remaining game clock is at or below [twoMinuteWarningStartMs] — and keeps the current state
     * above that threshold. The same threshold applies to both halves because the game clock counts
     * down within each half; [twoMinuteWarningEndMs] only controls the vibration alert, not this.
     *
     * This only decides whether to pause. An already paused clock is never restarted by the caller.
     */
    fun shouldPauseClockOnTouchdown(
        isFlagMode: Boolean,
        gameClockMs: Long,
        twoMinuteWarningStartMs: Long,
    ): Boolean = when {
        !isFlagMode -> true
        else -> gameClockMs <= twoMinuteWarningStartMs
    }

    /**
     * Points a counted event contributes: six for a touchdown, and for a try the points of its
     * recorded [TryOutcome] — +1, +2, a miss or no attempt (the last two score nothing). A try
     * without a known outcome contributes nothing rather than guessing.
     */
    fun pointsFor(event: MatchEvent): Int = when (event.kind) {
        MatchEventKind.TOUCHDOWN -> TOUCHDOWN_POINTS
        MatchEventKind.TRY -> TryOutcome.fromValue(event.values[EVENT_VALUE_TRY_OUTCOME])?.points ?: 0
        MatchEventKind.TIMEOUT -> 0
    }

    /** The jersey number stored on an event, or null when it was never set. */
    fun jerseyFromValue(value: String?): Int? = value?.toIntOrNull()

    /**
     * The score for [team] derived from the event store: the points of every counted (confirmed or
     * corrected) event that carries that team, counted exactly once. Derived rather than stored, so
     * correcting or voiding an event moves the score once and a touchdown never scores twice.
     */
    fun scoreFor(team: TimeoutTeam, events: List<MatchEvent>): Int =
        events
            .filter {
                it.status.countsTowardTotals &&
                    TimeoutTeam.fromValue(it.values[EVENT_VALUE_TEAM]) == team
            }
            .sumOf { pointsFor(it) }
}