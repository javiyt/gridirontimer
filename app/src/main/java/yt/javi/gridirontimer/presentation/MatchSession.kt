package yt.javi.gridirontimer.presentation

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import yt.javi.gridirontimer.presentation.viewmodel.AndroidCountdownScheduler
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.ClockSnapshot
import yt.javi.gridirontimer.presentation.viewmodel.CountdownScheduler
import yt.javi.gridirontimer.presentation.viewmodel.PlayClockViewModel
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutViewModel
import yt.javi.gridirontimer.presentation.viewmodel.TimerConfig
import yt.javi.gridirontimer.presentation.viewmodel.TimerRules
import yt.javi.gridirontimer.presentation.viewmodel.TimerState
import yt.javi.gridirontimer.presentation.viewmodel.TimerUtils
import yt.javi.gridirontimer.presentation.viewmodel.TimerViewModel
import yt.javi.gridirontimer.presentation.views.TimerScreenViewModels

class TimerApplication : Application() {
    internal val sessions by lazy { MatchSessions(this) }
}

internal class Match(
    val duration: Long,
    val flag: Boolean,
    val config: TimerConfig,
    scheduler: CountdownScheduler
) {
    val game = TimerViewModel(scheduler, config)
    val play = PlayClockViewModel(scheduler, config)
    val seven = PlayClockViewModel(scheduler, config)
    val timeout = TimeoutViewModel(scheduler, config)
    val clocks = mapOf("game" to game, "play" to play, "seven" to seven, "timeout" to timeout)
    val models = TimerScreenViewModels(game, play, seven, timeout)
    val running get() = clocks.values.any { it.state.value == TimerState.Running }
    val complete get() = game.state.value == TimerState.Finished && !running &&
        clocks.values.none { it.state.value == TimerState.Paused }

    // Alerts belong to the match, including while the Activity is stopped or in ambient mode.
    fun alerts(vibrate: (Int) -> Unit) {
        game.onTick = { ms ->
            when {
                ms in config.twoMinuteWarningEndMs..config.twoMinuteWarningStartMs -> vibrate(5)
                ms <= config.playClockWarningMs -> vibrate(1)
            }
        }
        play.onTick = { if (TimerRules.shouldVibratePlayClockWarning(it, play.state.value, config)) vibrate(1) }
        timeout.onTick = { if (TimerRules.shouldVibrateTimeoutWarning(it, timeout.state.value, config)) vibrate(2) }
        timeout.onFinish = { vibrate(3) }
        seven.onFinish = { if (flag) vibrate(3) }
    }
}

/** Main thread only. Activity and sticky service share exactly one set of clocks per process. */
internal class MatchSessions(
    context: Context,
    private val scheduler: CountdownScheduler = AndroidCountdownScheduler(),
    private val boot: Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1),
    private val wallTime: () -> Long = System::currentTimeMillis
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("active_match_v1", Context.MODE_PRIVATE)
    var current by mutableStateOf<Match?>(null)
        private set
    var onServiceUpdate: (() -> Unit)? = null
    var editingSettings = false
        set(value) {
            field = value
            if (current == null) onServiceUpdate?.invoke()
        }

    val idle get() = current == null && !editingSettings

    init {
        if (prefs.contains("duration")) {
            val config = AppTimerSettings.asTimerConfig().copy(
                timeoutDurationMs = prefs.getLong("timeoutMs", 60_000),
                twoMinuteWarningStartMs = prefs.getLong("warning", 120_000),
                twoMinuteWarningEndMs = prefs.getLong("warningEnd", 115_000)
            )
            val match = Match(prefs.getLong("duration", 0), prefs.getBoolean("flag", false), config, scheduler)
            // elapsedRealtime resets on reboot. Only then fall back to the wall-clock delta.
            val offset = if (boot == prefs.getInt("boot", -1)) 0L else {
                scheduler.now() - prefs.getLong("elapsed", 0) -
                    (wallTime() - prefs.getLong("wall", 0)).coerceAtLeast(0)
            }
            match.clocks.forEach { (key, clock) -> clock.restore(readClock(key, offset)) }
            attach(match)
        }
    }

    fun begin(duration: Long, flag: Boolean) {
        if (current == null) attach(Match(duration, flag, AppTimerSettings.asTimerConfig(), scheduler))
    }

    private fun attach(match: Match) {
        current = match
        match.alerts { TimerUtils.vibrate(app, it) }
        match.clocks.values.forEach { clock ->
            clock.onChange = { if (current === match) save(match) }
        }
        save(match)
    }

    fun end() {
        current?.clocks?.values?.forEach { it.cancel() }
        current = null
        prefs.edit { clear() }
        onServiceUpdate?.invoke()
    }

    // One edit per transition, never per tick. Saving the deadline avoids accumulating rounding errors.
    private fun save(match: Match) {
        if (match.complete) return end()
        prefs.edit {
            putLong("duration", match.duration)
            putBoolean("flag", match.flag)
            putLong("timeoutMs", match.config.timeoutDurationMs)
            putLong("warning", match.config.twoMinuteWarningStartMs)
            putLong("warningEnd", match.config.twoMinuteWarningEndMs)
            putInt("boot", boot)
            putLong("elapsed", scheduler.now())
            putLong("wall", wallTime())
            match.clocks.forEach { (key, clock) -> writeClock(key, clock.snapshot()) }
        }
        onServiceUpdate?.invoke()
    }

    private fun SharedPreferences.Editor.writeClock(key: String, clock: ClockSnapshot) {
        val state = when (clock.state) {
            TimerState.Running -> "running"
            TimerState.Paused -> "paused"
            TimerState.Finished -> "finished"
            TimerState.Idle -> "idle"
        }
        putString(key, state).putLong("$key.value", clock.valueMs).putLong("$key.preset", clock.presetMs ?: 0L)
    }

    private fun readClock(key: String, offset: Long): ClockSnapshot {
        val state = when (prefs.getString(key, null)) {
            "running" -> TimerState.Running
            "paused" -> TimerState.Paused
            "finished" -> TimerState.Finished
            else -> TimerState.Idle
        }
        val value = prefs.getLong("$key.value", 0) + if (state == TimerState.Running) offset else 0L
        return ClockSnapshot(state, value, prefs.getLong("$key.preset", 0).takeIf { it > 0 })
    }
}
