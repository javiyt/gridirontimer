package yt.javi.gridirontimer.presentation.viewmodel

/**
 * Pure battery policy for long games: low-battery alert thresholds, the automatic
 * power-saving decision and remaining-runtime estimation. Deliberately free of Android
 * APIs so every rule is unit-testable; the Android wiring lives in [BatteryState].
 */
object BatteryRules {

    /**
     * Battery percentages (descending) that fire a low-battery alert when the level drops
     * below them while discharging. Each threshold alerts once per crossing.
     */
    val ALERT_THRESHOLDS = listOf(30, 20, 10)

    /** Automatic power-saving engages at or below this percentage while discharging. */
    const val POWER_SAVE_THRESHOLD = 30

    /**
     * Alert thresholds crossed downward between [previousLevel] and [currentLevel]. An alert fires
     * the first time the level *reaches* a threshold from above (e.g. dropping to 30%) and does
     * not re-fire while the level stays at or below it, so a rising (charging) level never alerts
     * and a level that skips several thresholds (e.g. 35 -> 8) reports all of them. The very first
     * reading (previous = [BatteryMonitor.UNREAD]) never alerts, so opening the app on a low
     * battery stays quiet; subsequent crossings still alert.
     */
    fun crossedAlertThresholds(previousLevel: Int, currentLevel: Int): List<Int> =
        if (currentLevel >= previousLevel) emptyList()
        else ALERT_THRESHOLDS.filter { previousLevel > it && currentLevel <= it }

    /**
     * Whether automatic power-saving should be active: the user enabled it, the watch is
     * discharging, and the level has reached [POWER_SAVE_THRESHOLD] or below. Charging or a
     * healthier battery never engages it.
     */
    fun shouldUsePowerSave(level: Int, charging: Boolean, userEnabled: Boolean): Boolean =
        userEnabled && !charging && level in 0..POWER_SAVE_THRESHOLD

    /**
     * Estimated whole minutes of runtime left at [level] given an observed drain of
     * [drainPercentPerHour] percent per hour. Null when there is no positive drain to
     * extrapolate from (charging, a flat battery, or not enough consumption data yet).
     */
    fun estimateRemainingMinutes(level: Int, drainPercentPerHour: Double): Int? {
        if (level <= 0 || !drainPercentPerHour.isFinite() || drainPercentPerHour <= 0.0) return null
        // Multiply before dividing so exact results (e.g. 49% at 12%/h = 245 min) are not lost
        // to intermediate floating-point rounding before the final truncation.
        val minutes = level * 60.0 / drainPercentPerHour
        if (!minutes.isFinite() || minutes < 1.0) return null
        return minutes.toInt()
    }

    /** Compact "~2h 10m" style label for an estimated remaining-minutes value. */
    fun formatEstimate(minutes: Int): String {
        val hours = minutes / 60
        val mins = minutes % 60
        return when {
            hours > 0 && mins > 0 -> "~${hours}h ${mins}m"
            hours > 0 -> "~${hours}h"
            else -> "~${mins}m"
        }
    }
}