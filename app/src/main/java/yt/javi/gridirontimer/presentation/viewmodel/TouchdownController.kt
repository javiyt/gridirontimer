package yt.javi.gridirontimer.presentation.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Glue between the touchdown UI and the durable match history (#85). The official taps TD as the
 * score happens: the game clock and period are captured first (via [EventCapture]), the mode-specific
 * clock policy is applied from that snapshot, and a pending, unassigned touchdown draft is opened.
 * The official then enters the team and jersey and confirms. Points are derived from the event
 * store, so a touchdown is only ever counted once, cancelling adds nothing, and a repeated tap or a
 * process recreation can never duplicate the score or lose the original captured instant.
 */
internal class TouchdownController(
    private val history: MatchHistoryRepository,
    private val matchId: String,
    private val mode: MatchMode,
    private val twoMinuteWarningStartMs: Long,
    private val gameClock: TimerViewModel,
    private val period: MutableStateFlow<Int>,
    private val scheduler: CountdownScheduler,
    private val wallTime: () -> Long = System::currentTimeMillis,
) {
    /** Bumped on every event mutation so Compose recomputes the draft and the derived score. */
    var revision by mutableStateOf(0)
        private set

    private val isFlagMode: Boolean get() = mode == MatchMode.FLAG

    /** The open (pending, unassigned) touchdown draft, or null when none is waiting. */
    fun openTouchdown(): MatchEvent? =
        history.pendingEvents(matchId)
            .filter {
                it.kind == MatchEventKind.TOUCHDOWN &&
                    TimeoutTeam.fromValue(it.values[EVENT_VALUE_TEAM]) == null
            }
            .maxByOrNull { it.sequence }

    /**
     * Captures the game clock and period at the instant of the tap, applies the clock policy and
     * opens a pending, unassigned touchdown draft. Idempotent: when a draft is already open the
     * existing event is returned untouched, so a repeated tap neither duplicates the score nor loses
     * the original captured instant. Returns the open draft.
     */
    fun recordTouchdown(): MatchEvent {
        openTouchdown()?.let { return it }
        val reading = EventCapture.read(gameClock, scheduler, period.value, wallTime())
        // Pause immediately for Tackle and for Flag inside the final window of either half. An
        // already paused clock is never restarted; above the Flag threshold the state is kept.
        if (reading.clockRunning &&
            TouchdownRules.shouldPauseClockOnTouchdown(
                isFlagMode,
                reading.gameClockMs,
                twoMinuteWarningStartMs
            )
        ) {
            gameClock.pauseTimer()
        }
        val event = history.recordEvent(matchId, MatchEventKind.TOUCHDOWN, reading)
        revision++
        return event
    }

    /**
     * Confirms the open draft for [team] wearing [jersey], keeping the original captured instant,
     * period and sequence and adding six points once. Jersey 0 is a valid value. Returns false when
     * there is no open draft.
     */
    fun confirm(team: TimeoutTeam, jersey: Int): Boolean {
        val event = openTouchdown() ?: return false
        val confirmed = history.assignTouchdown(matchId, event.id, team, jersey)
        if (confirmed) revision++
        return confirmed
    }

    /** Cancels the open draft so it adds no points; later clock control stays with the official. */
    fun cancel() {
        val event = openTouchdown() ?: return
        history.voidEvent(matchId, event.id)
        revision++
    }

    /** The derived score for [team]: every counted event carrying that team, counted once. */
    fun scoreFor(team: TimeoutTeam): Int =
        TouchdownRules.scoreFor(team, history.countedEvents(matchId))

    /**
     * The most recent confirmed touchdown a try would follow, or null when there is none. This is how
     * the pending try action is exposed once a touchdown is recorded (#85).
     */
    fun pendingTryTarget(): MatchEvent? =
        history.countedEvents(matchId)
            .filter { it.kind == MatchEventKind.TOUCHDOWN }
            .maxByOrNull { it.sequence }
}