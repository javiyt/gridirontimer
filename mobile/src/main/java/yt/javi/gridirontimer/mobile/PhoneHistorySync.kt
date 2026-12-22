package yt.javi.gridirontimer.mobile

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryJson
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySnapshot
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryStore
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySync
import yt.javi.gridirontimer.presentation.viewmodel.MatchSyncAck

/** What the phone screen shows: the stored copy, when it last synced, and whether sync is failing. */
internal data class PhoneHistoryState(
    val snapshot: MatchHistorySnapshot = MatchHistorySnapshot(),
    val lastSyncMs: Long? = null,
    val syncFailed: Boolean = false,
)

/**
 * Receives watch snapshots and folds them into the phone's read-only copy (#88). Every payload is
 * reconciled through [MatchHistorySync.merge], so retries, out-of-order delivery, corrections and
 * voids converge on the latest state without duplicates, and a corrupt or missing payload never
 * deletes the local history. Sync is fully asynchronous: nothing here is ever awaited by the watch
 * side, and [retry] simply re-attaches — the platform redelivers the current durable item.
 */
internal class PhoneHistorySync(
    private val store: MatchHistoryStore,
    private val meta: SyncMetaStore,
    private val bridge: HistoryDataBridge,
    private val ack: SyncAckBridge,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(PhoneHistoryState(store.load(), meta.lastSyncMs()))
    val state: StateFlow<PhoneHistoryState> = _state.asStateFlow()

    /** Subscribes to the watch. Attaching delivers the current durable snapshot when one exists. */
    fun start() {
        bridge.attach(::onPayload)
    }

    /** User-facing retry path: re-attach so the platform redelivers the latest durable snapshot. */
    fun retry() {
        bridge.attach(::onPayload)
    }

    internal fun onPayload(payload: String?) {
        // A removed or empty item is not a failure: keep the local copy untouched.
        if (payload == null) return
        val incoming = MatchHistoryJson.parse(payload)
        if (incoming == null) {
            _state.update { it.copy(syncFailed = true) }
            return
        }
        val merged = MatchHistorySync.merge(store.load(), incoming)
        store.save(merged)
        val syncedAt = now()
        meta.recordSync(syncedAt)
        _state.value = PhoneHistoryState(merged, syncedAt)
        // Tell the watch exactly which matches were applied so it can reset them (#103). Sent only
        // after a successful merge: a corrupt payload acks nothing and the watch keeps its copy.
        runCatching { ack.send(MatchSyncAck.encode(incoming.matches.map { it.id })) }
    }
}