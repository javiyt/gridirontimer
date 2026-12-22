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

    @Test
    fun `createMatch stores the per-half allowance and clamps negatives`() {
        val repository = newRepository()
        val default = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 1L)
        assertEquals(DEFAULT_TIMEOUTS_PER_HALF, default.timeoutsPerHalf)

        val explicit = repository.createMatch(MatchMode.FLAG, 2, startedAtMs = 2L, timeoutsPerHalf = 3)
        assertEquals(3, explicit.timeoutsPerHalf)

        val negative = repository.createMatch(MatchMode.FLAG, 2, startedAtMs = 3L, timeoutsPerHalf = -2)
        assertEquals(0, negative.timeoutsPerHalf)
    }

    @Test
    fun `assignTimeout charges a team, confirms the event and keeps the captured instant`() {
        val repository = newRepository()
        val match = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 1L, timeoutsPerHalf = 2)
        val event = repository.recordEvent(
            match.id, MatchEventKind.TIMEOUT, reading(period = 2, clockMs = 90_000L, at = 77L)
        )

        assertTrue(repository.assignTimeout(match.id, event.id, TimeoutTeam.HOME))

        val stored = repository.eventsFor(match.id).single()
        assertEquals(MatchEventStatus.CONFIRMED, stored.status)
        assertEquals("home", stored.values[EVENT_VALUE_TEAM])
        // The original captured instant and period are preserved by the assignment.
        assertEquals(2, stored.period)
        assertEquals(90_000L, stored.gameClockMs)
        assertEquals(77L, stored.capturedAtMs)
        assertEquals(1, stored.revision)
    }

    @Test
    fun `reassigning a timeout replaces the team so counts move once`() {
        val repository = newRepository()
        val match = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 1L, timeoutsPerHalf = 2)
        val event = repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading(period = 1))

        repository.assignTimeout(match.id, event.id, TimeoutTeam.HOME)
        repository.assignTimeout(match.id, event.id, TimeoutTeam.AWAY)

        val stored = repository.eventsFor(match.id).single()
        assertEquals("away", stored.values[EVENT_VALUE_TEAM])
        val events = repository.eventsFor(match.id)
        val homeUsed = TimeoutCounts.usageFor(TimeoutTeam.HOME, 1, 2, events, MatchMode.TACKLE)
        val awayUsed = TimeoutCounts.usageFor(TimeoutTeam.AWAY, 1, 2, events, MatchMode.TACKLE)
        assertEquals(0, homeUsed.used)
        assertEquals(1, awayUsed.used)
    }

    @Test
    fun `a timeout charged after halftime still counts toward its original half`() {
        val repository = newRepository()
        val match = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 1L, timeoutsPerHalf = 2)
        // Captured in Q1 (first half); the assignment keeps that period even if made later.
        val event = repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading(period = 1, clockMs = 60_000L))

        repository.assignTimeout(match.id, event.id, TimeoutTeam.HOME)

        val events = repository.eventsFor(match.id)
        val firstHalf = TimeoutCounts.usageFor(TimeoutTeam.HOME, 1, 2, events, MatchMode.TACKLE)
        val secondHalf = TimeoutCounts.usageFor(TimeoutTeam.HOME, 2, 2, events, MatchMode.TACKLE)
        assertEquals(1, firstHalf.used) // charged to the half it was captured in
        assertEquals(0, secondHalf.used)
        assertEquals(1, TimeoutCounts.totalUsed(TimeoutTeam.HOME, events))
    }

    @Test
    fun `assignTimeout reports failure for an unknown event or match`() {
        val repository = newRepository()
        val match = repository.match()
        assertFalse(repository.assignTimeout(match.id, "missing", TimeoutTeam.HOME))
        assertFalse(repository.assignTimeout("missing", "missing", TimeoutTeam.HOME))
        assertEquals(0, repository.eventsFor(match.id).size)
    }

    @Test
    fun `assignTouchdown confirms the event, stores the team and jersey and keeps the captured instant`() {
        val repository = newRepository()
        val match = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 1L)
        val event = repository.recordEvent(
            match.id, MatchEventKind.TOUCHDOWN, reading(period = 2, clockMs = 90_000L, at = 77L)
        )

        assertTrue(repository.assignTouchdown(match.id, event.id, TimeoutTeam.HOME, 0))

        val stored = repository.eventsFor(match.id).single()
        assertEquals(MatchEventStatus.CONFIRMED, stored.status)
        assertEquals("home", stored.values[EVENT_VALUE_TEAM])
        assertEquals("0", stored.values[TouchdownRules.EVENT_VALUE_JERSEY]) // zero is preserved
        // The original captured instant and period are preserved by the assignment.
        assertEquals(2, stored.period)
        assertEquals(90_000L, stored.gameClockMs)
        assertEquals(77L, stored.capturedAtMs)
        assertEquals(1, stored.revision)
    }

    @Test
    fun `assignTouchdown stores a non-zero jersey`() {
        val repository = newRepository()
        val match = repository.match()
        val event = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())

        repository.assignTouchdown(match.id, event.id, TimeoutTeam.AWAY, 84)

        val stored = repository.eventsFor(match.id).single()
        assertEquals("away", stored.values[EVENT_VALUE_TEAM])
        assertEquals("84", stored.values[TouchdownRules.EVENT_VALUE_JERSEY])
    }

    @Test
    fun `reassigning a touchdown replaces the team so the derived score moves once`() {
        val repository = newRepository()
        val match = repository.match()
        val event = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())

        repository.assignTouchdown(match.id, event.id, TimeoutTeam.HOME, 8)
        assertEquals(6, TouchdownRules.scoreFor(TimeoutTeam.HOME, repository.eventsFor(match.id)))
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.AWAY, repository.eventsFor(match.id)))

        repository.assignTouchdown(match.id, event.id, TimeoutTeam.AWAY, 8)
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.HOME, repository.eventsFor(match.id)))
        assertEquals(6, TouchdownRules.scoreFor(TimeoutTeam.AWAY, repository.eventsFor(match.id)))
    }

    @Test
    fun `voiding a confirmed touchdown removes its points from the derived score`() {
        val repository = newRepository()
        val match = repository.match()
        val event = repository.recordEvent(match.id, MatchEventKind.TOUCHDOWN, reading())

        repository.assignTouchdown(match.id, event.id, TimeoutTeam.HOME, 8)
        assertEquals(6, TouchdownRules.scoreFor(TimeoutTeam.HOME, repository.countedEvents(match.id)))

        repository.voidEvent(match.id, event.id)
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.HOME, repository.countedEvents(match.id)))
    }

    @Test
    fun `assignTouchdown reports failure for an unknown event or match`() {
        val repository = newRepository()
        val match = repository.match()
        assertFalse(repository.assignTouchdown(match.id, "missing", TimeoutTeam.HOME, 1))
        assertFalse(repository.assignTouchdown("missing", "missing", TimeoutTeam.HOME, 1))
        assertEquals(0, repository.eventsFor(match.id).size)
    }
}