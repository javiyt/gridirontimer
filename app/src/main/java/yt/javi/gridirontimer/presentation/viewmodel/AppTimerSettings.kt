package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

object AppTimerSettings {
    var flagGameDurationMs by mutableStateOf(TimerConfigs.Default.flagGameDurationMs)
    var tackleGameDurationMs by mutableStateOf(DEFAULT_TACKLE_GAME_MS)
    var timeoutDurationMs by mutableStateOf(TimerConfigs.Default.timeoutDurationMs)
    var twoMinuteWarningMs by mutableStateOf(TimerConfigs.Default.twoMinuteWarningStartMs)
    var halftimeDurationMs by mutableStateOf(TimerConfigs.Default.halftimeDurationMs)
    // Battery saver: renders the whole UI in black & white (grayscale).
    var blackAndWhite by mutableStateOf(false)
    // Audible alert amplitude, 0 (muted) to 100 (loudest). Applied to every match beep.
    var alertVolumePercent by mutableStateOf(DEFAULT_ALERT_VOLUME)
    // Alert events muted by the referee; everything else vibrates with its default pattern.
    var mutedAlertEvents by mutableStateOf(setOf<String>())

    fun isVibrationEnabled(event: AlertEvent) = event.name !in mutedAlertEvents

    private var prefs: SharedPreferences? = null

    /**
     * Loads previously saved settings. Invoked once from [android.app.Application.onCreate] so the
     * configured durations survive process restarts. Wear OS reclaims background processes, which
     * previously reset these in-memory values back to the defaults in the middle of a game.
     */
    fun init(context: Context) {
        val store = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = store
        flagGameDurationMs = store.getLong(KEY_FLAG, TimerConfigs.Default.flagGameDurationMs)
        tackleGameDurationMs = store.getLong(KEY_TACKLE, DEFAULT_TACKLE_GAME_MS)
        timeoutDurationMs = store.getLong(KEY_TIMEOUT, TimerConfigs.Default.timeoutDurationMs)
        twoMinuteWarningMs = store.getLong(KEY_WARNING, TimerConfigs.Default.twoMinuteWarningStartMs)
        halftimeDurationMs = store.getLong(KEY_HALFTIME, TimerConfigs.Default.halftimeDurationMs)
        blackAndWhite = store.getBoolean(KEY_BW, false)
        alertVolumePercent = store.getInt(KEY_ALERT_VOLUME, DEFAULT_ALERT_VOLUME).coerceIn(0, 100)
        mutedAlertEvents = store.getStringSet(KEY_MUTED_VIBRATIONS, emptySet())?.toSet() ?: emptySet()
    }

    /** Persists the current settings; called when the user saves them in Settings. */
    fun save() {
        prefs?.edit {
            putLong(KEY_FLAG, flagGameDurationMs)
            putLong(KEY_TACKLE, tackleGameDurationMs)
            putLong(KEY_TIMEOUT, timeoutDurationMs)
            putLong(KEY_WARNING, twoMinuteWarningMs)
            putLong(KEY_HALFTIME, halftimeDurationMs)
            putBoolean(KEY_BW, blackAndWhite)
            putInt(KEY_ALERT_VOLUME, alertVolumePercent)
            putStringSet(KEY_MUTED_VIBRATIONS, mutedAlertEvents)
        }
    }

    fun asTimerConfig(): TimerConfig = TimerConfigs.Default.copy(
        flagGameDurationMs = flagGameDurationMs,
        timeoutDurationMs = timeoutDurationMs,
        halftimeDurationMs = halftimeDurationMs,
        twoMinuteWarningStartMs = twoMinuteWarningMs,
        twoMinuteWarningEndMs = twoMinuteWarningMs - 5_000L
    )

    private const val PREFS_NAME = "timer_settings_v1"
    private const val KEY_FLAG = "flagGameDurationMs"
    private const val KEY_TACKLE = "tackleGameDurationMs"
    private const val KEY_TIMEOUT = "timeoutDurationMs"
    private const val KEY_WARNING = "twoMinuteWarningMs"
    private const val KEY_HALFTIME = "halftimeDurationMs"
    private const val KEY_BW = "blackAndWhite"
    private const val KEY_MUTED_VIBRATIONS = "mutedAlertEvents"
    private const val KEY_ALERT_VOLUME = "alertVolumePercent"
    private const val DEFAULT_ALERT_VOLUME = 100
    private const val DEFAULT_TACKLE_GAME_MS = 12L * 60L * 1_000L
}