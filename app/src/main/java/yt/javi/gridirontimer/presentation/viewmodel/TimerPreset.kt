package yt.javi.gridirontimer.presentation.viewmodel

import yt.javi.gridirontimer.R

/**
 * Clock layouts by officiating position. Each preset decides which clock takes the
 * primary display and what the secondary controls are, independently of the game
 * type (flag vs tackle) selected on the main screen.
 */
enum class TimerPreset(val id: String, val labelRes: Int) {
    /** Primary: game time. Secondary: 25/40 seconds play clock. */
    GAME_CLOCK("game_clock", R.string.preset_game_clock),

    /** Primary: 25/40 seconds play clock. Secondary: game time. */
    PLAY_CLOCK("play_clock", R.string.preset_play_clock),

    /** Primary: game time. Secondary: 25/7 seconds play clock. */
    FLAG_FOOTBALL("flag_football", R.string.preset_flag_football),

    /** Primary: 25/40 seconds play clock. No secondary clock. */
    PLAY_CLOCK_ONLY("play_clock_only", R.string.preset_play_clock_only),

    /** Both clocks configurable by the user. */
    CUSTOM("custom", R.string.preset_custom);

    companion object {
        /** Unknown or missing ids fall back to the default layout. */
        fun fromId(id: String?): TimerPreset = entries.firstOrNull { it.id == id } ?: GAME_CLOCK
    }
}

/** The secondary clock shown under the primary display. */
enum class SecondaryClockKind(val id: String) {
    PLAY_25_40("play_25_40"),
    PLAY_25_7("play_25_7"),
    GAME("game"),
    NONE("none");

    companion object {
        fun fromId(id: String?): SecondaryClockKind = entries.firstOrNull { it.id == id } ?: NONE
    }
}

/**
 * User configuration of the [TimerPreset.CUSTOM] preset: which clock is primary and
 * for how long, which clock is secondary and (for a game-time secondary) its duration,
 * plus the period structure of the match started with it.
 */
data class CustomPresetConfig(
    val primaryIsGameClock: Boolean = true,
    val primaryDurationMs: Long = DEFAULT_CUSTOM_CLOCK_MS,
    val secondary: SecondaryClockKind = SecondaryClockKind.PLAY_25_40,
    val secondaryDurationMs: Long = DEFAULT_CUSTOM_CLOCK_MS,
    val isFlagGame: Boolean = false
)

const val DEFAULT_CUSTOM_CLOCK_MS = 12L * 60L * 1_000L

/**
 * Resolved layout of a preset: which clock takes the primary display, what the
 * secondary controls are and the initial duration of each clock.
 *
 * A duration of 0 means "inherit": for a game-time primary clock the match duration
 * decides, and for a play-clock primary the default follows the game mode
 * (25 s in flag, 40 s in tackle).
 */
data class PresetLayout(
    val primaryIsGameClock: Boolean,
    val secondary: SecondaryClockKind,
    val primaryDurationMs: Long = 0L,
    val secondaryDurationMs: Long = 0L
) {
    /**
     * Idle duration of a play-clock primary display: an explicit configured length wins,
     * otherwise the mode default (25 s in flag, 40 s in tackle).
     */
    fun playIdleDurationMs(isFlagMode: Boolean, config: TimerConfig): Long =
        primaryDurationMs.takeIf { it > 0L }
            ?: if (isFlagMode) config.flagPlayClockMs else config.tacklePlayClock40Ms
}

/** Pure config → layout resolution, unit-testable without Android dependencies. */
object TimerPresets {
    fun layoutFor(
        preset: TimerPreset,
        custom: CustomPresetConfig = CustomPresetConfig()
    ): PresetLayout = when (preset) {
        TimerPreset.GAME_CLOCK -> PresetLayout(
            primaryIsGameClock = true,
            secondary = SecondaryClockKind.PLAY_25_40
        )
        TimerPreset.FLAG_FOOTBALL -> PresetLayout(
            primaryIsGameClock = true,
            secondary = SecondaryClockKind.PLAY_25_7
        )
        TimerPreset.PLAY_CLOCK -> PresetLayout(
            primaryIsGameClock = false,
            secondary = SecondaryClockKind.GAME
        )
        TimerPreset.PLAY_CLOCK_ONLY -> PresetLayout(
            primaryIsGameClock = false,
            secondary = SecondaryClockKind.NONE
        )
        TimerPreset.CUSTOM -> PresetLayout(
            primaryIsGameClock = custom.primaryIsGameClock,
            secondary = custom.secondary,
            primaryDurationMs = custom.primaryDurationMs,
            secondaryDurationMs = custom.secondaryDurationMs
        )
    }

    /**
     * Duration and game type of the match started with the CUSTOM preset from the
     * main screen: the configured primary clock when it is a game-time clock, the
     * configured secondary game clock when the primary is a play clock, otherwise
     * the tackle game duration (the hidden period clock still needs a length).
     */
    fun customMatchStart(
        custom: CustomPresetConfig,
        tackleDurationMs: Long
    ): Pair<Long, Boolean> {
        val duration = when {
            custom.primaryIsGameClock -> custom.primaryDurationMs
            custom.secondary == SecondaryClockKind.GAME -> custom.secondaryDurationMs
            else -> tackleDurationMs
        }
        return duration to custom.isFlagGame
    }
}