package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Persistence boundary for match history. Implementations store the whole snapshot atomically so a
 * process death never leaves a half-written match or event behind.
 */
interface MatchHistoryStore {
    fun load(): MatchHistorySnapshot
    fun save(snapshot: MatchHistorySnapshot)
}

/** Volatile store used by unit tests; keeps the repository logic free of Android dependencies. */
class InMemoryMatchHistoryStore : MatchHistoryStore {
    var snapshot: MatchHistorySnapshot = MatchHistorySnapshot()
        private set

    override fun load(): MatchHistorySnapshot = snapshot

    override fun save(snapshot: MatchHistorySnapshot) {
        this.snapshot = snapshot
    }
}