package yt.javi.gridirontimer.presentation.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An absolute elapsedRealtime deadline while running, frozen milliseconds otherwise. */
internal data class ClockSnapshot(val state: TimerState, val valueMs: Long, val presetMs: Long? = null)

open class TimerViewModel(
    private val countdownScheduler: CountdownScheduler = AndroidCountdownScheduler(),
    protected val timerConfig: TimerConfig = TimerConfigs.Default
) : ViewModel() {
    private val _state = MutableStateFlow<TimerState>(TimerState.Idle)
    val state = _state.asStateFlow()
    private val _time = MutableStateFlow(0L)
    val time = _time.asStateFlow()
    private val _presetDuration = MutableStateFlow<Long?>(null)
    val presetDuration = _presetDuration.asStateFlow()

    private var timer: CountdownHandle? = null
    private var deadline = 0L
    // Snapshots of the time before each manual adjustment, most recent last, for undo.
    private val undoStack = ArrayDeque<Long>()
    internal var onChange: () -> Unit = {}
    internal var onTick: (Long) -> Unit = {}
    internal var onFinish: () -> Unit = {}
    // Start/stop notifications for the alert dispatcher (game clock only is wired by Match).
    internal var onStarted: () -> Unit = {}
    internal var onStopped: () -> Unit = {}

    fun startTimer(duration: Long) {
        _presetDuration.value = duration
        runUntil(countdownScheduler.now() + duration)
        onChange()
        if (state.value == TimerState.Running) onStarted()
    }

    private fun runUntil(end: Long) {
        cancel()
        deadline = end
        val remaining = remainingMs()
        if (remaining == 0L) {
            setStopped(TimerState.Finished, 0)
            return
        }
        _time.value = remaining
        _state.value = TimerState.Running
        timer = countdownScheduler.create(remaining, timerConfig.tickIntervalMs, onTick = { ms ->
            if (ms <= 0) finish() else {
                _time.value = ms
                onTick(ms)
            }
        }, onFinish = ::finish)
        timer?.start()
    }

    private fun finish() {
        if (state.value != TimerState.Running) return
        setStopped(TimerState.Finished, 0)
        onChange()
        onFinish()
    }

    fun pauseTimer() {
        if (state.value != TimerState.Running) return
        val remaining = remainingMs()
        if (remaining == 0L) return finish()
        setStopped(TimerState.Paused, remaining)
        onChange()
        onStopped()
    }

    fun resumeTimer() {
        if (state.value != TimerState.Paused) return
        if (time.value == 0L) {
            // A clock corrected down to zero ends the period on resume, like any other
            // expiry: notify so the match can hand off to the next period.
            setStopped(TimerState.Finished, 0)
            onChange()
            onFinish()
            return
        }
        runUntil(countdownScheduler.now() + time.value)
        onChange()
        if (state.value == TimerState.Running) onStarted()
    }

    internal fun reset(duration: Long) {
        _presetDuration.value = null
        undoStack.clear()
        setStopped(TimerState.Idle, duration)
        onChange()
    }

    /**
     * Manual correction of a stopped clock: adds [deltaMs] to the remaining time, clamped at
     * zero. Only allowed while paused or idle so a running or finished clock is never touched.
     * Each accepted change is pushed onto the undo stack for [undoLastAdjustment].
     */
    fun adjustTime(deltaMs: Long) {
        val state = state.value
        if (state != TimerState.Paused && state != TimerState.Idle) return
        val before = time.value
        val after = (before + deltaMs).coerceAtLeast(0L)
        if (after == before) return
        undoStack.addLast(before)
        setStopped(state, after)
        onChange()
    }

    /** Reverts the most recent manual adjustment, if any. */
    fun undoLastAdjustment() {
        val before = undoStack.removeLastOrNull() ?: return
        setStopped(state.value, before)
        onChange()
    }

    private fun remainingMs() = (deadline - countdownScheduler.now()).coerceAtLeast(0L)

    internal fun snapshot() = ClockSnapshot(
        state.value, if (state.value == TimerState.Running) deadline else time.value, presetDuration.value
    )

    internal fun restore(clock: ClockSnapshot) {
        undoStack.clear()
        _presetDuration.value = clock.presetMs
        if (clock.state == TimerState.Running) runUntil(clock.valueMs)
        else setStopped(clock.state, clock.valueMs)
    }

    private fun setStopped(state: TimerState, ms: Long) {
        cancel()
        _time.value = ms
        _state.value = state
    }

    internal fun cancel() {
        timer?.cancel()
        timer = null
    }

    override fun onCleared() = cancel()
}
