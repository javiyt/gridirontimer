package yt.javi.gridirontimer.presentation.viewmodel

/**
 * The team a timeout is charged to. Timeouts are per team per half: both teams receive the same
 * allowance at the start of each half and use it independently, and unused timeouts never carry over
 * (see #84).
 */
internal enum class TimeoutTeam {
    HOME,
    AWAY;

    /** The value stored on a timeout event, e.g. `values["team"] == "home"`. */
    val settingValue: String get() = name.lowercase()

    companion object {
        /** Resolves a stored team value, or null when the timeout is still unassigned. */
        fun fromValue(value: String?): TimeoutTeam? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

/** Key under which a timeout event stores its assigned team. */
internal const val EVENT_VALUE_TEAM = "team"

/**
 * Maps a game period to the half whose timeout allowance it consumes. Tackle combines Q1+Q2 into the
 * first half and Q3+Q4 into the second; flag counts H1 and H2 separately. Each half starts with the
 * full allowance because unused timeouts do not carry over.
 */
internal object TimeoutRules {
    /** 1-based half index for a period under the given mode. */
    fun halfFor(period: Int, mode: MatchMode): Int = when (mode) {
        MatchMode.FLAG -> period.coerceIn(1, 2)
        MatchMode.TACKLE -> if (period <= 2) 1 else 2
    }

    /** Whether [event] is a counted timeout already charged to [team]. */
    fun isTimeoutFor(event: MatchEvent, team: TimeoutTeam): Boolean =
        event.kind == MatchEventKind.TIMEOUT &&
            event.status.countsTowardTotals &&
            TimeoutTeam.fromValue(event.values[EVENT_VALUE_TEAM]) == team
}

/**
 * Timeouts used and remaining for one team in one half. [remaining] never drops below zero, so an
 * officially confirmed over-allowance charge raises [used] above [allowance] without going negative.
 */
internal data class TimeoutUsage(val allowance: Int, val used: Int) {
    val remaining: Int get() = (allowance - used).coerceAtLeast(0)
    val exhausted: Boolean get() = remaining <= 0
}

/**
 * Derives per-team, per-half and whole-game timeout usage from recorded events. Counts are always
 * computed from the event store rather than kept as separate counters, so reassigning, voiding or
 * correcting a timeout moves the counts exactly once for the half it was originally captured in.
 */
internal object TimeoutCounts {
    /** Usage for [team] in [half] given the match [allowance] and its recorded events. */
    fun usageFor(
        team: TimeoutTeam,
        half: Int,
        allowance: Int,
        events: List<MatchEvent>,
        mode: MatchMode,
    ): TimeoutUsage {
        val used = events.count {
            TimeoutRules.isTimeoutFor(it, team) && TimeoutRules.halfFor(it.period, mode) == half
        }
        return TimeoutUsage(allowance.coerceAtLeast(0), used)
    }

    /** Whole-game total for [team] across every half. */
    fun totalUsed(team: TimeoutTeam, events: List<MatchEvent>): Int =
        events.count { TimeoutRules.isTimeoutFor(it, team) }
}