package yt.javi.gridirontimer.presentation.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchdownControllerTest {
    private val scheduler = FakeCountdownScheduler()

    private class Fixture(
        val controller: TouchdownController,
        val history: MatchHistoryRepository,
        val matchId: String,
        val game: TimerViewModel,
        val period: MutableStateFlow<Int>,
    )

    private fun fixture(
        mode: MatchMode = MatchMode.TACKLE,
        period: Int = 1,
        gameDurationMs: Long = 120_000L,
        twoMinuteWarningStartMs: Long = 120_000L,
    ): Fixture {
        val history = MatchHistoryRepository(InMemoryMatchHistoryStore())
        val record = history.createMatch(mode, if (mode == MatchMode.FLAG) 2 else 4, 0L)
        val game = TimerViewModel(scheduler).apply { startTimer(gameDurationMs) }
        val periodFlow = MutableStateFlow(period)
        val controller = TouchdownController(
            history, record.id, mode, twoMinuteWarningStartMs, game, periodFlow, scheduler
        ) { 5_000L }
        return Fixture(controller, history, record.id, game, periodFlow)
    }

    @Test
    fun `recordTouchdown captures the clock and period at the tap, opens a pending draft and pauses for tackle`() {
        val f = fixture()
        scheduler.elapsed = 2_000L // no tick emitted, so the rendered time is stale

        val event = f.controller.recordTouchdown()

        // Captured from the deadline, not the stale rendered 120_000.
        assertEquals(118_000L, event.gameClockMs)
        assertEquals(1, event.period)
        assertTrue(event.clockRunning)
        assertEquals(5_000L, event.capturedAtMs)
        assertEquals(MatchEventStatus.PENDING, event.status)
        assertEquals(MatchEventKind.TOUCHDOWN, event.kind)

        // Tackle always pauses the game clock on a touchdown.
        assertEquals(TimerState.Paused, f.game.state.value)
        assertEquals(1, f.controller.revision)
        assertNotNull(f.controller.openTouchdown())
    }

    @Test
    fun `a repeated tap returns the same draft and never duplicates the score`() {
        val f = fixture()

        val first = f.controller.recordTouchdown()
        val second = f.controller.recordTouchdown()

        assertEquals(first.id, second.id)
        assertEquals(first.capturedAtMs, second.capturedAtMs)
        assertEquals(1, f.history.eventsFor(f.matchId).size)
        assertEquals(1, f.controller.revision) // the repeat tap did not bump it again
    }

    @Test
    fun `confirm preserves the captured instant, period and sequence and adds six points once`() {
        val f = fixture()
        val event = f.controller.recordTouchdown()

        assertTrue(f.controller.confirm(TimeoutTeam.HOME, 0)) // jersey 0 is a valid value

        val stored = f.history.eventsFor(f.matchId).single()
        assertEquals(MatchEventStatus.CONFIRMED, stored.status)
        assertEquals("home", stored.values[EVENT_VALUE_TEAM])
        assertEquals("0", stored.values[TouchdownRules.EVENT_VALUE_JERSEY])
        // The original captured instant, period and sequence are preserved.
        assertEquals(event.period, stored.period)
        assertEquals(event.gameClockMs, stored.gameClockMs)
        assertEquals(event.capturedAtMs, stored.capturedAtMs)
        assertEquals(event.sequence, stored.sequence)
        assertEquals(2, f.controller.revision)
        assertNull(f.controller.openTouchdown())

        assertEquals(6, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.AWAY))
    }

    @Test
    fun `cancel closes the draft and adds no points`() {
        val f = fixture()
        f.controller.recordTouchdown()

        f.controller.cancel()

        assertEquals(MatchEventStatus.VOIDED, f.history.eventsFor(f.matchId).single().status)
        assertNull(f.controller.openTouchdown())
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.AWAY))
        assertEquals(2, f.controller.revision)
    }

    @Test
    fun `confirm and cancel are no-ops when no draft is open`() {
        val f = fixture()
        assertFalse(f.controller.confirm(TimeoutTeam.HOME, 1))
        f.controller.cancel() // must not throw
        assertEquals(0, f.history.eventsFor(f.matchId).size)
    }

    @Test
    fun `each confirmed touchdown adds six points exactly once`() {
        val f = fixture()
        f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(6, f.controller.scoreFor(TimeoutTeam.HOME))

        f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(12, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(2, f.history.countedEvents(f.matchId).size)
    }

    @Test
    fun `tackle never restarts an already paused clock`() {
        val f = fixture()
        f.game.pauseTimer() // the official had paused the clock before the score
        assertEquals(TimerState.Paused, f.game.state.value)

        val event = f.controller.recordTouchdown()

        assertFalse(event.clockRunning)
        // The clock stays paused; the touchdown never restarts it.
        assertEquals(TimerState.Paused, f.game.state.value)
    }

    @Test
    fun `flag keeps the clock running above the two-minute threshold`() {
        // An 8:00 half with a 2:00 threshold: a touchdown at 8:00 leaves the clock running.
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 480_000L)

        val event = f.controller.recordTouchdown()

        assertTrue(event.clockRunning)
        assertEquals(480_000L, event.gameClockMs)
        assertEquals(TimerState.Running, f.game.state.value)
    }

    @Test
    fun `flag pauses the clock at or below the two-minute threshold`() {
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 480_000L)
        scheduler.elapsed = 390_000L // 01:30 left -> at/below the 02:00 threshold

        val event = f.controller.recordTouchdown()

        assertTrue(event.clockRunning) // captured as running at the instant of the tap
        assertEquals(90_000L, event.gameClockMs)
        // The policy paused it from the captured snapshot.
        assertEquals(TimerState.Paused, f.game.state.value)
    }

    @Test
    fun `a touchdown on the last play keeps its original period and instant after confirmation`() {
        val f = fixture(mode = MatchMode.FLAG, period = 2, gameDurationMs = 480_000L)
        f.controller.recordTouchdown() // captured running at 8:00 in the second half

        // The clock runs out and the period moves before the official confirms; the draft must not.
        scheduler.elapsed = 480_000L
        f.period.value = 1

        assertTrue(f.controller.confirm(TimeoutTeam.HOME, 8))

        val stored = f.history.eventsFor(f.matchId).single()
        assertEquals(2, stored.period) // the original period, not the changed one
        assertEquals(480_000L, stored.gameClockMs) // the tap-time clock, not 00:00
        assertEquals(5_000L, stored.capturedAtMs)
    }

    @Test
    fun `pendingTryTarget exposes the most recent confirmed touchdown`() {
        val f = fixture()
        assertNull(f.controller.pendingTryTarget())

        val first = f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(first.id, f.controller.pendingTryTarget()?.id)

        val second = f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.AWAY, 21)
        assertEquals(second.id, f.controller.pendingTryTarget()?.id) // highest sequence
    }

    @Test
    fun `process recreation keeps the open draft without duplicating it`() {
        val store = InMemoryMatchHistoryStore()
        val history = MatchHistoryRepository(store)
        val record = history.createMatch(MatchMode.TACKLE, 4, 0L)
        val game = TimerViewModel(scheduler).apply { startTimer(120_000L) }
        val period = MutableStateFlow(1)
        val first = TouchdownController(
            history, record.id, MatchMode.TACKLE, 120_000L, game, period, scheduler
        ) { 5_000L }
        val captured = first.recordTouchdown()

        // Process death: a brand new repository and controller over the same durable store.
        val restoredHistory = MatchHistoryRepository(store)
        val restoredGame = TimerViewModel(scheduler).apply { startTimer(120_000L) }
        val restored = TouchdownController(
            restoredHistory, record.id, MatchMode.TACKLE, 120_000L, restoredGame, period, scheduler
        ) { 9_000L }

        val open = restored.openTouchdown()
        assertNotNull(open)
        assertEquals(captured.id, open!!.id)
        assertEquals(1, restoredHistory.eventsFor(record.id).size)
        assertTrue(restored.confirm(TimeoutTeam.HOME, 8))
        assertEquals(6, restored.scoreFor(TimeoutTeam.HOME))
    }
}