package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MatchHistoryJsonTest {

    private fun sample() = MatchHistorySnapshot(
        matches = listOf(
            MatchRecord(
                id = "m1",
                mode = MatchMode.TACKLE,
                startedAtMs = 1_700_000_000_000L,
                periodCount = 4,
                completed = true,
                timeoutsPerHalf = 3,
            ),
        ),
        events = listOf(
            MatchEvent(
                id = "e1",
                matchId = "m1",
                sequence = 1,
                kind = MatchEventKind.TIMEOUT,
                period = 2,
                gameClockMs = 630_000L,
                clockRunning = true,
                capturedAtMs = 1_700_000_100_000L,
                status = MatchEventStatus.CONFIRMED,
                revision = 1,
                values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.AWAY.settingValue),
            ),
            MatchEvent(
                id = "e2",
                matchId = "m1",
                sequence = 2,
                kind = MatchEventKind.TOUCHDOWN,
                period = 3,
                gameClockMs = 0L,
                clockRunning = false,
                capturedAtMs = 1_700_000_200_000L,
                status = MatchEventStatus.CORRECTED,
                revision = 2,
                values = mapOf(
                    EVENT_VALUE_TEAM to TimeoutTeam.HOME.settingValue,
                    TouchdownRules.EVENT_VALUE_JERSEY to "88",
                ),
            ),
            MatchEvent(
                id = "e3",
                matchId = "m1",
                sequence = 3,
                kind = MatchEventKind.TRY,
                period = 3,
                gameClockMs = 0L,
                clockRunning = false,
                capturedAtMs = 1_700_000_210_000L,
                status = MatchEventStatus.PENDING,
                values = mapOf(EVENT_VALUE_TRY_OUTCOME to TryOutcome.TWO.settingValue),
                referenceEventId = "e2",
            ),
            MatchEvent(
                id = "e4",
                matchId = "m1",
                sequence = 4,
                kind = MatchEventKind.TRY,
                period = 3,
                gameClockMs = 0L,
                clockRunning = false,
                capturedAtMs = 1_700_000_220_000L,
                status = MatchEventStatus.VOIDED,
                revision = 3,
            ),
        ),
    )

    @Test
    fun `a full snapshot round trips with values, references, statuses and revisions`() {
        val original = sample()
        val parsed = MatchHistoryJson.parse(MatchHistoryJson.serialize(original))
        assertEquals(original, parsed)
    }

    @Test
    fun `records saved before per-half allowances existed fall back to the default`() {
        val legacy = """
            {"matches":[{"id":"m1","mode":"FLAG","startedAt":1,"periodCount":2,"completed":false}],"events":[]}
        """.trimIndent()
        val parsed = MatchHistoryJson.parse(legacy)
        assertEquals(DEFAULT_TIMEOUTS_PER_HALF, parsed?.matches?.single()?.timeoutsPerHalf)
    }

    @Test
    fun `blank or corrupt payloads never throw and yield no snapshot`() {
        assertNull(MatchHistoryJson.parse(null))
        assertNull(MatchHistoryJson.parse(""))
        assertNull(MatchHistoryJson.parse("   "))
        assertNull(MatchHistoryJson.parse("not json at all"))
    }

    @Test
    fun `an empty but valid payload parses to an empty snapshot`() {
        assertEquals(MatchHistorySnapshot(), MatchHistoryJson.parse("{}"))
    }

    @Test
    fun `entries with unreadable enums are skipped without losing the rest`() {
        val raw = """
            {
              "matches":[{"id":"m1","mode":"RUGBY","startedAt":1,"periodCount":2,"completed":false}],
              "events":[
                {"id":"e1","matchId":"m1","sequence":1,"kind":"WEIRD","period":1,"gameClockMs":0,"clockRunning":false,"capturedAt":1,"status":"CONFIRMED","revision":0},
                {"id":"e2","matchId":"m1","sequence":2,"kind":"TIMEOUT","period":1,"gameClockMs":0,"clockRunning":false,"capturedAt":1,"status":"CONFIRMED","revision":0}
              ]
            }
        """.trimIndent()
        val parsed = MatchHistoryJson.parse(raw)
        // The unparseable match and event are dropped; the readable event survives.
        assertTrue(parsed!!.events.size == 1)
        assertEquals("e2", parsed.events.single().id)
        assertTrue(parsed.matches.isEmpty())
    }
}