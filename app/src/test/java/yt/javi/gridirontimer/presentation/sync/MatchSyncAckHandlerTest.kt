package yt.javi.gridirontimer.presentation.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import yt.javi.gridirontimer.presentation.viewmodel.EventCapture
import yt.javi.gridirontimer.presentation.viewmodel.InMemoryMatchHistoryStore
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.MatchSyncAck

/** The watch side of the sync acknowledgement (#103): only acknowledged completed matches reset. */
class MatchSyncAckHandlerTest {

    private fun reading(period: Int = 1) =
        EventCapture.Reading(period, 60_000L, clockRunning = false, capturedAtMs = 0L)

    private fun repository(): Pair<MatchHistoryRepository, InMemoryMatchHistoryStore> {
        val store = InMemoryMatchHistoryStore()
        return MatchHistoryRepository(store) { 5_000L } to store
    }

    @Test
    fun `an acknowledged payload resets exactly those completed matches and their events`() {
        val (repo, store) = repository()
        val done = repo.createMatch(MatchMode.FLAG, 2, 1L)
        val event = repo.recordEvent(done.id, MatchEventKind.TIMEOUT, reading())
        repo.confirmEvent(done.id, event.id)
        repo.completeMatch(done.id)
        val kept = repo.createMatch(MatchMode.FLAG, 2, 2L)
        repo.recordEvent(kept.id, MatchEventKind.TIMEOUT, reading())
        repo.completeMatch(kept.id)

        val removed = MatchSyncAckHandler(repo).onPayload(MatchSyncAck.encode(listOf(done.id)))

        assertEquals(1, removed)
        assertEquals(listOf(kept.id), repo.matches().map { it.id })
        assertEquals(1, repo.eventsFor(kept.id).size)
        assertTrue(store.load().matches.none { it.id == done.id })
    }

    @Test
    fun `an active match is never reset even when its id is acknowledged`() {
        val (repo, _) = repository()
        val active = repo.createMatch(MatchMode.TACKLE, 4, 1L)
        repo.recordEvent(active.id, MatchEventKind.TOUCHDOWN, reading())

        val removed = MatchSyncAckHandler(repo).onPayload(MatchSyncAck.encode(listOf(active.id)))

        assertEquals(0, removed)
        assertEquals(listOf(active.id), repo.matches().map { it.id })
    }

    @Test
    fun `empty or malformed payloads reset nothing`() {
        val (repo, _) = repository()
        val match = repo.createMatch(MatchMode.FLAG, 2, 1L)
        repo.completeMatch(match.id)

        assertEquals(0, MatchSyncAckHandler(repo).onPayload(null))
        assertEquals(0, MatchSyncAckHandler(repo).onPayload(""))
        assertEquals(1, repo.matches().size)
    }
}