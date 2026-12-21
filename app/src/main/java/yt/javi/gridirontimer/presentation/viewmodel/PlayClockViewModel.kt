package yt.javi.gridirontimer.presentation.viewmodel

class PlayClockViewModel(
    countdownScheduler: CountdownScheduler = AndroidCountdownScheduler(),
    timerConfig: TimerConfig = TimerConfigs.Default
) : TimerViewModel(countdownScheduler, timerConfig) {
    fun cancelTimer() = reset(0L)
    fun stopAndReset(duration: Long) = reset(duration)
}
