package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeoutAllowanceTest {

    private fun timeout(
        sequence: Int,
        period: Int,
        team: String?,
        status: MatchEventStatus = MatchEventStatus.CONFIRMED,
    ) = MatchEvent(
        id = "e$sequence",
        matchId = "m",
        sequence = sequence,
        kind = MatchEventKind.TIMEOUT,
        period = period,
        gameClockMs = 60_000L,
        clockRunning = false,
        capturedAtMs = 0L,
        status = status,
        values = team?.let { mapOf(EVENT_VALUE_TEAM to it) } ?: emptyMap(),
    )

    @Test
    fun `tackle combines the first two quarters and the last two into halves`() {
        assertEquals(1, TimeoutRules.halfFor(1, MatchMode.TACKLE))
        assertEquals(1, TimeoutRules.halfFor(2, MatchMode.TACKLE))
        assertEquals(2, TimeoutRules.halfFor(3, MatchMode.TACKLE))
        assertEquals(2, TimeoutRules.halfFor(4, MatchMode.TACKLE))
    }

    @Test
    fun `flag counts the two halves separately`() {
        assertEquals(1, TimeoutRules.halfFor(1, MatchMode.FLAG))
        assertEquals(2, TimeoutRules.halfFor(2, MatchMode.FLAG))
    }

    @Test
    fun `half mapping clamps periods outside the mode range`() {
        assertEquals(1, TimeoutRules.halfFor(0, MatchMode.FLAG))
        assertEquals(2, TimeoutRules.halfFor(3, MatchMode.FLAG))
        assertEquals(1, TimeoutRules.halfFor(0, MatchMode.TACKLE))
        assertEquals(2, TimeoutRules.halfFor(5, MatchMode.TACKLE))
    }

    @Test
    fun `team resolves from the stored value case-insensitively`() {
        assertEquals(TimeoutTeam.HOME, TimeoutTeam.fromValue("home"))
        assertEquals(TimeoutTeam.AWAY, TimeoutTeam.fromValue("AWAY"))
        assertNull(TimeoutTeam.fromValue(null))
        assertNull(TimeoutTeam.fromValue("referee"))
        assertEquals("home", TimeoutTeam.HOME.settingValue)
        assertEquals("away", TimeoutTeam.AWAY.settingValue)
    }

    @Test
    fun `usage counts only confirmed timeouts charged to the team in that half`() {
        val events = listOf(
            timeout(1, period = 1, team = "home"),                       // counts: Home, half 1
            timeout(2, period = 1, team = "away"),                       // counts: Away, half 1
            timeout(3, period = 1, team = "home", status = MatchEventStatus.PENDING),   // unassigned-pending: no
            timeout(4, period = 1, team = "home", status = MatchEventStatus.VOIDED),    // voided: no
            timeout(5, period = 1, team = null),                         // unassigned: no
            timeout(6, period = 3, team = "home"),                       // counts: Home, half 2
            timeout(7, period = 1, team = "home", status = MatchEventStatus.CORRECTED), // corrected counts: Home, half 1
        )
        val homeHalf1 = TimeoutCounts.usageFor(TimeoutTeam.HOME, 1, 2, events, MatchMode.TACKLE)
        assertEquals(2, homeHalf1.used) // events 1 and 7
        assertEquals(0, homeHalf1.remaining)

        val awayHalf1 = TimeoutCounts.usageFor(TimeoutTeam.AWAY, 1, 2, events, MatchMode.TACKLE)
        assertEquals(1, awayHalf1.used)
        assertEquals(1, awayHalf1.remaining)

        val homeHalf2 = TimeoutCounts.usageFor(TimeoutTeam.HOME, 2, 2, events, MatchMode.TACKLE)
        assertEquals(1, homeHalf2.used) // event 6 only
        assertEquals(1, homeHalf2.remaining)
    }

    @Test
    fun `remaining never drops below zero when over the allowance`() {
        val events = listOf(
            timeout(1, period = 1, team = "home"),
            timeout(2, period = 1, team = "home"),
        )
        val usage = TimeoutCounts.usageFor(TimeoutTeam.HOME, 1, 1, events, MatchMode.TACKLE)
        assertEquals(2, usage.used)
        assertEquals(0, usage.remaining)
        assertTrue(usage.exhausted)
    }

    @Test
    fun `a zero allowance is exhausted from the start`() {
        val usage = TimeoutCounts.usageFor(TimeoutTeam.HOME, 1, 0, emptyList(), MatchMode.TACKLE)
        assertEquals(0, usage.used)
        assertEquals(0, usage.remaining)
        assertTrue(usage.exhausted)
    }

    @Test
    fun `total used sums a team across every half`() {
        val events = listOf(
            timeout(1, period = 1, team = "home"),
            timeout(2, period = 3, team = "home"),
            timeout(3, period = 2, team = "away"),
            timeout(4, period = 1, team = "home", status = MatchEventStatus.VOIDED),
        )
        assertEquals(2, TimeoutCounts.totalUsed(TimeoutTeam.HOME, events))
        assertEquals(1, TimeoutCounts.totalUsed(TimeoutTeam.AWAY, events))
    }

    @Test
    fun `a negative allowance is clamped to zero`() {
        val usage = TimeoutCounts.usageFor(TimeoutTeam.HOME, 1, -3, emptyList(), MatchMode.FLAG)
        assertEquals(0, usage.allowance)
        assertEquals(0, usage.remaining)
    }

    @Test
    fun `an unassigned or non-timeout event is never charged to a team`() {
        val unassigned = timeout(1, period = 1, team = null)
        val touchdown = MatchEvent(
            id = "td", matchId = "m", sequence = 2, kind = MatchEventKind.TOUCHDOWN,
            period = 1, gameClockMs = 0L, clockRunning = false, capturedAtMs = 0L,
            status = MatchEventStatus.CONFIRMED, values = mapOf(EVENT_VALUE_TEAM to "home"),
        )
        assertFalse(TimeoutRules.isTimeoutFor(unassigned, TimeoutTeam.HOME))
        assertFalse(TimeoutRules.isTimeoutFor(touchdown, TimeoutTeam.HOME))
    }
}