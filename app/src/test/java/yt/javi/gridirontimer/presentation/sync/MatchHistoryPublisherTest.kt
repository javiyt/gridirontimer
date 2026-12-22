package yt.javi.gridirontimer.presentation.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import yt.javi.gridirontimer.presentation.viewmodel.EventCapture
import yt.javi.gridirontimer.presentation.viewmodel.InMemoryMatchHistoryStore
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryJson
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryRepository
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode

class MatchHistoryPublisherTest {

    private fun repository() = MatchHistoryRepository(InMemoryMatchHistoryStore())

    private fun reading(period: Int = 1, clockMs: Long = 60_000L) =
        EventCapture.Reading(period, clockMs, true, 1_700_000_000_000L)

    @Test
    fun `every persisted change publishes the current serialized snapshot`() {
        val repository = repository()
        val payloads = mutableListOf<String>()
        MatchHistoryPublisher(repository) { payloads += it }.start()

        val match = repository.createMatch(MatchMode.FLAG, 2, 1_700_000_000_000L, 2)
        assertEquals(1, payloads.size)
        assertEquals(1, MatchHistoryJson.parse(payloads.single())!!.matches.size)

        repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading())
        assertEquals(2, payloads.size)
        assertEquals(1, MatchHistoryJson.parse(payloads.last())!!.events.size)

        repository.completeMatch(match.id)
        assertEquals(3, payloads.size)
        assertTrue(MatchHistoryJson.parse(payloads.last())!!.matches.single().completed)
    }

    @Test
    fun `a failing publish is skipped and never breaks the history mutation`() {
        val repository = repository()
        MatchHistoryPublisher(repository) { throw IllegalStateException("phone unreachable") }.start()

        // Must not throw: sync failure cannot interrupt timing or delete local history.
        val match = repository.createMatch(MatchMode.TACKLE, 4, 1L, 2)
        repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())

        assertEquals(1, repository.matches().size)
        assertEquals(1, repository.eventsFor(match.id).size)
    }

    @Test
    fun `only the latest state is published, so retried deliveries converge`() {
        val repository = repository()
        val payloads = mutableListOf<String>()
        MatchHistoryPublisher(repository) { payloads += it }.start()

        val match = repository.createMatch(MatchMode.FLAG, 2, 1L, 2)
        val event = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())
        repository.confirmEvent(match.id, event.id)
        repository.voidEvent(match.id, event.id)

        // The final payload carries the voided event at its highest revision; a phone replaying any
        // earlier payload afterwards still converges because revisions only move forward.
        val last = MatchHistoryJson.parse(payloads.last())!!
        assertEquals(2, last.events.single().revision)
        assertEquals(
            yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus.VOIDED,
            last.events.single().status,
        )
    }

    @Test
    fun `the repository notifies change listeners only after persisting`() {
        val repository = repository()
        var notifications = 0
        var matchesAtNotify = -1
        repository.addChangeListener {
            notifications += 1
            matchesAtNotify = repository.matches().size
        }
        val match = repository.createMatch(MatchMode.FLAG, 2, 1L, 2)
        assertEquals(1, notifications)
        // The listener sees the persisted state, never a half-written mutation.
        assertEquals(1, matchesAtNotify)
        assertEquals(match.id, repository.matches().single().id)
    }
}