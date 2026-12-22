package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventCaptureTest {

    private fun runningViewModel(scheduler: FakeCountdownScheduler, durationMs: Long = 120_000L) =
        TimerViewModel(scheduler).apply { startTimer(durationMs) }

    @Test
    fun `running clock is read from the deadline so a stale rendered tick is never captured`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = runningViewModel(scheduler)
        // Time advances but no tick is emitted, so the rendered time.value is stale.
        scheduler.elapsed = 2_000L

        val reading = EventCapture.read(viewModel, scheduler, period = 1, capturedAtMs = 50_000L)

        // Exact remaining is deadline - now, not the stale rendered 120_000.
        assertEquals(118_000L, reading.gameClockMs)
        assertTrue(reading.clockRunning)
        assertEquals(1, reading.period)
        assertEquals(50_000L, reading.capturedAtMs)
    }

    @Test
    fun `capture between ticks freezes the instant even after the scheduler moves on`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = runningViewModel(scheduler)
        scheduler.elapsed = 2_000L
        val store = InMemoryMatchHistoryStore()
        val repository = MatchHistoryRepository(store)
        val match = repository.createMatch(MatchMode.TACKLE, 4, startedAtMs = 0L)

        val reading = EventCapture.read(viewModel, scheduler, period = 2, capturedAtMs = 77_000L)
        val event = repository.recordEvent(match.id, MatchEventKind.TIMEOUT, reading)

        // Seconds pass and the clock keeps running, but the event keeps the captured instant.
        scheduler.elapsed = 9_000L
        viewModel.pauseTimer()
        repository.confirmEvent(match.id, event.id)

        val stored = repository.eventsFor(match.id).single()
        assertEquals(118_000L, stored.gameClockMs)
        assertEquals(2, stored.period)
        assertEquals(77_000L, stored.capturedAtMs)
        assertTrue(stored.clockRunning)
        assertEquals(MatchEventStatus.CONFIRMED, stored.status)
    }

    @Test
    fun `stopped clock captures the frozen remaining time and is not running`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = runningViewModel(scheduler)
        scheduler.elapsed = 2_000L
        viewModel.pauseTimer() // freezes at 118_000

        val reading = EventCapture.read(viewModel, scheduler, period = 1, capturedAtMs = 10_000L)

        assertEquals(118_000L, reading.gameClockMs)
        assertFalse(reading.clockRunning)
    }

    @Test
    fun `finished clock captures zero remaining time`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = runningViewModel(scheduler)
        scheduler.latest().finish()

        val reading = EventCapture.read(viewModel, scheduler, period = 4, capturedAtMs = 200_000L)

        assertEquals(0L, reading.gameClockMs)
        assertFalse(reading.clockRunning)
    }

    @Test
    fun `two events at the same stopped clock time stay distinct and ordered`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = runningViewModel(scheduler)
        scheduler.elapsed = 2_000L
        viewModel.pauseTimer()
        val repository = MatchHistoryRepository(InMemoryMatchHistoryStore())
        val match = repository.createMatch(MatchMode.FLAG, 2, startedAtMs = 0L)

        val first = repository.recordEvent(
            match.id, MatchEventKind.TIMEOUT, EventCapture.read(viewModel, scheduler, 1, 10_000L)
        )
        val second = repository.recordEvent(
            match.id, MatchEventKind.TOUCHDOWN, EventCapture.read(viewModel, scheduler, 1, 12_000L)
        )

        assertTrue(first.id != second.id)
        assertEquals(1, first.sequence)
        assertEquals(2, second.sequence)
        assertEquals(first.gameClockMs, second.gameClockMs)
        // eventsFor returns capture order.
        assertEquals(listOf(first.id, second.id), repository.eventsFor(match.id).map { it.id })
    }

    @Test
    fun `a later manual clock adjustment leaves previously captured events intact`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = runningViewModel(scheduler)
        scheduler.elapsed = 2_000L
        viewModel.pauseTimer() // 118_000
        val repository = MatchHistoryRepository(InMemoryMatchHistoryStore())
        val match = repository.createMatch(MatchMode.FLAG, 2, startedAtMs = 0L)

        val event = repository.recordEvent(
            match.id, MatchEventKind.TIMEOUT, EventCapture.read(viewModel, scheduler, 1, 10_000L)
        )

        // Correction (#78) moves the live clock but must not rewrite recorded history.
        viewModel.adjustTime(-5_000L)
        assertEquals(113_000L, viewModel.time.value)

        assertEquals(118_000L, repository.eventsFor(match.id).single { it.id == event.id }.gameClockMs)
    }
}