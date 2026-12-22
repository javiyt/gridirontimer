package yt.javi.gridirontimer.presentation.sync

import yt.javi.gridirontimer.presentation.viewmodel.MatchSyncAck
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository

/**
 * Resets the matches the phone acknowledged after merging them (#103). The payload carries the ids
 * the phone applied; only completed matches are removed, so games recorded while the ack was in
 * flight — or still-active ones — survive. A malformed or empty payload resets nothing.
 */
internal class MatchSyncAckHandler(private val repository: MatchHistoryRepository) {

    /** Applies one acknowledgement payload. Returns how many matches were reset. */
    fun onPayload(payload: String?): Int {
        val ids = MatchSyncAck.decode(payload)
        if (ids.isEmpty()) return 0
        return repository.removeSyncedMatches(ids)
    }
}