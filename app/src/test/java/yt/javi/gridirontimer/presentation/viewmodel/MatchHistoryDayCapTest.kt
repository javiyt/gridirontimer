package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The day-of-matches cap, eviction notice and manual reset (#103): a generous cap bounds growth,
 * the oldest completed matches are evicted first and surfaced, the active or unfinished match is
 * never touched, and a reset is refused while a match is active or unfinished.
 */
class MatchHistoryDayCapTest {

    private fun reading(period: Int = 1) =
        EventCapture.Reading(period, 60_000L, clockRunning = false, capturedAtMs = 0L)

    private class Fixture {
        val store = InMemoryMatchHistoryStore()
        var now = 1_000L
        val repo = MatchHistoryRepository(store) { now }
    }

    private fun Fixture.completedGame(startedAtMs: Long, events: Int = 1): MatchRecord {
        val record = repo.createMatch(MatchMode.FLAG, 2, startedAtMs)
        repeat(events) { repo.recordEvent(record.id, MatchEventKind.TIMEOUT, reading()) }
        repo.completeMatch(record.id)
        return record
    }

    @Test
    fun `a full day of twelve completed matches stays readable with its events`() {
        val f = Fixture()
        val ids = (1..12).map { f.completedGame(it.toLong(), events = 2).id }

        assertEquals(12, f.repo.matches().size)
        ids.forEach { id -> assertEquals(2, f.repo.eventsFor(id).size) }
        assertNull(f.repo.eviction)
    }

    @Test
    fun `the thirteenth completed match evicts the oldest and informs the user`() {
        val f = Fixture()
        val oldest = f.completedGame(1L)
        val newer = (2..12).map { f.completedGame(it.toLong()).id }

        val thirteenth = f.completedGame(13L)

        assertEquals(12, f.repo.matches().size)
        assertFalse(f.repo.matches().any { it.id == oldest.id })
        assertTrue(f.repo.matches().any { it.id == thirteenth.id })
        assertEquals(newer + listOf(thirteenth.id), f.repo.matches().map { it.id })
        val eviction = checkNotNull(f.repo.eviction)
        assertEquals(listOf(oldest.id), eviction.evictedMatchIds)
        assertEquals(f.now, eviction.evictedAtMs)
        // Evicted games take their events with them.
        assertTrue(f.repo.eventsFor(oldest.id).isEmpty())
        assertEquals(1, f.repo.eventsFor(thirteenth.id).size)
    }

    @Test
    fun `the active or unfinished match is never evicted`() {
        val f = Fixture()
        val oldest = (1..12).map { f.completedGame(it.toLong()) }.first()
        val active = f.repo.createMatch(MatchMode.TACKLE, 4, 13L)
        f.repo.recordEvent(active.id, MatchEventKind.TOUCHDOWN, reading())

        // Completing the active match would exceed the cap; the oldest completed match goes first.
        f.repo.completeMatch(active.id)

        assertEquals(12, f.repo.matches().size)
        assertTrue(f.repo.matches().any { it.id == active.id })
        assertEquals(1, f.repo.eventsFor(active.id).size)
        assertEquals(listOf(oldest.id), f.repo.eviction?.evictedMatchIds)
    }

    @Test
    fun `history saved before the cap existed loads intact and is trimmed on the next write`() {
        val store = InMemoryMatchHistoryStore()
        val matches = (1..20).map {
            MatchRecord("m$it", MatchMode.FLAG, it.toLong(), 2, completed = true)
        }
        val events = matches.map {
            MatchEvent(
                id = "e-${it.id}",
                matchId = it.id,
                sequence = 1,
                kind = MatchEventKind.TIMEOUT,
                period = 1,
                gameClockMs = 60_000L,
                clockRunning = false,
                capturedAtMs = 0L,
                status = MatchEventStatus.CONFIRMED,
                revision = 0,
                values = emptyMap(),
            )
        }
        store.save(MatchHistorySnapshot(matches, events))

        val repo = MatchHistoryRepository(store) { 9_000L }
        assertEquals(20, repo.matches().size) // Loads intact, no silent destruction at load.
        assertNull(repo.eviction)

        repo.createMatch(MatchMode.FLAG, 2, 21L) // Next write applies the cap.

        // The cap bounds completed matches: 12 completed stay plus the new active game.
        assertEquals(13, repo.matches().size)
        assertEquals(12, repo.matches().count { it.completed })
        assertEquals(8, repo.eviction?.evictedMatchIds?.size)
        assertEquals(9_000L, repo.eviction?.evictedAtMs)
    }

    @Test
    fun `resetHistory clears everything once no match is active or unfinished`() {
        val f = Fixture()
        val done = f.completedGame(1L, events = 2)

        assertTrue(f.repo.resetHistory())

        assertTrue(f.repo.matches().isEmpty())
        assertTrue(f.repo.eventsFor(done.id).isEmpty())
        assertTrue(f.store.load().matches.isEmpty())
        assertTrue(f.store.load().events.isEmpty())
    }

    @Test
    fun `resetHistory is refused while a match is active or unfinished`() {
        val f = Fixture()
        f.completedGame(1L)
        val active = f.repo.createMatch(MatchMode.FLAG, 2, 2L)
        f.repo.recordEvent(active.id, MatchEventKind.TIMEOUT, reading())

        assertFalse(f.repo.resetHistory())
        assertEquals(2, f.repo.matches().size)
        assertEquals(1, f.repo.eventsFor(active.id).size)

        f.repo.completeMatch(active.id)
        assertTrue(f.repo.resetHistory())
        assertTrue(f.repo.matches().isEmpty())
    }

    @Test
    fun `synced resets keep unsynced and unfinished matches`() {
        val f = Fixture()
        val synced = f.completedGame(1L, events = 2)
        val unsynced = f.completedGame(2L)
        val active = f.repo.createMatch(MatchMode.FLAG, 2, 3L)
        f.repo.recordEvent(active.id, MatchEventKind.TIMEOUT, reading())

        val removed = f.repo.removeSyncedMatches(listOf(synced.id, active.id))

        assertEquals(1, removed)
        assertEquals(setOf(unsynced.id, active.id), f.repo.matches().map { it.id }.toSet())
        assertEquals(0, f.repo.eventsFor(synced.id).size)
        assertEquals(1, f.repo.eventsFor(active.id).size)
        assertNotNull(f.repo.match(unsynced.id))
    }
}