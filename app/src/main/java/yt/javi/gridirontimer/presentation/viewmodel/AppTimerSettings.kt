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
    // Timeouts allowed per team per half. Flag and Tackle are saved separately and are independent
    // of the timeout clock duration; each half starts fresh with the full allowance (#84).
    var flagTimeoutsPerHalf by mutableStateOf(DEFAULT_TIMEOUTS_PER_HALF)
    var tackleTimeoutsPerHalf by mutableStateOf(DEFAULT_TIMEOUTS_PER_HALF)
    var twoMinuteWarningMs by mutableStateOf(TimerConfigs.Default.twoMinuteWarningStartMs)
    var halftimeDurationMs by mutableStateOf(TimerConfigs.Default.halftimeDurationMs)
    // Battery saver: renders the whole UI in black & white (grayscale).
    var blackAndWhite by mutableStateOf(false)
    // Audible alert amplitude, 0 (muted) to 100 (loudest). Applied to every match beep.
    var alertVolumePercent by mutableStateOf(DEFAULT_ALERT_VOLUME)
    // Alert events muted by the referee; everything else vibrates with its default pattern.
    var mutedAlertEvents by mutableStateOf(setOf<String>())
    // Active clock layout by officiating position (see TimerPreset).
    var presetId by mutableStateOf(TimerPreset.GAME_CLOCK.id)
    // CUSTOM preset configuration; only meaningful while presetId == CUSTOM.
    var customPrimaryIsGameClock by mutableStateOf(true)
    var customPrimaryDurationMs by mutableStateOf(DEFAULT_CUSTOM_CLOCK_MS)
    var customSecondaryKind by mutableStateOf(SecondaryClockKind.PLAY_25_40.id)
    var customSecondaryDurationMs by mutableStateOf(DEFAULT_CUSTOM_CLOCK_MS)
    var customIsFlagGame by mutableStateOf(false)
    // Smart battery management for long games (see BatteryState / BatteryRules).
    // Alert when the battery drops below the 30 / 20 / 10 % thresholds.
    var batteryAlertsEnabled by mutableStateOf(true)
    // Automatically engage power-saving (animations off, pure black) at low battery.
    var autoPowerSaveEnabled by mutableStateOf(true)
    // Animate the UI; disabled here or by power-saving, clocks still run.
    var animationsEnabled by mutableStateOf(true)
    // Render backgrounds pure black for real AMOLED panel power savings.
    var pureBlackAmoled by mutableStateOf(false)

    val activePreset: TimerPreset get() = TimerPreset.fromId(presetId)

    /** The configured per-half timeout allowance for the given game mode. */
    fun timeoutsPerHalfFor(flag: Boolean): Int = if (flag) flagTimeoutsPerHalf else tackleTimeoutsPerHalf

    val customPresetConfig: CustomPresetConfig
        get() = CustomPresetConfig(
            primaryIsGameClock = customPrimaryIsGameClock,
            primaryDurationMs = customPrimaryDurationMs,
            secondary = SecondaryClockKind.fromId(customSecondaryKind),
            secondaryDurationMs = customSecondaryDurationMs,
            isFlagGame = customIsFlagGame
        )

    /** Layout of the active preset, resolved from the current settings. */
    fun currentLayout(): PresetLayout = TimerPresets.layoutFor(activePreset, customPresetConfig)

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
        flagTimeoutsPerHalf = store.getInt(KEY_FLAG_TIMEOUTS, DEFAULT_TIMEOUTS_PER_HALF).coerceAtLeast(0)
        tackleTimeoutsPerHalf = store.getInt(KEY_TACKLE_TIMEOUTS, DEFAULT_TIMEOUTS_PER_HALF).coerceAtLeast(0)
        twoMinuteWarningMs = store.getLong(KEY_WARNING, TimerConfigs.Default.twoMinuteWarningStartMs)
        halftimeDurationMs = store.getLong(KEY_HALFTIME, TimerConfigs.Default.halftimeDurationMs)
        blackAndWhite = store.getBoolean(KEY_BW, false)
        alertVolumePercent = store.getInt(KEY_ALERT_VOLUME, DEFAULT_ALERT_VOLUME).coerceIn(0, 100)
        mutedAlertEvents = store.getStringSet(KEY_MUTED_VIBRATIONS, emptySet())?.toSet() ?: emptySet()
        presetId = store.getString(KEY_PRESET, TimerPreset.GAME_CLOCK.id) ?: TimerPreset.GAME_CLOCK.id
        customPrimaryIsGameClock = store.getBoolean(KEY_CUSTOM_PRIMARY_IS_GAME, true)
        customPrimaryDurationMs = store.getLong(KEY_CUSTOM_PRIMARY_MS, DEFAULT_CUSTOM_CLOCK_MS)
        customSecondaryKind = store.getString(KEY_CUSTOM_SECONDARY_KIND, SecondaryClockKind.PLAY_25_40.id)
            ?: SecondaryClockKind.PLAY_25_40.id
        customSecondaryDurationMs = store.getLong(KEY_CUSTOM_SECONDARY_MS, DEFAULT_CUSTOM_CLOCK_MS)
        customIsFlagGame = store.getBoolean(KEY_CUSTOM_IS_FLAG_GAME, false)
        batteryAlertsEnabled = store.getBoolean(KEY_BATTERY_ALERTS, true)
        autoPowerSaveEnabled = store.getBoolean(KEY_AUTO_POWER_SAVE, true)
        animationsEnabled = store.getBoolean(KEY_ANIMATIONS, true)
        pureBlackAmoled = store.getBoolean(KEY_PURE_BLACK, false)
    }

    /** Persists the current settings; called when the user saves them in Settings. */
    fun save() {
        prefs?.edit {
            putLong(KEY_FLAG, flagGameDurationMs)
            putLong(KEY_TACKLE, tackleGameDurationMs)
            putLong(KEY_TIMEOUT, timeoutDurationMs)
            putInt(KEY_FLAG_TIMEOUTS, flagTimeoutsPerHalf)
            putInt(KEY_TACKLE_TIMEOUTS, tackleTimeoutsPerHalf)
            putLong(KEY_WARNING, twoMinuteWarningMs)
            putLong(KEY_HALFTIME, halftimeDurationMs)
            putBoolean(KEY_BW, blackAndWhite)
            putInt(KEY_ALERT_VOLUME, alertVolumePercent)
            putStringSet(KEY_MUTED_VIBRATIONS, mutedAlertEvents)
            putString(KEY_PRESET, presetId)
            putBoolean(KEY_CUSTOM_PRIMARY_IS_GAME, customPrimaryIsGameClock)
            putLong(KEY_CUSTOM_PRIMARY_MS, customPrimaryDurationMs)
            putString(KEY_CUSTOM_SECONDARY_KIND, customSecondaryKind)
            putLong(KEY_CUSTOM_SECONDARY_MS, customSecondaryDurationMs)
            putBoolean(KEY_CUSTOM_IS_FLAG_GAME, customIsFlagGame)
            putBoolean(KEY_BATTERY_ALERTS, batteryAlertsEnabled)
            putBoolean(KEY_AUTO_POWER_SAVE, autoPowerSaveEnabled)
            putBoolean(KEY_ANIMATIONS, animationsEnabled)
            putBoolean(KEY_PURE_BLACK, pureBlackAmoled)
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
    private const val KEY_FLAG_TIMEOUTS = "flagTimeoutsPerHalf"
    private const val KEY_TACKLE_TIMEOUTS = "tackleTimeoutsPerHalf"
    private const val KEY_WARNING = "twoMinuteWarningMs"
    private const val KEY_HALFTIME = "halftimeDurationMs"
    private const val KEY_BW = "blackAndWhite"
    private const val KEY_MUTED_VIBRATIONS = "mutedAlertEvents"
    private const val KEY_PRESET = "presetId"
    private const val KEY_CUSTOM_PRIMARY_IS_GAME = "customPrimaryIsGame"
    private const val KEY_CUSTOM_PRIMARY_MS = "customPrimaryDurationMs"
    private const val KEY_CUSTOM_SECONDARY_KIND = "customSecondaryKind"
    private const val KEY_CUSTOM_SECONDARY_MS = "customSecondaryDurationMs"
    private const val KEY_CUSTOM_IS_FLAG_GAME = "customIsFlagGame"
    private const val KEY_BATTERY_ALERTS = "batteryAlertsEnabled"
    private const val KEY_AUTO_POWER_SAVE = "autoPowerSaveEnabled"
    private const val KEY_ANIMATIONS = "animationsEnabled"
    private const val KEY_PURE_BLACK = "pureBlackAmoled"
    private const val KEY_ALERT_VOLUME = "alertVolumePercent"
    private const val DEFAULT_ALERT_VOLUME = 100
    private const val DEFAULT_TACKLE_GAME_MS = 12L * 60L * 1_000L
}