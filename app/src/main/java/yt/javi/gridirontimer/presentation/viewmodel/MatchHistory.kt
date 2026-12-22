package yt.javi.gridirontimer.presentation.viewmodel

import java.util.UUID

/** Whether a match is flag or tackle football; drives the period structure. */
internal enum class MatchMode {
    FLAG,
    TACKLE;

    companion object {
        /** Flag football plays two halves, tackle plays four quarters. */
        fun fromFlag(flag: Boolean): MatchMode = if (flag) FLAG else TACKLE
    }
}

/**
 * Default timeouts allowed per team per half. Saved with each match so later Settings changes only
 * affect new games (see #84); kept here so the record default and the Settings default agree.
 */
internal const val DEFAULT_TIMEOUTS_PER_HALF = 2

/**
 * The kind of a recorded match event. The set is intentionally small here; later tickets attach
 * the watch UI and mode-specific clock handling to [TIMEOUT], [TOUCHDOWN] and [TRY].
 */
internal enum class MatchEventKind {
    TIMEOUT,
    TOUCHDOWN,
    TRY,
}

/**
 * Lifecycle of a recorded event. An event is captured [PENDING], then confirmed by the official,
 * possibly [CORRECTED], or [VOIDED]. Only confirmed and corrected events count toward totals.
 */
internal enum class MatchEventStatus {
    PENDING,
    CONFIRMED,
    CORRECTED,
    VOIDED;

    /** Whether this event contributes to derived totals: confirmed and corrected, never voided or pending. */
    val countsTowardTotals: Boolean
        get() = this == CONFIRMED || this == CORRECTED
}

/**
 * A durable record of one match, kept separate from the active clock preferences that
 * `MatchSessions.end()` clears so history survives ending a match, process death and never syncing.
 */
internal data class MatchRecord(
    val id: String,
    val mode: MatchMode,
    val startedAtMs: Long,
    val periodCount: Int,
    val completed: Boolean = false,
    /** Timeouts allowed per team per half, snapshotted when the match started (#84). */
    val timeoutsPerHalf: Int = DEFAULT_TIMEOUTS_PER_HALF,
)

/**
 * One event captured at the instant of a tap. [gameClockMs] is the exact remaining game time in
 * milliseconds at capture, [period] the period it was captured in, and [capturedAtMs] the
 * wall-clock instant. [referenceEventId] lets a try point at the touchdown it follows.
 */
internal data class MatchEvent(
    val id: String,
    val matchId: String,
    val sequence: Int,
    val kind: MatchEventKind,
    val period: Int,
    val gameClockMs: Long,
    val clockRunning: Boolean,
    val capturedAtMs: Long,
    val status: MatchEventStatus = MatchEventStatus.PENDING,
    val revision: Int = 0,
    val values: Map<String, String> = emptyMap(),
    val referenceEventId: String? = null,
)

/** The complete persisted history: every match and every event ever captured. */
internal data class MatchHistorySnapshot(
    val matches: List<MatchRecord> = emptyList(),
    val events: List<MatchEvent> = emptyList(),
)

/** New event ids and per-match sequence numbering live here so captures stay collision-free. */
internal fun newMatchEventId(): String = UUID.randomUUID().toString()

internal fun newMatchRecordId(): String = UUID.randomUUID().toString()

/**
 * Captures the game clock state atomically at the instant of a tap, before any clock is changed or
 * a form is opened. A rendered tick can be stale, so a running clock is read from the scheduler's
 * deadline rather than the last rendered value.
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