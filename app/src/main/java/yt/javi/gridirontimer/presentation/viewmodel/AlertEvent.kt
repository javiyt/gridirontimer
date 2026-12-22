package yt.javi.gridirontimer.presentation.viewmodel

import androidx.annotation.StringRes
import yt.javi.gridirontimer.R

/**
 * Match events that produce a vibration, so the referee can tell what is happening by feel
 * alone. [pulses] is the number of buzzes and [pulseMs] the length of each buzz, encoding the
 * default pattern of the alert table (short = 220 ms, medium = 250 ms, long = 600 ms).
 * Every event can be muted individually from Settings.
 */
enum class AlertEvent(val pulses: Int, val pulseMs: Long, @StringRes val labelRes: Int) {
    /** Game clock starts: one short. */
    CLOCK_START(1, 220L, R.string.vib_clock_start),
    /** Game clock stopped by the referee: two shorts. */
    CLOCK_STOP(2, 220L, R.string.vib_clock_stop),
    /** Two-minute warning window: five shorts. */
    TWO_MINUTE(5, 220L, R.string.vib_two_minute),
    /** Ten seconds left on the game clock: one medium. */
    PLAY_TEN_SECONDS(1, 250L, R.string.vib_play_ten),
    /** Last five seconds of the game clock: one short per second. */
    PLAY_LAST_FIVE(1, 220L, R.string.vib_play_last_five),
    /** Play clock (25/40 s) reached zero: one long. */
    PLAY_CLOCK_END(1, 600L, R.string.vib_play_clock_end),
    /** Seven-second clock reached zero: three shorts. */
    SEVEN_SECOND_END(3, 220L, R.string.vib_seven_end),
    /** Timeout reached zero: two longs. */
    TIMEOUT_END(2, 600L, R.string.vib_timeout_end),
    /** Period (quarter/half) clock reached zero: three longs. */
    PERIOD_END(3, 600L, R.string.vib_period_end),
    /** Play clock warning tick at its 10 s mark: one short. */
    PLAY_TICK(1, 220L, R.string.vib_play_tick),
    /** Timeout warning ticks at its 10 s / 5 s marks: two shorts. */
    TIMEOUT_TICK(2, 220L, R.string.vib_timeout_tick),
    /** Battery dropped below a 30 / 20 / 10 % threshold: three mediums. */
    BATTERY_LOW(3, 250L, R.string.vib_battery_low)
}