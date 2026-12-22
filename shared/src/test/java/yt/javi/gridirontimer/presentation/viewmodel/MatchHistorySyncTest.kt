package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchHistorySyncTest {

    private fun match(id: String, startedAtMs: Long, completed: Boolean = false, periods: Int = 2) =
        MatchRecord(id = id, mode = MatchMode.FLAG, startedAtMs = startedAtMs, periodCount = periods, completed = completed)

    private fun event(
        id: String,
        matchId: String = "m1",
        sequence: Int = 1,
        status: MatchEventStatus = MatchEventStatus.CONFIRMED,
        revision: Int = 0,
        values: Map<String, String> = emptyMap(),
    ) = MatchEvent(
        id = id,
        matchId = matchId,
        sequence = sequence,
        kind = MatchEventKind.TOUCHDOWN,
        period = 1,
        gameClockMs = 60_000L,
        clockRunning = true,
        capturedAtMs = 1_700_000_000_000L + sequence,
        status = status,
        revision = revision,
        values = values,
    )

    @Test
    fun `a null current copy accepts the incoming snapshot as is`() {
        val incoming = MatchHistorySnapshot(listOf(match("m1", 1L)), listOf(event("e1")))
        assertEquals(incoming, MatchHistorySync.merge(null, incoming))
    }

    @Test
    fun `events merge by stable id and only newer revisions win`() {
        val current = MatchHistorySnapshot(
            listOf(match("m1", 1L)),
            listOf(
                event("e1", revision = 2, values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.HOME.settingValue)),
                event("e2", revision = 0),
            ),
        )
        val incoming = MatchHistorySnapshot(
            listOf(match("m1", 1L)),
            listOf(
                // Older replay: must not overwrite the newer stored revision.
                event("e1", revision = 1, values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.AWAY.settingValue)),
                // Same revision: idempotent replacement, no duplicate.
                event("e2", revision = 0),
                // Genuinely newer: wins.
                event("e3", sequence = 3, revision = 5),
            ),
        )
        val merged = MatchHistorySync.merge(current, incoming)
        assertEquals(3, merged.events.size)
        assertEquals(2, merged.events.first { it.id == "e1" }.revision)
        assertEquals(TimeoutTeam.HOME, TimeoutTeam.fromValue(merged.events.first { it.id == "e1" }.values[EVENT_VALUE_TEAM]))
        assertEquals(1, merged.events.count { it.id == "e2" })
        assertEquals(5, merged.events.first { it.id == "e3" }.revision)
    }

    @Test
    fun `a replayed older update cannot resurrect a voided event`() {
        val current = MatchHistorySnapshot(
            listOf(match("m1", 1L)),
            listOf(event("e1", revision = 3, status = MatchEventStatus.VOIDED)),
        )
        val stale = MatchHistorySnapshot(
            listOf(match("m1", 1L)),
            listOf(event("e1", revision = 1, status = MatchEventStatus.CONFIRMED)),
        )
        val merged = MatchHistorySync.merge(current, stale)
        assertEquals(MatchEventStatus.VOIDED, merged.events.single().status)
        assertEquals(3, merged.events.single().revision)
    }

    @Test
    fun `matches converge monotonically, completion and period count only move forward`() {
        val current = MatchHistorySnapshot(
            listOf(match("m1", 1L, completed = false, periods = 2)),
            emptyList(),
        )
        val archived = MatchHistorySnapshot(
            listOf(match("m1", 1L, completed = true, periods = 2)),
            emptyList(),
        )
        val merged = MatchHistorySync.merge(current, archived)
        assertTrue(merged.matches.single().completed)

        // An active snapshot delivered late cannot roll the match back.
        val rolledBack = MatchHistorySync.merge(merged, current)
        assertTrue(rolledBack.matches.single().completed)
        assertEquals(2, rolledBack.matches.single().periodCount)
    }

    @Test
    fun `games missing from the incoming snapshot are kept, so offline games survive`() {
        val current = MatchHistorySnapshot(
            listOf(match("offline", 1L, completed = true)),
            listOf(event("e0", matchId = "offline")),
        )
        val incoming = MatchHistorySnapshot(listOf(match("m1", 2L)), emptyList())
        val merged = MatchHistorySync.merge(current, incoming)
        assertEquals(setOf("offline", "m1"), merged.matches.map { it.id }.toSet())
        assertTrue(merged.events.any { it.id == "e0" })
    }

    @Test
    fun `pending entries merge but never count toward totals`() {
        val incoming = MatchHistorySnapshot(
            listOf(match("m1", 1L)),
            listOf(
                event("e1", values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.HOME.settingValue)),
                event("e2", sequence = 2, status = MatchEventStatus.PENDING, values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.HOME.settingValue)),
            ),
        )
        val merged = MatchHistorySync.merge(null, incoming)
        val counted = merged.events.filter { it.status.countsTowardTotals }
        assertEquals(TouchdownRules.TOUCHDOWN_POINTS, TouchdownRules.scoreFor(TimeoutTeam.HOME, counted))
        assertEquals(1, counted.size)
    }

    @Test
    fun `oversized payloads are trimmed oldest match first, newest always stays`() {
        val matches = (1..3).map { match("m$it", it.toLong()) }
        // Enough events on the oldest match to blow past a tiny limit.
        val fatEvents = (1..80).map { event("fat$it", matchId = "m1", sequence = it) }
        val snapshot = MatchHistorySnapshot(matches, fatEvents + event("keep1", matchId = "m3"))
        val trimmed = MatchHistorySync.syncPayload(snapshot, maxBytes = 1_500)
        val serialized = MatchHistoryJson.serialize(trimmed)
        assertTrue(serialized.toByteArray(Charsets.UTF_8).size <= 1_500)
        assertFalse(trimmed.matches.any { it.id == "m1" })
        assertTrue(trimmed.matches.any { it.id == "m3" })
        assertTrue(trimmed.events.none { it.matchId == "m1" })
    }

    @Test
    fun `a single match that still does not fit is kept rather than dropped entirely`() {
        val snapshot = MatchHistorySnapshot(
            listOf(match("only", 1L)),
            (1..80).map { event("fat$it", matchId = "only", sequence = it) },
        )
        val trimmed = MatchHistorySync.syncPayload(snapshot, maxBytes = 100)
        assertEquals(1, trimmed.matches.size)
        assertEquals(80, trimmed.events.size)
    }

    @Test
    fun `ids and payloads survive a serialize-parse round trip inside the sync path`() {
        val snapshot = MatchHistorySnapshot(
            listOf(match("m1", 5L, completed = true, periods = 4)),
            listOf(event("e1", revision = 7, values = mapOf(EVENT_VALUE_TRY_OUTCOME to TryOutcome.ONE.settingValue))),
        )
        val reparsed = MatchHistoryJson.parse(MatchHistoryJson.serialize(MatchHistorySync.syncPayload(snapshot)))
        assertEquals(snapshot, reparsed)
    }
}