package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Reconciliation rules for the watch-to-phone sync (#88). The watch owns the records and publishes
 * whole snapshots; the phone keeps a read-only union. Every rule here is idempotent so retries,
 * out-of-order delivery, corrections and voids converge on the latest state without duplicates:
 *
 * - events are merged by stable id, and an incoming event only replaces a stored one when its
 *   revision is at least as high, so a replayed older update can never resurrect a voided event or
 *   duplicate a correction;
 * - matches are merged by stable id with monotonic fields: [MatchRecord.completed] and
 *   [MatchRecord.periodCount] only ever move forward, so an active-game snapshot delivered after the
 *   archived one cannot roll a match back;
 * - matches and events missing from an incoming snapshot are kept, so a game recorded while the
 *   phone was out of range survives until the watch itself drops it (it never does).
 */
object MatchHistorySync {
    /** Path of the durable data item carrying the match history snapshot. */
    const val DATA_ITEM_PATH = "/gridiron_match_history"

    /** Path of the retained data item carrying the phone's sync acknowledgement (#103). */
    const val ACK_PATH = "/gridiron_sync_ack"

    /**
     * Platform limit headroom for one data item. The payload is trimmed oldest-match-first before
     * publishing so a long history still syncs instead of being rejected by the platform.
     */
    const val MAX_SYNC_PAYLOAD_BYTES = 90_000

    /**
     * Merges [incoming] (fresh from the watch) into [current] (the phone's stored copy). Returns the
     * converged snapshot; a null [current] accepts [incoming] as is.
     */
    fun merge(current: MatchHistorySnapshot?, incoming: MatchHistorySnapshot): MatchHistorySnapshot {
        if (current == null) return incoming
        val eventsById = LinkedHashMap<String, MatchEvent>()
        current.events.forEach { eventsById[it.id] = it }
        incoming.events.forEach { event ->
            val stored = eventsById[event.id]
            if (stored == null || event.revision >= stored.revision) eventsById[event.id] = event
        }
        val matchesById = LinkedHashMap<String, MatchRecord>()
        current.matches.forEach { matchesById[it.id] = it }
        incoming.matches.forEach { match ->
            val stored = matchesById[match.id]
            matchesById[match.id] = if (stored == null) match else stored.convergeWith(match)
        }
        return MatchHistorySnapshot(matchesById.values.toList(), eventsById.values.toList())
    }

    /**
     * Trims the oldest matches (and their events) until the serialized payload fits within
     * [maxBytes], keeping the payload inside the platform's data item limit. A single match that
     * still does not fit is returned unchanged: dropping it would lose the game entirely.
     */
    fun syncPayload(
        snapshot: MatchHistorySnapshot,
        maxBytes: Int = MAX_SYNC_PAYLOAD_BYTES,
    ): MatchHistorySnapshot {
        var trimmed = snapshot
        while (trimmed.matches.size > 1 &&
            MatchHistoryJson.serialize(trimmed).toByteArray(Charsets.UTF_8).size > maxBytes
        ) {
            val oldest = trimmed.matches.minByOrNull { it.startedAtMs } ?: break
            trimmed = trimmed.copy(
                matches = trimmed.matches - oldest,
                events = trimmed.events.filterNot { it.matchId == oldest.id },
            )
        }
        return trimmed
    }

    /** Monotonic fields only: completion and period count move forward, creation facts stay put. */
    private fun MatchRecord.convergeWith(other: MatchRecord): MatchRecord = copy(
        periodCount = maxOf(periodCount, other.periodCount),
        completed = completed || other.completed,
    )
}