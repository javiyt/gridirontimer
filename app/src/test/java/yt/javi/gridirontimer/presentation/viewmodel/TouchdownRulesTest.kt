package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchdownRulesTest {

    private fun event(
        kind: MatchEventKind = MatchEventKind.TOUCHDOWN,
        status: MatchEventStatus = MatchEventStatus.CONFIRMED,
        team: TimeoutTeam? = null,
        jersey: Int? = null,
        tryOutcome: TryOutcome? = null,
        sequence: Int = 1,
    ): MatchEvent {
        val values = mutableMapOf<String, String>()
        team?.let { values[EVENT_VALUE_TEAM] = it.settingValue }
        jersey?.let { values[TouchdownRules.EVENT_VALUE_JERSEY] = it.toString() }
        tryOutcome?.let { values[EVENT_VALUE_TRY_OUTCOME] = it.settingValue }
        return MatchEvent(
            id = "e$sequence",
            matchId = "m",
            sequence = sequence,
            kind = kind,
            period = 1,
            gameClockMs = 60_000L,
            clockRunning = false,
            capturedAtMs = 0L,
            status = status,
            values = values,
        )
    }

    // ---- clock policy ----

    @Test
    fun `tackle always pauses the clock regardless of the remaining time`() {
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(false, 300_000L, 120_000L))
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(false, 120_000L, 120_000L))
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(false, 0L, 120_000L))
    }

    @Test
    fun `flag keeps the clock running above the two-minute threshold`() {
        // 02:01 remaining against a 02:00 threshold is above it, so the clock keeps running.
        assertFalse(TouchdownRules.shouldPauseClockOnTouchdown(true, 121_000L, 120_000L))
        assertFalse(TouchdownRules.shouldPauseClockOnTouchdown(true, 200_000L, 120_000L))
    }

    @Test
    fun `flag pauses at and below the two-minute threshold in either half`() {
        // 02:00 (at), 01:59 and 01:30 (below) all pause. The rule is period-independent, so the
        // same threshold governs the first and the second half of a flag game.
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(true, 120_000L, 120_000L))
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(true, 119_000L, 120_000L))
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(true, 90_000L, 120_000L))
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(true, 0L, 120_000L))
    }

    @Test
    fun `a custom threshold is honoured for flag`() {
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(true, 60_000L, 60_000L))
        assertTrue(TouchdownRules.shouldPauseClockOnTouchdown(true, 30_000L, 60_000L))
        assertFalse(TouchdownRules.shouldPauseClockOnTouchdown(true, 61_000L, 60_000L))
    }

    // ---- points ----

    @Test
    fun `points follow the recorded outcome for every try kind`() {
        assertEquals(6, TouchdownRules.TOUCHDOWN_POINTS)
        assertEquals(1, TryOutcome.ONE.points)
        assertEquals(2, TryOutcome.TWO.points)
        assertEquals(0, TryOutcome.MISS.points)
        assertEquals(0, TryOutcome.NONE.points)

        assertEquals(6, TouchdownRules.pointsFor(event(kind = MatchEventKind.TOUCHDOWN)))
        assertEquals(
            1,
            TouchdownRules.pointsFor(event(kind = MatchEventKind.TRY, tryOutcome = TryOutcome.ONE))
        )
        assertEquals(
            2,
            TouchdownRules.pointsFor(event(kind = MatchEventKind.TRY, tryOutcome = TryOutcome.TWO))
        )
        // A miss and no attempt both score nothing, but stay distinct outcomes.
        assertEquals(
            0,
            TouchdownRules.pointsFor(event(kind = MatchEventKind.TRY, tryOutcome = TryOutcome.MISS))
        )
        assertEquals(
            0,
            TouchdownRules.pointsFor(event(kind = MatchEventKind.TRY, tryOutcome = TryOutcome.NONE))
        )
        // A try without a known outcome contributes nothing rather than guessing.
        assertEquals(0, TouchdownRules.pointsFor(event(kind = MatchEventKind.TRY)))
        assertEquals(0, TouchdownRules.pointsFor(event(kind = MatchEventKind.TIMEOUT)))
    }

    @Test
    fun `try outcome values round-trip and unknown values are null`() {
        assertEquals(TryOutcome.ONE, TryOutcome.fromValue("one"))
        assertEquals(TryOutcome.TWO, TryOutcome.fromValue("two"))
        assertEquals(TryOutcome.MISS, TryOutcome.fromValue("miss"))
        assertEquals(TryOutcome.NONE, TryOutcome.fromValue("none"))
        assertNull(TryOutcome.fromValue(null))
        assertNull(TryOutcome.fromValue("three"))
    }

    // ---- jersey ----

    @Test
    fun `jersey zero is preserved and missing or unparsable values are null`() {
        assertEquals(0, TouchdownRules.jerseyFromValue("0"))
        assertEquals(42, TouchdownRules.jerseyFromValue("42"))
        assertNull(TouchdownRules.jerseyFromValue(null))
        assertNull(TouchdownRules.jerseyFromValue(""))
        assertNull(TouchdownRules.jerseyFromValue("abc"))
    }

    // ---- derived score ----

    @Test
    fun `score sums the points of the counted events carrying the team`() {
        val events = listOf(
            event(kind = MatchEventKind.TOUCHDOWN, team = TimeoutTeam.HOME, jersey = 8, sequence = 1),
            event(kind = MatchEventKind.TRY, team = TimeoutTeam.HOME, tryOutcome = TryOutcome.TWO, sequence = 2),
            event(kind = MatchEventKind.TOUCHDOWN, team = TimeoutTeam.AWAY, jersey = 0, sequence = 3),
        )
        assertEquals(8, TouchdownRules.scoreFor(TimeoutTeam.HOME, events)) // 6 + 2
        assertEquals(6, TouchdownRules.scoreFor(TimeoutTeam.AWAY, events))
    }

    @Test
    fun `a touchdown with a linked try contributes 7, 8 or 6 points depending on the outcome`() {
        // TD + one = 7, TD + two = 8, TD + miss = 6: the miss stays a visible, counted event.
        fun scoreOf(outcome: TryOutcome): Int {
            val events = listOf(
                event(kind = MatchEventKind.TOUCHDOWN, team = TimeoutTeam.HOME, sequence = 1),
                event(kind = MatchEventKind.TRY, team = TimeoutTeam.HOME, tryOutcome = outcome, sequence = 2),
            )
            return TouchdownRules.scoreFor(TimeoutTeam.HOME, events)
        }
        assertEquals(7, scoreOf(TryOutcome.ONE))
        assertEquals(8, scoreOf(TryOutcome.TWO))
        assertEquals(6, scoreOf(TryOutcome.MISS))
        assertEquals(6, scoreOf(TryOutcome.NONE)) // closing without an attempt is not a miss and scores nothing
    }

    @Test
    fun `only confirmed and corrected events count toward the score`() {
        val events = listOf(
            event(status = MatchEventStatus.CONFIRMED, team = TimeoutTeam.HOME, sequence = 1),
            event(status = MatchEventStatus.PENDING, team = TimeoutTeam.HOME, sequence = 2),
            event(status = MatchEventStatus.VOIDED, team = TimeoutTeam.HOME, sequence = 3),
            event(status = MatchEventStatus.CORRECTED, team = TimeoutTeam.HOME, sequence = 4),
        )
        // Confirmed (6) + corrected (6); pending and voided contribute nothing.
        assertEquals(12, TouchdownRules.scoreFor(TimeoutTeam.HOME, events))
    }

    @Test
    fun `an unassigned event counts for neither team`() {
        val events = listOf(event(team = null, sequence = 1))
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.HOME, events))
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.AWAY, events))
    }

    @Test
    fun `a timeout never contributes points even when assigned to a team`() {
        val events = listOf(
            event(kind = MatchEventKind.TIMEOUT, team = TimeoutTeam.HOME, sequence = 1),
        )
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.HOME, events))
    }
}