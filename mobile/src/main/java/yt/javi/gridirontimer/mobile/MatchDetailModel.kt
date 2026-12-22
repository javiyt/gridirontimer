package yt.javi.gridirontimer.mobile

import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TEAM
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TRY_OUTCOME
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutCounts
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutRules
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TryOutcome

/** Team filter for the timeline. Totals are always computed from the unfiltered event list. */
enum class TimelineTeamFilter {
    ALL, HOME, AWAY;

    val team: TimeoutTeam?
        get() = when (this) {
            ALL -> null
            HOME -> TimeoutTeam.HOME
            AWAY -> TimeoutTeam.AWAY
        }
}

/** Event-kind filter for the timeline. */
enum class TimelineKindFilter {
    ALL, TIMEOUT, TOUCHDOWN, TRY;

    val kind: MatchEventKind?
        get() = when (this) {
            ALL -> null
            TIMEOUT -> MatchEventKind.TIMEOUT
            TOUCHDOWN -> MatchEventKind.TOUCHDOWN
            TRY -> MatchEventKind.TRY
        }
}

/**
 * Pure read-only view model for the phone match detail (#89). Everything is derived from the merged
 * event store — never from stored counters — so pending entries never count, corrections and voids
 * move totals exactly once, and filters never change the overall totals.
 */
object MatchDetailModel {

    /**
     * Capture order. Two events with equal or corrected clock readings stay in capture order, which
     * is what the capture sequence exists for (#83).
     */
    fun ordered(events: List<MatchEvent>): List<MatchEvent> = events.sortedBy { it.sequence }

    /** Periods shown in the timeline, grouped in order. */
    fun periods(mode: MatchMode): IntRange = when (mode) {
        MatchMode.FLAG -> 1..2
        MatchMode.TACKLE -> 1..4
    }

    /** Halves whose timeout allowance is reported; tackle combines Q1+Q2 and Q3+Q4 per half. */
    fun halves(): IntRange = 1..2

    /**
     * The team charged to an event. Timeouts and touchdowns carry their own team; a try inherits the
     * team of the touchdown it is linked to, so a team filter keeps the scoring sequence together.
     */
    fun teamOf(event: MatchEvent, all: List<MatchEvent>): TimeoutTeam? {
        TimeoutTeam.fromValue(event.values[EVENT_VALUE_TEAM])?.let { return it }
        val linked = event.referenceEventId?.let { id -> all.firstOrNull { it.id == id } }
        return linked?.let { TimeoutTeam.fromValue(it.values[EVENT_VALUE_TEAM]) }
    }

    /** The recorded try outcome, or null for events that are not a try or carry no outcome yet. */
    fun outcomeOf(event: MatchEvent): TryOutcome? =
        TryOutcome.fromValue(event.values[EVENT_VALUE_TRY_OUTCOME])

    /** The try linked to a touchdown, or null when the sequence was never recorded or was voided. */
    fun linkedTryOf(event: MatchEvent, events: List<MatchEvent>): MatchEvent? =
        events.firstOrNull { it.referenceEventId == event.id }

    /** Timeline subset for the chosen filters. The input list is the full one, so linked teams resolve. */
    fun filter(
        events: List<MatchEvent>,
        all: List<MatchEvent>,
        team: TimelineTeamFilter,
        kind: TimelineKindFilter,
    ): List<MatchEvent> = events.filter { event ->
        val kindMatches = kind.kind == null || event.kind == kind.kind
        val teamMatches = team.team == null || teamOf(event, all) == team.team
        kindMatches && teamMatches
    }

    /** Timeouts used by [team] in each half, in half order, plus the whole-game total. */
    fun timeoutsByHalf(
        team: TimeoutTeam,
        events: List<MatchEvent>,
        mode: MatchMode,
        allowance: Int,
    ): List<Int> = halves().map { half ->
        TimeoutCounts.usageFor(team, half, allowance, events, mode).used
    }

    /** Events grouped by period, in period order, each group in capture order. */
    fun groupedByPeriod(
        events: List<MatchEvent>,
        mode: MatchMode,
    ): List<Pair<Int, List<MatchEvent>>> =
        periods(mode).map { period ->
            period to ordered(events).filter { it.period == period }
        }.filter { it.second.isNotEmpty() }
}

/**
 * Formats a game clock reading the way the watch does: minutes and seconds, e.g. 430000 ms as
 * 7:10. Kept on the phone side because the watch formatter lives in the watch module.
 */
object GameClockFormat {
    fun format(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return String.format(java.util.Locale.ROOT, "%d:%02d", safe / 60_000L, (safe % 60_000L) / 1_000L)
    }
}