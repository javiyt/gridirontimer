package yt.javi.gridirontimer.presentation.viewmodel

class TimeoutViewModel(
    countdownScheduler: CountdownScheduler = AndroidCountdownScheduler(),
    timerConfig: TimerConfig = TimerConfigs.Default
) : TimerViewModel(countdownScheduler, timerConfig) {
    fun startTimer() = startTimer(timerConfig.timeoutDurationMs)

    fun stopTimer() {
        if (state.value == TimerState.Running || state.value == TimerState.Paused) reset(0L)
    }
}
