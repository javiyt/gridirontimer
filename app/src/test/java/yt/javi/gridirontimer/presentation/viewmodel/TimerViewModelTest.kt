package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerViewModelTest {

    @Test
    fun `startTimer creates and starts countdown handle`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)

        viewModel.startTimer(2_000L)
        assertTrue(viewModel.state.value is TimerState.Running)
        assertTrue(scheduler.latest().started)
    }

    @Test
    fun `onTick updates remaining time`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)

        viewModel.startTimer(5_000L)
        scheduler.latest().emitTick(3_000L)

        assertEquals(3_000L, viewModel.time.value)
        assertTrue(viewModel.state.value is TimerState.Running)
    }

    @Test
    fun `finish updates state and time`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)

        viewModel.startTimer(2_000L)
        scheduler.latest().finish()

        assertEquals(0L, viewModel.time.value)
        assertTrue(viewModel.state.value is TimerState.Finished)
    }

    @Test
    fun `pauseTimer sets paused and resumeTimer creates new countdown from remaining`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)
        viewModel.startTimer(5_000L)
        scheduler.latest().emitTick(4_000L)
        scheduler.elapsed = 1_000L

        viewModel.pauseTimer()
        assertTrue(viewModel.state.value is TimerState.Paused)
        assertTrue(scheduler.timers[0].canceled)

        viewModel.resumeTimer()
        assertTrue(viewModel.state.value is TimerState.Running)
        assertEquals(2, scheduler.timers.size)
        assertEquals(4_000L, scheduler.latest().remainingMs)
    }

    @Test
    fun `onTick with zero remaining sets finished state`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)

        viewModel.startTimer(1_000L)
        scheduler.latest().emitTick(0L)

        assertTrue(viewModel.state.value is TimerState.Finished)
    }

    @Test
    fun `resumeTimer when idle cannot create a phantom running clock`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)

        viewModel.resumeTimer()

        assertTrue(viewModel.state.value is TimerState.Idle)
        assertTrue(scheduler.timers.isEmpty())
    }

    @Test
    fun `onCleared cancels running timer`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)
        viewModel.startTimer(5_000L)

        val method = viewModel.javaClass.getDeclaredMethod("onCleared")
        method.isAccessible = true
        method.invoke(viewModel)

        assertTrue(scheduler.latest().canceled)
    }

    @Test
    fun `adjustTime changes a paused clock and keeps it paused`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)
        viewModel.startTimer(5_000L)
        scheduler.latest().emitTick(4_000L)
        scheduler.elapsed = 1_000L
        viewModel.pauseTimer()

        var changes = 0
        viewModel.onChange = { changes++ }

        viewModel.adjustTime(10_000L)
        assertEquals(TimerState.Paused, viewModel.state.value)
        assertEquals(14_000L, viewModel.time.value)
        assertEquals(1, changes)

        // Resuming uses the corrected remaining time.
        viewModel.resumeTimer()
        assertEquals(14_000L, scheduler.latest().remainingMs)
    }

    @Test
    fun `adjustTime clamps at zero and ignores running or finished clocks`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)
        viewModel.startTimer(5_000L)
        scheduler.latest().emitTick(4_000L)
        scheduler.elapsed = 1_000L
        viewModel.pauseTimer()

        viewModel.adjustTime(-60_000L)
        assertEquals(0L, viewModel.time.value)

        viewModel.startTimer(3_000L)
        viewModel.adjustTime(10_000L)
        assertEquals(3_000L, viewModel.time.value)
        assertTrue(viewModel.state.value is TimerState.Running)

        scheduler.latest().finish()
        viewModel.adjustTime(10_000L)
        assertEquals(0L, viewModel.time.value)
        assertTrue(viewModel.state.value is TimerState.Finished)
    }

    @Test
    fun `undoLastAdjustment reverts the last change once and is a no-op when empty`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)
        viewModel.startTimer(5_000L)
        scheduler.latest().emitTick(4_000L)
        scheduler.elapsed = 1_000L
        viewModel.pauseTimer()

        viewModel.undoLastAdjustment()
        assertEquals(4_000L, viewModel.time.value)

        viewModel.adjustTime(10_000L)
        viewModel.adjustTime(1_000L)
        assertEquals(15_000L, viewModel.time.value)

        viewModel.undoLastAdjustment()
        assertEquals(14_000L, viewModel.time.value)
        viewModel.undoLastAdjustment()
        assertEquals(4_000L, viewModel.time.value)
        viewModel.undoLastAdjustment()
        assertEquals(4_000L, viewModel.time.value)
    }

    @Test
    fun `reset clears the undo stack`() {
        val scheduler = FakeCountdownScheduler()
        val viewModel = TimerViewModel(scheduler)
        viewModel.startTimer(5_000L)
        scheduler.latest().emitTick(4_000L)
        scheduler.elapsed = 1_000L
        viewModel.pauseTimer()
        viewModel.adjustTime(10_000L)

        viewModel.reset(5_000L)
        assertEquals(5_000L, viewModel.time.value)
        viewModel.undoLastAdjustment()
        assertEquals(5_000L, viewModel.time.value)
    }
}
