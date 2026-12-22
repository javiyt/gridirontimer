package yt.javi.gridirontimer.presentation.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Glue between the timeout UI and the durable match history (#84). Starting a timeout captures the
 * game clock and period first (via [EventCapture]), pauses the game clock and opens a pending,
 * unassigned timeout event. The official then charges it to a team; usage counts are derived from the
 * event store, so reassigning, voiding or correcting a timeout moves them exactly once for the half
 * it was originally captured in, even after halftime.
 */
internal class TimeoutController(
    private val history: MatchHistoryRepository,
    private val matchId: String,
    private val mode: MatchMode,
    private val allowancePerHalf: Int,
    private val gameClock: TimerViewModel,
    private val period: MutableStateFlow<Int>,
    private val scheduler: CountdownScheduler,
    private val timeoutClock: TimeoutViewModel,
    private val wallTime: () -> Long = System::currentTimeMillis,
) {
    /** Bumped on every event mutation so Compose recomputes the derived counts. */
    var revision by mutableStateOf(0)
        private set

    /** The half the current period consumes. */
    val currentHalf: Int get() = TimeoutRules.halfFor(period.value, mode)

    /** The per-half allowance saved with this match; later Settings changes do not affect it. */
    val allowance: Int get() = allowancePerHalf.coerceAtLeast(0)

    /** The open (pending, unassigned) timeout event, or null when none is waiting. */
    fun openTimeoutEvent(): MatchEvent? =
        history.pendingEvents(matchId)
            .filter {
                it.kind == MatchEventKind.TIMEOUT &&
                    TimeoutTeam.fromValue(it.values[EVENT_VALUE_TEAM]) == null
            }
            .maxByOrNull { it.sequence }

    /** Usage for [team] in the current half. */
    fun usageFor(team: TimeoutTeam): TimeoutUsage =
        TimeoutCounts.usageFor(team, currentHalf, allowance, history.eventsFor(matchId), mode)

    /** Whole-game total for [team] across every half. */
    fun totalUsed(team: TimeoutTeam): Int =
        TimeoutCounts.totalUsed(team, history.eventsFor(matchId))

    /** Whether [team] still has an unused timeout in the current half. */
    fun hasRemaining(team: TimeoutTeam): Boolean = usageFor(team).remaining > 0

    /**
     * Captures the game clock and period, pauses the game clock, opens a pending timeout event and
     * starts the timeout countdown. The capture happens before any clock changes so a stale rendered
     * tick is never recorded. Returns the recorded event.
     */
    fun startTimeout(durationMs: Long): MatchEvent {
        val reading = EventCapture.read(gameClock, scheduler, period.value, wallTime())
        gameClock.pauseTimer()
        val event = history.recordEvent(matchId, MatchEventKind.TIMEOUT, reading)
        timeoutClock.startTimer(durationMs)
        revision++
        return event
    }

    /**
     * Charges the open timeout to [team] and confirms it, keeping the original captured instant and
     * period. Returns false when there is no open timeout to assign. Charging beyond the allowance is
     * allowed once the official confirms (the UI warns first); remaining is clamped at zero.
     */
    fun assign(team: TimeoutTeam): Boolean {
        val event = openTimeoutEvent() ?: return false
        val assigned = history.assignTimeout(matchId, event.id, team)
        if (assigned) revision++
        return assigned
    }

    /**
     * Moves an already recorded timeout to [team] (#87): a pending, unassigned timeout is confirmed
     * and charged, a confirmed one simply swaps teams. The captured instant, period and sequence
     * never change, so the half it was originally captured in moves exactly once even when the
     * correction happens after halftime. Returns false for unknown events or voided timeouts.
     */
    fun reassign(eventId: String, team: TimeoutTeam): Boolean {
        val event = history.eventsFor(matchId)
            .firstOrNull { it.id == eventId && it.kind == MatchEventKind.TIMEOUT }
            ?: return false
        if (event.status == MatchEventStatus.VOIDED) return false
        val reassigned = history.assignTimeout(matchId, eventId, team)
        if (reassigned) revision++
        return reassigned
    }

    /**
     * Voids a recorded timeout (#87) so it counts for neither team; its record stays in the
     * history. Returns false for unknown events or timeouts that are already voided.
     */
    fun voidRecorded(eventId: String): Boolean {
        val event = history.eventsFor(matchId)
            .firstOrNull { it.id == eventId && it.kind == MatchEventKind.TIMEOUT }
            ?: return false
        if (event.status == MatchEventStatus.VOIDED) return false
        val voided = history.voidEvent(matchId, eventId)
        if (voided) revision++
        return voided
    }

    /** Discards the open unassigned timeout so it counts for neither team. */
    fun discardOpenTimeout() {
        val event = openTimeoutEvent() ?: return
        history.voidEvent(matchId, event.id)
        revision++
    }
}