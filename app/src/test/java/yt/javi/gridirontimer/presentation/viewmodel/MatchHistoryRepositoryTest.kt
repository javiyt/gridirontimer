package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchHistoryRepositoryTest {

    private fun reading(period: Int = 1, clockMs: Long = 60_000L, running: Boolean = false, at: Long = 0L) =
        EventCapture.Reading(period, clockMs, running, at)

    private fun newRepository() = MatchHistoryRepository(InMemoryMatchHistoryStore())

    private fun MatchHistoryRepository.match() = createMatch(MatchMode.TACKLE, 4, startedAtMs = 1_000L)

    @Test
    fun `createMatch stores a durable record and a new match starts with empty totals`() {
        val repository = newRepository()
        val match = repository.match()

        assertTrue(match.id.isNotEmpty())
        assertEquals(MatchMode.TACKLE, match.mode)
        assertEquals(4, match.periodCount)
        assertFalse(match.completed)
        assertEquals(0, repository.totalOf(match.id, MatchEventKind.TIMEOUT))
        assertEquals(0, repository.totalOf(match.id, MatchEventKind.TOUCHDOWN))
        assertTrue(repository.countedEvents(match.id).isEmpty())
    }

    @Test
    fun `recorded events are pending with unique ids and increasing sequences`() {
        val repository = newRepository()
        val match = repository.match()

        val a = repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading(at = 10L))
        val b = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading(at = 20L))

        assertNotEquals(a.id, b.id)
        assertEquals(MatchEventStatus.PENDING, a.status)
        assertEquals(0, a.revision)
        assertEquals(1, a.sequence)
        assertEquals(2, b.sequence)
        assertEquals(listOf(a.id, b.id), repository.eventsFor(match.id).map { it.id })
    }

    @Test
    fun `confirm correct and void move an event through the lifecycle and bump the revision`() {
        val repository = newRepository()
        val match = repository.match()
        val event = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())

        assertTrue(repository.confirmEvent(match.id, event.id))
        var stored = repository.eventsFor(match.id).single()
        assertEquals(MatchEventStatus.CONFIRMED, stored.status)
        assertEquals(1, stored.revision)

        assertTrue(repository.correctEvent(match.id, event.id, mapOf("team" to "Away", "points" to "2")))
        stored = repository.eventsFor(match.id).single()
        assertEquals(MatchEventStatus.CORRECTED, stored.status)
        assertEquals(2, stored.revision)
        assertEquals(mapOf("team" to "Away", "points" to "2"), stored.values)
        // Correction keeps the original captured instant and period.
        assertEquals(reading().gameClockMs, stored.gameClockMs)

        assertTrue(repository.voidEvent(match.id, event.id))
        stored = repository.eventsFor(match.id).single()
        assertEquals(MatchEventStatus.VOIDED, stored.status)
        assertEquals(3, stored.revision)
    }

    @Test
    fun `mutating an unknown event or match reports failure without persisting changes`() {
        val repository = newRepository()
        val match = repository.match()

        assertFalse(repository.confirmEvent(match.id, "missing"))
        assertFalse(repository.confirmEvent("missing-match", "missing"))
        assertFalse(repository.correctEvent(match.id, "missing", emptyMap()))
        assertFalse(repository.voidEvent(match.id, "missing"))
        repository.completeMatch("missing")

        assertEquals(1, repository.matches().size)
        assertTrue(repository.eventsFor(match.id).isEmpty())
    }

    @Test
    fun `totals count confirmed and corrected events but never pending or voided ones`() {
        val repository = newRepository()
        val match = repository.match()
        val timeout = repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading())
        val touchdown = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())
        val tryEvent = repository.recordEvent(match.id, MatchEventKind.TRY, reading())

        // One pending (timeout), one confirmed (touchdown), one corrected then voided (try).
        repository.confirmEvent(match.id, touchdown.id)
        repository.correctEvent(match.id, tryEvent.id, mapOf("result" to "made"))
        repository.voidEvent(match.id, tryEvent.id)

        assertEquals(1, repository.totalOf(match.id, MatchEventKind.TOUCHDOWN))
        assertEquals(0, repository.totalOf(match.id, MatchEventKind.TIMEOUT))
        assertEquals(0, repository.totalOf(match.id, MatchEventKind.TRY))
        assertEquals(listOf(touchdown.id), repository.countedEvents(match.id).map { it.id })
        assertEquals(listOf(timeout.id), repository.pendingEvents(match.id).map { it.id })
    }

    @Test
    fun `a corrected event still counts toward totals`() {
        val repository = newRepository()
        val match = repository.match()
        val touchdown = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())

        repository.confirmEvent(match.id, touchdown.id)
        repository.correctEvent(match.id, touchdown.id, mapOf("points" to "2"))

        assertEquals(1, repository.totalOf(match.id, MatchEventKind.TOUCHDOWN))
    }

    @Test
    fun `a try can reference its touchdown`() {
        val repository = newRepository()
        val match = repository.match()
        val touchdown = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())
        val tryEvent = repository.recordEvent(
            match.id, MatchEventKind.TRY, reading(clockMs = 5_000L), referenceEventId = touchdown.id
        )

        assertEquals(touchdown.id, tryEvent.referenceEventId)
        assertNull(repository.eventsFor(match.id).first { it.id == touchdown.id }.referenceEventId)
    }

    @Test
    fun `completing a match archives it but retains its history`() {
        val repository = newRepository()
        val match = repository.match()
        val timeout = repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading())
        val touchdown = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())
        repository.confirmEvent(match.id, timeout.id)

        repository.completeMatch(match.id)

        assertTrue(repository.match(match.id)!!.completed)
        assertEquals(listOf(match.id), repository.archivedMatches().map { it.id })
        // Events survive completion: the pending final scoring play can still be resolved at 00:00.
        assertEquals(2, repository.eventsFor(match.id).size)
        val pending = repository.pendingEvents(match.id).single()
        assertEquals(touchdown.id, pending.id)
        assertTrue(repository.confirmEvent(match.id, pending.id))
        assertEquals(MatchEventStatus.CONFIRMED, repository.eventsFor(match.id).single { it.id == touchdown.id }.status)
    }

    @Test
    fun `archived matches are ordered newest first`() {
        val repository = newRepository()
        val older = repository.createMatch(MatchMode.FLAG, 2, startedAtMs = 100L)
        val newer = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 500L)
        repository.completeMatch(older.id)
        repository.completeMatch(newer.id)

        assertEquals(listOf(newer.id, older.id), repository.archivedMatches().map { it.id })
    }

    @Test
    fun `process recreation restores matches events and pending entries without duplicates`() {
        val store = InMemoryMatchHistoryStore()
        val first = MatchHistoryRepository(store)
        val match = first.createMatch(MatchMode.TACKLE, 4, startedAtMs = 42L)
        val timeout = first.recordEvent(match.id, MatchEventKind.TIMEOUT, reading())
        val confirmed = first.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())
        first.confirmEvent(match.id, confirmed.id)

        // Simulate process death: a brand new repository over the same durable store.
        val restored = MatchHistoryRepository(store)

        assertEquals(1, restored.matches().size)
        assertEquals(match.id, restored.match(match.id)?.id)
        assertEquals(2, restored.eventsFor(match.id).size)
        assertEquals(listOf(confirmed.id), restored.countedEvents(match.id).map { it.id })
        assertEquals(listOf(timeout.id), restored.pendingEvents(match.id).map { it.id })
        // Sequences continue instead of restarting, so nothing is re-numbered or duplicated.
        val extra = restored.recordEvent(match.id, MatchEventKind.TRY, reading())
        assertEquals(3, extra.sequence)
        assertEquals(3, restored.eventsFor(match.id).size)
    }

    @Test
    fun `restored repositories keep sequence numbering per match independent`() {
        val store = InMemoryMatchHistoryStore()
        val first = MatchHistoryRepository(store)
        val flag = first.createMatch(MatchMode.FLAG, 2, startedAtMs = 0L)
        val tackle = first.createMatch(MatchMode.TACKLE, 4, startedAtMs = 1L)
        first.recordEvent(flag.id, MatchEventKind.TIMEOUT, reading())
        first.recordEvent(tackle.id, MatchEventKind.TIMEOUT, reading())
        first.recordEvent(tackle.id, MatchEventKind.TIMEOUT, reading())

        val restored = MatchHistoryRepository(store)
        val nextFlag = restored.recordEvent(flag.id, MatchEventKind.TIMEOUT, reading())
        val nextTackle = restored.recordEvent(tackle.id, MatchEventKind.TIMEOUT, reading())

        assertEquals(2, nextFlag.sequence)
        assertEquals(3, nextTackle.sequence)
    }

    @Test
    fun `match lookup returns null for an unknown id`() {
        val repository = newRepository()
        assertNull(repository.match("nope"))
        assertTrue(repository.archivedMatches().isEmpty())
    }

    @Test
    fun `mode maps from the flag setting`() {
        assertEquals(MatchMode.FLAG, MatchMode.fromFlag(true))
        assertEquals(MatchMode.TACKLE, MatchMode.fromFlag(false))
    }
}