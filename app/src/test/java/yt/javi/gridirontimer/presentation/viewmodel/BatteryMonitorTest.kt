package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryMonitorTest {

    /** Runs [block] with the battery toggles set, restoring the previous values afterwards. */
    private fun withSettings(batteryAlerts: Boolean = true, autoPowerSave: Boolean = true, block: () -> Unit) {
        val originalAlerts = AppTimerSettings.batteryAlertsEnabled
        val originalPowerSave = AppTimerSettings.autoPowerSaveEnabled
        try {
            AppTimerSettings.batteryAlertsEnabled = batteryAlerts
            AppTimerSettings.autoPowerSaveEnabled = autoPowerSave
            block()
        } finally {
            AppTimerSettings.batteryAlertsEnabled = originalAlerts
            AppTimerSettings.autoPowerSaveEnabled = originalPowerSave
        }
    }

    @Test
    fun `initial state is unread with no estimate and no power-saving`() {
        val monitor = BatteryMonitor {}
        assertEquals(BatteryMonitor.UNREAD, monitor.levelPercent)
        assertFalse(monitor.charging)
        assertNull(monitor.estimatedMinutesRemaining)
        assertFalse(monitor.powerSaveActive)
    }

    @Test
    fun `readings update level charging and the power-saving decision`() {
        withSettings {
            val monitor = BatteryMonitor {}
            monitor.onReading(BatteryReading(50, charging = false, timeMs = 0L))
            assertEquals(50, monitor.levelPercent)
            assertFalse(monitor.charging)
            assertFalse(monitor.powerSaveActive) // 50 is above the threshold

            monitor.onReading(BatteryReading(25, charging = false, timeMs = 600_000L))
            assertEquals(25, monitor.levelPercent)
            assertTrue(monitor.powerSaveActive) // at or below 30 while discharging

            monitor.onReading(BatteryReading(25, charging = true, timeMs = 1_200_000L))
            assertTrue(monitor.charging)
            assertFalse(monitor.powerSaveActive) // charging never engages power-saving
        }
    }

    @Test
    fun `an alert fires once when a threshold is crossed downward`() {
        withSettings(batteryAlerts = true) {
            var alerts = 0
            val monitor = BatteryMonitor { alerts++ }
            monitor.onReading(BatteryReading(35, false, 0L)) // first reading stays quiet
            assertEquals(0, alerts)
            monitor.onReading(BatteryReading(25, false, 600_000L)) // crosses 30
            assertEquals(1, alerts)
            monitor.onReading(BatteryReading(24, false, 1_200_000L)) // still below 30
            assertEquals(1, alerts) // no repeat alert
        }
    }

    @Test
    fun `a single alert fires even when several thresholds are skipped`() {
        withSettings(batteryAlerts = true) {
            var alerts = 0
            val monitor = BatteryMonitor { alerts++ }
            monitor.onReading(BatteryReading(35, false, 0L))
            monitor.onReading(BatteryReading(5, false, 600_000L)) // skips 30, 20 and 10
            assertEquals(1, alerts)
        }
    }

    @Test
    fun `no alert fires while charging`() {
        withSettings(batteryAlerts = true) {
            var alerts = 0
            val monitor = BatteryMonitor { alerts++ }
            monitor.onReading(BatteryReading(35, true, 0L))
            monitor.onReading(BatteryReading(25, true, 600_000L))
            assertEquals(0, alerts)
        }
    }

    @Test
    fun `no alert fires when low-battery alerts are disabled`() {
        withSettings(batteryAlerts = false) {
            var alerts = 0
            val monitor = BatteryMonitor { alerts++ }
            monitor.onReading(BatteryReading(35, false, 0L))
            monitor.onReading(BatteryReading(25, false, 600_000L))
            assertEquals(0, alerts)
        }
    }

    @Test
    fun `the estimate reflects observed drain and is hidden while charging`() {
        withSettings {
            val monitor = BatteryMonitor {}
            monitor.onReading(BatteryReading(50, false, 0L))
            monitor.onReading(BatteryReading(49, false, 300_000L)) // 1 percent over 5 min -> 12 percent per hour
            // 49 percent at 12 percent per hour -> 245 minutes
            assertEquals(245, monitor.estimatedMinutesRemaining)

            monitor.onReading(BatteryReading(49, true, 600_000L))
            assertNull(monitor.estimatedMinutesRemaining) // charging hides the estimate
        }
    }

    @Test
    fun `reset clears state and accumulated samples`() {
        withSettings {
            val monitor = BatteryMonitor {}
            monitor.onReading(BatteryReading(50, false, 0L))
            monitor.onReading(BatteryReading(25, false, 600_000L))
            monitor.reset()
            assertEquals(BatteryMonitor.UNREAD, monitor.levelPercent)
            assertNull(monitor.estimatedMinutesRemaining)
            assertFalse(monitor.powerSaveActive)
        }
    }
}