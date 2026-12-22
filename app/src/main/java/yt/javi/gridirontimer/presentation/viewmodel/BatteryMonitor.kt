package yt.javi.gridirontimer.presentation.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A single battery observation fed to [BatteryMonitor]. */
data class BatteryReading(val levelPercent: Int, val charging: Boolean, val timeMs: Long)

/**
 * Tracks the watch battery for long games. Exposes the charge level, an observed-consumption
 * runtime estimate and the automatic power-saving decision as Compose state, and fires a
 * low-battery alert each time a [BatteryRules.ALERT_THRESHOLDS] threshold is crossed while
 * discharging.
 *
 * All policy lives in [BatteryRules] and [BatteryEstimator]; this class only holds state and
 * routes the alert callback (wired to [TimerUtils.alert] by [BatteryState]), which keeps it
 * unit-testable without any Android APIs.
 */
class BatteryMonitor(private val onAlert: (AlertEvent) -> Unit) {

    private val estimator = BatteryEstimator()

    /** Last observed charge percentage, or [UNREAD] before the first reading arrives. */
    var levelPercent by mutableStateOf(UNREAD)
        private set

    /** Whether the watch is currently charging or fully charged. */
    var charging by mutableStateOf(false)
        private set

    /** Estimated minutes of runtime left, or null while charging / not enough data yet. */
    var estimatedMinutesRemaining by mutableStateOf<Int?>(null)
        private set

    /** Whether automatic power-saving is currently engaged (see [BatteryRules]). */
    var powerSaveActive by mutableStateOf(false)
        private set

    private var lastLevel = UNREAD

    /** Feeds one battery observation. Called from the system battery broadcast and from tests. */
    fun onReading(reading: BatteryReading) {
        levelPercent = reading.levelPercent
        charging = reading.charging

        estimator.record(reading.timeMs, reading.levelPercent)
        estimatedMinutesRemaining =
            if (reading.charging) null else estimator.estimateRemainingMinutes(reading.levelPercent)

        // Alert only on a genuine downward crossing while discharging and when enabled.
        if (!reading.charging &&
            lastLevel in 0..100 &&
            AppTimerSettings.batteryAlertsEnabled &&
            BatteryRules.crossedAlertThresholds(lastLevel, reading.levelPercent).isNotEmpty()
        ) {
            onAlert(AlertEvent.BATTERY_LOW)
        }
        lastLevel = reading.levelPercent

        powerSaveActive = BatteryRules.shouldUsePowerSave(
            reading.levelPercent,
            reading.charging,
            AppTimerSettings.autoPowerSaveEnabled
        )
    }

    /** Clears accumulated samples and state (used between tests and on stop). */
    fun reset() {
        estimator.reset()
        levelPercent = UNREAD
        lastLevel = UNREAD
        charging = false
        estimatedMinutesRemaining = null
        powerSaveActive = false
    }

    companion object {
        /** Sentinel for "no battery reading yet". */
        const val UNREAD = -1
    }
}