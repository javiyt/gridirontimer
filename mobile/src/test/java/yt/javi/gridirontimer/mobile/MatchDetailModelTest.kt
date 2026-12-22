package yt.javi.gridirontimer.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TEAM
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TRY_OUTCOME
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownRules
import yt.javi.gridirontimer.presentation.viewmodel.TryOutcome

class MatchDetailModelTest {

    private fun event(
        id: String,
        sequence: Int,
        kind: MatchEventKind,
        period: Int = 1,
        clockMs: Long = 430_000L,
        status: MatchEventStatus = MatchEventStatus.CONFIRMED,
        values: Map<String, String> = emptyMap(),
        referenceEventId: String? = null,
    ) = MatchEvent(
        id = id,
        matchId = "m1",
        sequence = sequence,
        kind = kind,
        period = period,
        gameClockMs = clockMs,
        clockRunning = true,
        capturedAtMs = 1_700_000_000_000L + sequence,
        status = status,
        values = values,
        referenceEventId = referenceEventId,
    )

    private val home = TimeoutTeam.HOME.settingValue
    private val away = TimeoutTeam.AWAY.settingValue

    @Test
    fun `capture sequence orders events that share or correct the same clock reading`() {
        val events = listOf(
            event("e2", sequence = 2, kind = MatchEventKind.TIMEOUT, clockMs = 430_000L),
            event("e1", sequence = 1, kind = MatchEventKind.TOUCHDOWN, clockMs = 430_000L),
            event("e3", sequence = 3, kind = MatchEventKind.TRY, clockMs = 430_000L),
        )
        assertEquals(
            listOf("e1", "e2", "e3"),
            MatchDetailModel.ordered(events).map { it.id },
        )
    }

    @Test
    fun `the timeline groups by period in order and skips empty periods`() {
        val events = listOf(
            event("e1", sequence = 1, kind = MatchEventKind.TOUCHDOWN, period = 2, clockMs = 300_000L),
            event("e2", sequence = 2, kind = MatchEventKind.TIMEOUT, period = 1, clockMs = 400_000L),
        )
        val grouped = MatchDetailModel.groupedByPeriod(events, MatchMode.TACKLE)
        assertEquals(listOf(1, 2), grouped.map { it.first })
        assertEquals(listOf("e2"), grouped[0].second.map { it.id })
        assertEquals(listOf("e1"), grouped[1].second.map { it.id })
        // A flag game has only two periods, so a stray period 3 never appears.
        assertTrue(MatchDetailModel.periods(MatchMode.FLAG).last == 2)
        assertEquals(4, MatchDetailModel.periods(MatchMode.TACKLE).last)
    }

    @Test
    fun `timeouts are reported per half, with tackle quarters grouped into halves`() {
        val events = listOf(
            event("t1", sequence = 1, kind = MatchEventKind.TIMEOUT, period = 1, values = mapOf(EVENT_VALUE_TEAM to home)),
            event("t2", sequence = 2, kind = MatchEventKind.TIMEOUT, period = 2, values = mapOf(EVENT_VALUE_TEAM to home)),
            event("t3", sequence = 3, kind = MatchEventKind.TIMEOUT, period = 3, values = mapOf(EVENT_VALUE_TEAM to away)),
            event("t4", sequence = 4, kind = MatchEventKind.TIMEOUT, period = 4, values = mapOf(EVENT_VALUE_TEAM to away)),
            event("t5", sequence = 5, kind = MatchEventKind.TIMEOUT, period = 1, values = mapOf(EVENT_VALUE_TEAM to home), status = MatchEventStatus.VOIDED),
        )
        // Tackle: Q1+Q2 are one half, Q3+Q4 the other; the voided charge does not count.
        assertEquals(listOf(2, 0), MatchDetailModel.timeoutsByHalf(TimeoutTeam.HOME, events, MatchMode.TACKLE, 2))
        assertEquals(listOf(0, 2), MatchDetailModel.timeoutsByHalf(TimeoutTeam.AWAY, events, MatchMode.TACKLE, 2))
        // Flag: H1 and H2 are separate halves, so one charge each.
        assertEquals(listOf(1, 1), MatchDetailModel.timeoutsByHalf(TimeoutTeam.HOME, events, MatchMode.FLAG, 2))
        assertEquals(listOf(0, 2), MatchDetailModel.timeoutsByHalf(TimeoutTeam.AWAY, events, MatchMode.FLAG, 2))
    }

    @Test
    fun `a home TD by 12 with a successful plus two links as eight points`() {
        val td = event(
            "td", sequence = 1, kind = MatchEventKind.TOUCHDOWN, period = 1, clockMs = 430_000L,
            values = mapOf(EVENT_VALUE_TEAM to home, TouchdownRules.EVENT_VALUE_JERSEY to "12"),
        )
        val tryTwo = event(
            "try", sequence = 2, kind = MatchEventKind.TRY, period = 1, clockMs = 413_000L,
            values = mapOf(EVENT_VALUE_TEAM to home, EVENT_VALUE_TRY_OUTCOME to TryOutcome.TWO.settingValue),
            referenceEventId = "td",
        )
        val events = listOf(td, tryTwo)
        assertEquals("try", MatchDetailModel.linkedTryOf(td, events)?.id)
        assertEquals(TryOutcome.TWO, MatchDetailModel.outcomeOf(tryTwo))
        // The try inherits the team of its touchdown for filtering purposes.
        assertEquals(TimeoutTeam.HOME, MatchDetailModel.teamOf(tryTwo, events))
        // Six for the touchdown plus two for the try: eight points, and the away side stays at zero.
        assertEquals(8, TouchdownRules.scoreFor(TimeoutTeam.HOME, events))
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.AWAY, events))
    }

    @Test
    fun `a missed try stays visible with zero points and is distinct from a pending try`() {
        val td = event(
            "td", sequence = 1, kind = MatchEventKind.TOUCHDOWN, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to away, TouchdownRules.EVENT_VALUE_JERSEY to "7"),
        )
        val missed = event(
            "miss", sequence = 2, kind = MatchEventKind.TRY, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to away, EVENT_VALUE_TRY_OUTCOME to TryOutcome.MISS.settingValue),
            referenceEventId = "td",
        )
        val pending = event(
            "pend", sequence = 3, kind = MatchEventKind.TRY, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to away, EVENT_VALUE_TRY_OUTCOME to TryOutcome.MISS.settingValue),
            referenceEventId = td.id,
            status = MatchEventStatus.PENDING,
        )
        assertEquals(TryOutcome.MISS, MatchDetailModel.outcomeOf(missed))
        assertEquals(0, TryOutcome.MISS.points)
        assertEquals(TryOutcome.MISS.points, TouchdownRules.pointsFor(missed))
        // Pending is a status, not an outcome: it is distinguishable and never counted.
        assertEquals(MatchEventStatus.PENDING, pending.status)
        assertEquals(0, TouchdownRules.pointsFor(pending))
        // The touchdown still scores six; the missed and pending tries add nothing on top.
        assertEquals(TouchdownRules.TOUCHDOWN_POINTS, TouchdownRules.scoreFor(TimeoutTeam.AWAY, listOf(td, missed, pending)))
    }

    @Test
    fun `corrections and voids move totals and stay visible in the timeline`() {
        val td = event(
            "td", sequence = 1, kind = MatchEventKind.TOUCHDOWN, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to home, TouchdownRules.EVENT_VALUE_JERSEY to "12"),
        )
        val corrected = td.copy(status = MatchEventStatus.CORRECTED, revision = 1)
        val voided = corrected.copy(id = "td2", sequence = 2, status = MatchEventStatus.VOIDED, revision = 2)
        val events = listOf(corrected, voided)
        // The corrected touchdown still scores; the voided one is visible but never counted.
        assertEquals(TouchdownRules.TOUCHDOWN_POINTS, TouchdownRules.scoreFor(TimeoutTeam.HOME, events))
        assertEquals(2, MatchDetailModel.ordered(events).size)
        assertTrue(events.none { it.status == MatchEventStatus.CONFIRMED })
    }

    @Test
    fun `filters narrow the timeline without touching the totals`() {
        val td = event(
            "td", sequence = 1, kind = MatchEventKind.TOUCHDOWN, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to home, TouchdownRules.EVENT_VALUE_JERSEY to "12"),
        )
        val tryTwo = event(
            "try", sequence = 2, kind = MatchEventKind.TRY, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to home, EVENT_VALUE_TRY_OUTCOME to TryOutcome.TWO.settingValue),
            referenceEventId = "td",
        )
        val awayTimeout = event(
            "to", sequence = 3, kind = MatchEventKind.TIMEOUT, period = 1,
            values = mapOf(EVENT_VALUE_TEAM to away),
        )
        val events = listOf(td, tryTwo, awayTimeout)

        val homeOnly = MatchDetailModel.filter(events, events, TimelineTeamFilter.HOME, TimelineKindFilter.ALL)
        assertEquals(listOf("td", "try"), homeOnly.map { it.id })
        val timeoutsOnly = MatchDetailModel.filter(events, events, TimelineTeamFilter.ALL, TimelineKindFilter.TIMEOUT)
        assertEquals(listOf("to"), timeoutsOnly.map { it.id })
        val awayTimeouts = MatchDetailModel.filter(events, events, TimelineTeamFilter.AWAY, TimelineKindFilter.TIMEOUT)
        assertEquals(listOf("to"), awayTimeouts.map { it.id })
        assertEquals(listOf("td"), MatchDetailModel.filter(events, events, TimelineTeamFilter.ALL, TimelineKindFilter.TOUCHDOWN).map { it.id })
        assertEquals(listOf("try"), MatchDetailModel.filter(events, events, TimelineTeamFilter.ALL, TimelineKindFilter.TRY).map { it.id })
        // Totals always come from the full list, whatever the filters show.
        assertEquals(8, TouchdownRules.scoreFor(TimeoutTeam.HOME, events))
        assertEquals(1, yt.javi.gridirontimer.presentation.viewmodel.TimeoutCounts.totalUsed(TimeoutTeam.AWAY, events))
        assertEquals(3, MatchDetailModel.filter(events, events, TimelineTeamFilter.ALL, TimelineKindFilter.ALL).size)
    }

    @Test
    fun `a try without its touchdown resolves no team and links to nothing`() {
        val orphan = event(
            "orphan", sequence = 1, kind = MatchEventKind.TRY, period = 1,
            values = mapOf(EVENT_VALUE_TRY_OUTCOME to TryOutcome.ONE.settingValue),
            referenceEventId = "missing",
        )
        assertNull(MatchDetailModel.teamOf(orphan, listOf(orphan)))
        assertNull(MatchDetailModel.linkedTryOf(orphan, listOf(orphan)))
        val td = event("td", sequence = 2, kind = MatchEventKind.TOUCHDOWN, values = mapOf(EVENT_VALUE_TEAM to home))
        assertNull(MatchDetailModel.linkedTryOf(td, listOf(td, orphan)))
    }
}