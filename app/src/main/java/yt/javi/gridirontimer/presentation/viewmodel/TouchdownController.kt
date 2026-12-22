package yt.javi.gridirontimer.presentation.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Glue between the touchdown/try UI and the durable match history (#85, #86). The official taps TD
 * as the score happens: the game clock and period are captured first (via [EventCapture]), the
 * mode-specific clock policy is applied from that snapshot, and a pending, unassigned touchdown
 * draft is opened. The official then enters the team and jersey and confirms. Points are derived
 * from the event store, so a touchdown is only ever counted once, cancelling adds nothing, and a
 * repeated tap or a process recreation can never duplicate the score or lose the original captured
 * instant. Once a touchdown is confirmed, the same controller exposes the linked try (#86): the
 * outcome is recorded with one tap that captures its own game time and links it to the touchdown.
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
     * The most recent confirmed touchdown whose try is still to be recorded (#86), or null when
     * there is none: once the latest touchdown's try is resolved the TD control returns. This is
     * how the pending try action is exposed after a touchdown is confirmed.
     */
    fun pendingTryTarget(): MatchEvent? {
        val touchdown = history.countedEvents(matchId)
            .filter { it.kind == MatchEventKind.TOUCHDOWN }
            .maxByOrNull { it.sequence }
            ?: return null
        val resolved = history.eventsFor(matchId).any {
            it.kind == MatchEventKind.TRY &&
                it.referenceEventId == touchdown.id &&
                it.status.countsTowardTotals
        }
        return if (resolved) null else touchdown
    }

    /**
     * Records the outcome of the try for the pending touchdown (#86) with one tap: the game clock
     * and period are captured at the instant of the tap, the event is linked to the touchdown by
     * id, carries the touchdown's team and the outcome, and resolves the sequence. The try never
     * restarts the clock and never assigns the touchdown scorer. Idempotent: when a pending try
     * draft for the target is already open — for instance after a process death between capture
     * and resolution — it is completed instead of recording a second result. Returns null when no
     * try is pending. [TryOutcome.NONE] closes the sequence without an attempt.
     */
    fun recordTry(outcome: TryOutcome): MatchEvent? {
        val target = pendingTryTarget() ?: return null
        val team = TimeoutTeam.fromValue(target.values[EVENT_VALUE_TEAM]) ?: return null
        // Crash recovery: complete an already captured draft rather than duplicating the result.
        val draft = history.pendingEvents(matchId).firstOrNull {
            it.kind == MatchEventKind.TRY && it.referenceEventId == target.id
        }
        if (draft != null) {
            if (history.confirmEvent(matchId, draft.id)) revision++
            return resolvedCopy(draft.id) ?: draft
        }
        val snapshot = gameClock.snapshot()
        val reading = TryRules.resolveReading(
            EventCapture.read(gameClock, scheduler, period.value, wallTime()),
            snapshot.state,
            target.period,
        )
        val event = history.recordEvent(
            matchId,
            MatchEventKind.TRY,
            reading,
            values = mapOf(
                EVENT_VALUE_TEAM to team.settingValue,
                EVENT_VALUE_TRY_OUTCOME to outcome.settingValue,
            ),
            referenceEventId = target.id,
        )
        // The outcome was chosen at the tap, so no further input is needed: resolve at once.
        history.confirmEvent(matchId, event.id)
        revision++
        return resolvedCopy(event.id) ?: event
    }

    /**
     * Updates a touchdown's team and jersey (#87), keeping the captured instant, period and
     * sequence. A linked try follows the new team so the scoring sequence stays together; editing
     * only the jersey changes neither team nor score, because points are derived from the event
     * kind. Confirming a pending draft with it is allowed. Returns false for unknown events,
     * non-touchdown ids or voided records.
     */
    fun updateTouchdown(eventId: String, team: TimeoutTeam, jersey: Int): Boolean {
        val event = eventById(eventId)
            ?.takeIf { it.kind == MatchEventKind.TOUCHDOWN && it.status != MatchEventStatus.VOIDED }
            ?: return false
        if (!history.assignTouchdown(matchId, eventId, team, jersey)) return false
        linkedTryIds(eventId).forEach { history.setEventTeam(matchId, it, team) }
        revision++
        return true
    }

    /**
     * Changes a counted try's outcome (#87): correcting +1 to +2 adds exactly one point and +2 to
     * +1 removes one, keeping the captured instant and the link to the touchdown. A corrected try
     * still counts toward totals. Returns false for unknown events or voided records.
     */
    fun updateTryOutcome(eventId: String, outcome: TryOutcome): Boolean {
        val event = eventById(eventId)
            ?.takeIf { it.kind == MatchEventKind.TRY && it.status != MatchEventStatus.VOIDED }
            ?: return false
        val updated = history.correctEvent(
            matchId,
            eventId,
            event.values + (EVENT_VALUE_TRY_OUTCOME to outcome.settingValue),
        )
        if (updated) revision++
        return updated
    }

    /**
     * Voids a touchdown together with its linked try (#87) so both leave the totals at once; both
     * records stay in the history. A voided touchdown no longer reopens its try sequence. Returns
     * false for unknown events or non-touchdown ids.
     */
    fun voidTouchdown(eventId: String): Boolean {
        val event = eventById(eventId)
            ?.takeIf { it.kind == MatchEventKind.TOUCHDOWN }
            ?: return false
        val voided = history.voidEvent(matchId, eventId)
        linkedTryIds(eventId).forEach { history.voidEvent(matchId, it) }
        if (voided) revision++
        return voided
    }

    /**
     * Voids a try only (#87): the touchdown stays in the totals and its sequence reopens, so the
     * outcome can be entered again. Returns false for unknown events, non-try ids or records that
     * are already voided.
     */
    fun voidTry(eventId: String): Boolean {
        val event = eventById(eventId)
            ?.takeIf { it.kind == MatchEventKind.TRY && it.status != MatchEventStatus.VOIDED }
            ?: return false
        val voided = history.voidEvent(matchId, eventId)
        if (voided) revision++
        return voided
    }

    private fun eventById(eventId: String): MatchEvent? =
        history.eventsFor(matchId).firstOrNull { it.id == eventId }

    /** Ids of the tries linked to a touchdown, in capture order (#86, #87). */
    private fun linkedTryIds(touchdownId: String): List<String> =
        history.eventsFor(matchId)
            .filter { it.kind == MatchEventKind.TRY && it.referenceEventId == touchdownId }
            .map { it.id }

    /** The stored, up-to-date copy of an event after a mutation, so callers never see a stale status. */
    private fun resolvedCopy(eventId: String): MatchEvent? =
        history.eventsFor(matchId).firstOrNull { it.id == eventId }
}