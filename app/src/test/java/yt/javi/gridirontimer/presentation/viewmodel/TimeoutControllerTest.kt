package yt.javi.gridirontimer.presentation.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeoutControllerTest {
    private val scheduler = FakeCountdownScheduler()

    private class Fixture(
        val controller: TimeoutController,
        val history: MatchHistoryRepository,
        val matchId: String,
        val game: TimerViewModel,
        val timeout: TimeoutViewModel,
        val period: MutableStateFlow<Int>,
    )

    private fun fixture(
        mode: MatchMode = MatchMode.TACKLE,
        allowance: Int = 2,
        period: Int = 1,
        gameDurationMs: Long = 120_000L,
    ): Fixture {
        val history = MatchHistoryRepository(InMemoryMatchHistoryStore())
        val record = history.createMatch(mode, if (mode == MatchMode.FLAG) 2 else 4, 0L, allowance)
        val game = TimerViewModel(scheduler).apply { startTimer(gameDurationMs) }
        val timeout = TimeoutViewModel(scheduler)
        val periodFlow = MutableStateFlow(period)
        val controller = TimeoutController(
            history, record.id, mode, allowance, game, periodFlow, scheduler, timeout
        ) { 5_000L }
        return Fixture(controller, history, record.id, game, timeout, periodFlow)
    }

    @Test
    fun `startTimeout captures the clock and period, pauses the game, records a pending event and starts the countdown`() {
        val f = fixture()
        scheduler.elapsed = 2_000L // no tick emitted, so the rendered time is stale

        val event = f.controller.startTimeout(60_000L)

        // Captured from the deadline, not the stale rendered 120_000.
        assertEquals(118_000L, event.gameClockMs)
        assertEquals(1, event.period)
        assertTrue(event.clockRunning)
        assertEquals(5_000L, event.capturedAtMs)
        assertEquals(MatchEventStatus.PENDING, event.status)
        assertEquals(MatchEventKind.TIMEOUT, event.kind)

        assertEquals(TimerState.Paused, f.game.state.value)
        assertEquals(TimerState.Running, f.timeout.state.value)
        assertEquals(1, f.controller.revision)
        assertNotNull(f.controller.openTimeoutEvent())
    }

    @Test
    fun `assign charges the open timeout to a team and confirms it`() {
        val f = fixture(allowance = 2)
        f.controller.startTimeout(60_000L)

        assertTrue(f.controller.assign(TimeoutTeam.HOME))

        val event = f.history.eventsFor(f.matchId).single()
        assertEquals(MatchEventStatus.CONFIRMED, event.status)
        assertEquals("home", event.values[EVENT_VALUE_TEAM])
        // The original captured instant and period are preserved by the assignment.
        assertEquals(1, event.period)
        assertNull(f.controller.openTimeoutEvent())

        val home = f.controller.usageFor(TimeoutTeam.HOME)
        assertEquals(1, home.used)
        assertEquals(1, home.remaining)
        val away = f.controller.usageFor(TimeoutTeam.AWAY)
        assertEquals(0, away.used)
        assertEquals(2, away.remaining)
    }

    @Test
    fun `an unassigned timeout counts for neither team and can be discarded`() {
        val f = fixture()
        f.controller.startTimeout(60_000L)

        assertEquals(0, f.controller.usageFor(TimeoutTeam.HOME).used)
        assertEquals(0, f.controller.usageFor(TimeoutTeam.AWAY).used)
        assertNotNull(f.controller.openTimeoutEvent())

        f.controller.discardOpenTimeout()

        assertEquals(MatchEventStatus.VOIDED, f.history.eventsFor(f.matchId).single().status)
        assertNull(f.controller.openTimeoutEvent())
        assertEquals(0, f.controller.usageFor(TimeoutTeam.HOME).used)
        assertEquals(0, f.controller.usageFor(TimeoutTeam.AWAY).used)
    }

    @Test
    fun `assign returns false when no timeout is open`() {
        val f = fixture()
        assertFalse(f.controller.assign(TimeoutTeam.HOME))
        f.controller.discardOpenTimeout() // no-op, must not throw
    }

    @Test
    fun `charging beyond the allowance raises used but clamps remaining at zero`() {
        val f = fixture(allowance = 1)
        f.controller.startTimeout(60_000L)
        f.controller.assign(TimeoutTeam.HOME)
        // The official confirms a second Home charge even though none are left.
        f.controller.startTimeout(60_000L)
        f.controller.assign(TimeoutTeam.HOME)

        val home = f.controller.usageFor(TimeoutTeam.HOME)
        assertEquals(2, home.used)
        assertEquals(0, home.remaining)
        assertTrue(home.exhausted)
    }

    @Test
    fun `counts follow the current half while whole-game totals stay available`() {
        val f = fixture(mode = MatchMode.TACKLE, allowance = 2)
        // Home uses one timeout in the first half (Q1).
        f.controller.startTimeout(60_000L)
        f.controller.assign(TimeoutTeam.HOME)

        // Move to the second half (Q3): the current-half count resets, the total persists.
        f.period.value = 3
        assertEquals(2, f.controller.currentHalf)
        assertEquals(0, f.controller.usageFor(TimeoutTeam.HOME).used)
        assertEquals(1, f.controller.totalUsed(TimeoutTeam.HOME))
    }

    @Test
    fun `the controller uses the allowance saved with the match`() {
        val f = fixture(allowance = 3)
        assertEquals(3, f.controller.allowance)
        assertEquals(3, f.controller.usageFor(TimeoutTeam.HOME).allowance)
        assertEquals(3, f.controller.usageFor(TimeoutTeam.AWAY).allowance)
    }

    @Test
    fun `flag mode maps the two halves for counting`() {
        val f = fixture(mode = MatchMode.FLAG, allowance = 2)
        f.controller.startTimeout(60_000L)
        f.controller.assign(TimeoutTeam.AWAY)
        assertEquals(1, f.controller.currentHalf)

        f.period.value = 2 // second half
        assertEquals(2, f.controller.currentHalf)
        assertEquals(0, f.controller.usageFor(TimeoutTeam.AWAY).used)
        assertEquals(1, f.controller.totalUsed(TimeoutTeam.AWAY))
    }
}