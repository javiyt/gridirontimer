package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Durable, process-independent record of matches and the events captured during them. Kept separate
 * from the active clock preferences so history survives ending a match, process death, halftime,
 * natural completion and the companion never syncing. All mutations persist immediately on the user
 * action; the clock is never written per tick.
 */
internal class MatchHistoryRepository(
    private val store: MatchHistoryStore,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {

    companion object {
        /**
         * Generous day cap (#103): a full jornada of completed matches plus a little headroom. The
         * cap only ever evicts completed matches, oldest first, on the next write; the active or
         * unfinished match is never evicted mid-game.
         */
        const val MAX_COMPLETED_MATCHES = 12
    }

    /** The oldest completed matches removed to stay within the day cap (#103), surfaced to the UI. */
    data class HistoryEviction(val evictedAtMs: Long, val evictedMatchIds: List<String>)

    private var evictionNotice: HistoryEviction? = null

    /** Set when the cap evicted completed matches; null while nothing was evicted. */
    val eviction: HistoryEviction? get() = evictionNotice

    private val matches = mutableListOf<MatchRecord>()
    private val events = mutableListOf<MatchEvent>()
    private val sequenceCounters = mutableMapOf<String, Int>()

    /**
     * Notified after every persisted mutation so the watch-side sync publisher (#88) can publish a
     * fresh snapshot. Listeners never block or break a mutation: a failing listener is skipped.
     */
    private val changeListeners = mutableListOf<() -> Unit>()

    fun addChangeListener(listener: () -> Unit) {
        changeListeners += listener
    }

    /** The full durable history as one snapshot, in publication order for sync. */
    fun snapshot(): MatchHistorySnapshot = MatchHistorySnapshot(matches.toList(), events.toList())

    init {
        val snapshot = store.load()
        matches.addAll(snapshot.matches)
        events.addAll(snapshot.events)
        // Resume sequence numbering from the highest stored sequence per match so restored events
        // are never re-numbered or duplicated.
        events.groupBy { it.matchId }.forEach { (matchId, matchEvents) ->
            sequenceCounters[matchId] = matchEvents.maxOfOrNull { it.sequence } ?: 0
        }
    }

    fun match(id: String): MatchRecord? = matches.firstOrNull { it.id == id }

    fun matches(): List<MatchRecord> = matches.toList()

    /** Archived games remain readable locally even if they have never synced. */
    fun archivedMatches(): List<MatchRecord> =
        matches.filter { it.completed }.sortedByDescending { it.startedAtMs }

    /** Creates a durable record for a new match. A new match starts with empty totals. */
    fun createMatch(
        mode: MatchMode,
        periodCount: Int,
        startedAtMs: Long,
        timeoutsPerHalf: Int = DEFAULT_TIMEOUTS_PER_HALF,
    ): MatchRecord {
        val record = MatchRecord(
            id = newMatchRecordId(),
            mode = mode,
            startedAtMs = startedAtMs,
            periodCount = periodCount,
            timeoutsPerHalf = timeoutsPerHalf.coerceAtLeast(0),
        )
        matches.add(record)
        sequenceCounters[record.id] = 0
        persist()
        return record
    }

    /**
     * Records [kind] as a [MatchEventStatus.PENDING] event, capturing [reading] (period, exact
     * remaining game time, running state and wall-clock instant) at the moment of the tap. The
     * official can confirm seconds later without the captured instant or period changing.
     */
    fun recordEvent(
        matchId: String,
        kind: MatchEventKind,
        reading: EventCapture.Reading,
        values: Map<String, String> = emptyMap(),
        referenceEventId: String? = null,
    ): MatchEvent {
        val sequence = (sequenceCounters[matchId] ?: 0) + 1
        sequenceCounters[matchId] = sequence
        val event = MatchEvent(
            id = newMatchEventId(),
            matchId = matchId,
            sequence = sequence,
            kind = kind,
            period = reading.period,
            gameClockMs = reading.gameClockMs,
            clockRunning = reading.clockRunning,
            capturedAtMs = reading.capturedAtMs,
            status = MatchEventStatus.PENDING,
            revision = 0,
            values = values,
            referenceEventId = referenceEventId,
        )
        events.add(event)
        persist()
        return event
    }

    /** Events for a match in capture order. Two events at the same clock time stay distinct and ordered. */
    fun eventsFor(matchId: String): List<MatchEvent> =
        events.filter { it.matchId == matchId }.sortedBy { it.sequence }

    fun pendingEvents(matchId: String): List<MatchEvent> =
        eventsFor(matchId).filter { it.status == MatchEventStatus.PENDING }

    /** Confirmed and corrected events: the non-voided, non-pending basis for derived totals. */
    fun countedEvents(matchId: String): List<MatchEvent> =
        eventsFor(matchId).filter { it.status.countsTowardTotals }

    /** Count of confirmed, non-voided events of [kind]. Pending and voided events contribute zero. */
    fun totalOf(matchId: String, kind: MatchEventKind): Int =
        countedEvents(matchId).count { it.kind == kind }

    /** Confirms a pending event, preserving the original captured instant and period. */
    fun confirmEvent(matchId: String, eventId: String): Boolean =
        mutate(matchId, eventId) {
            it.copy(status = MatchEventStatus.CONFIRMED, revision = it.revision + 1)
        }

    /** Corrects a confirmed event's values while keeping its original timestamp, period and sequence. */
    fun correctEvent(matchId: String, eventId: String, values: Map<String, String>): Boolean =
        mutate(matchId, eventId) {
            it.copy(status = MatchEventStatus.CORRECTED, revision = it.revision + 1, values = values)
        }

    /** Voids an event so it stops counting toward totals, without removing its record. */
    fun voidEvent(matchId: String, eventId: String): Boolean =
        mutate(matchId, eventId) {
            it.copy(status = MatchEventStatus.VOIDED, revision = it.revision + 1)
        }

    /**
     * Charges a timeout to [team] and confirms it, keeping the original captured instant, period and
     * sequence. Reassigning simply replaces the stored team, so used/remaining counts move once for
     * the original half even when the change happens after halftime (see #84).
     */
    fun assignTimeout(matchId: String, eventId: String, team: TimeoutTeam): Boolean =
        mutate(matchId, eventId) {
            it.copy(
                status = MatchEventStatus.CONFIRMED,
                revision = it.revision + 1,
                values = it.values + (EVENT_VALUE_TEAM to team.settingValue),
            )
        }

    /**
     * Sets the team of any recorded event, keeping its other values, status and captured instant
     * (#87). Used to move a linked try with its touchdown; reassigning replaces the stored team so
     * the derived counts move exactly once.
     */
    fun setEventTeam(matchId: String, eventId: String, team: TimeoutTeam): Boolean =
        mutate(matchId, eventId) {
            it.copy(
                revision = it.revision + 1,
                values = it.values + (EVENT_VALUE_TEAM to team.settingValue),
            )
        }

    /**
     * Confirms a touchdown draft for [team] wearing [jersey], keeping the original captured instant,
     * period and sequence. The jersey is stored as a string and 0 is a valid value (#85). Scoring is
     * derived from the confirmed event, so the six points are added exactly once.
     */
    fun assignTouchdown(matchId: String, eventId: String, team: TimeoutTeam, jersey: Int): Boolean =
        mutate(matchId, eventId) {
            it.copy(
                status = MatchEventStatus.CONFIRMED,
                revision = it.revision + 1,
                values = it.values +
                    (EVENT_VALUE_TEAM to team.settingValue) +
                    (TouchdownRules.EVENT_VALUE_JERSEY to jersey.toString()),
            )
        }

    /** Marks a match complete. Its history is retained; only active clock settings are cleared elsewhere. */
    fun completeMatch(matchId: String) {
        val index = matches.indexOfFirst { it.id == matchId }
        if (index < 0) return
        matches[index] = matches[index].copy(completed = true)
        persist()
    }

    /**
     * Resets the matches the phone acknowledged after merging them (#103). Only completed matches
     * are removed: an id that still marks an active or unfinished game is kept, and completed
     * matches missing from [ids] (never synced) stay on the watch. Returns how many were removed.
     */
    fun removeSyncedMatches(ids: List<String>): Int {
        val removable = matches
            .filter { it.completed && ids.contains(it.id) }
            .mapTo(mutableSetOf()) { it.id }
        if (removable.isEmpty()) return 0
        matches.removeAll { it.id in removable }
        events.removeAll { it.matchId in removable }
        removable.forEach { sequenceCounters.remove(it) }
        persist()
        return removable.size
    }

    /**
     * Manual "reset match history" (#103): clears every stored match and event. Refused while a
     * match is active or unfinished so a jornada in progress can never be wiped by accident; the
     * UI only offers the action when no match is running and confirms before calling this.
     */
    fun resetHistory(): Boolean {
        if (matches.any { !it.completed }) return false
        matches.clear()
        events.clear()
        sequenceCounters.clear()
        evictionNotice = null
        persist()
        return true
    }

    /**
     * Enforces the day cap before every persist (#103): history saved before the cap existed loads
     * intact and is trimmed on the next write. The oldest completed matches are evicted first, with
     * their events, and the eviction is recorded so the watch can inform the official. The active
     * or unfinished match is never touched.
     */
    private fun enforceCap() {
        val completed = matches.filter { it.completed }.sortedBy { it.startedAtMs }
        val excess = completed.size - MAX_COMPLETED_MATCHES
        if (excess <= 0) return
        val evictedIds = completed.take(excess).mapTo(mutableSetOf()) { it.id }
        matches.removeAll { it.id in evictedIds }
        events.removeAll { it.matchId in evictedIds }
        evictedIds.forEach { sequenceCounters.remove(it) }
        evictionNotice = HistoryEviction(nowMs(), evictedIds.toList())
    }

    private fun mutate(
        matchId: String,
        eventId: String,
        transform: (MatchEvent) -> MatchEvent,
    ): Boolean {
        val index = events.indexOfFirst { it.id == eventId && it.matchId == matchId }
        if (index < 0) return false
        events[index] = transform(events[index])
        persist()
        return true
    }

    private fun persist() {
        enforceCap()
        store.save(MatchHistorySnapshot(matches.toList(), events.toList()))
        // Sync observers run last and never affect the mutation that already persisted (#88).
        changeListeners.toList().forEach { listener -> runCatching { listener() } }
    }
}