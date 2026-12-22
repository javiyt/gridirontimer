package yt.javi.gridirontimer.presentation.sync

import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryJson
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySync

/**
 * Publishes the durable match history whenever it changes (#88). Fire-and-forget by design:
 * publishing never blocks or fails the timer, event entry, restore or match completion paths, the
 * payload is trimmed to stay inside the platform data item limit, and a failed publish is simply
 * skipped — the next change carries the latest state, and the phone reconciles by revision anyway.
 */
internal class MatchHistoryPublisher(
    private val repository: MatchHistoryRepository,
    private val publish: (String) -> Unit,
) {
    /** Starts publishing on every persisted change. Safe to call once per repository. */
    fun start() {
        repository.addChangeListener {
            runCatching {
                val trimmed = MatchHistorySync.syncPayload(repository.snapshot())
                publish(MatchHistoryJson.serialize(trimmed))
            }
        }
    }
}