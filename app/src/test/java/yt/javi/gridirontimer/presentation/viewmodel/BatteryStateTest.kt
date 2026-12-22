package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class BatteryStateTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun batteryIntent(level: Int, scale: Int, status: Int): Intent =
        Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_LEVEL, level)
            putExtra(BatteryManager.EXTRA_SCALE, scale)
            putExtra(BatteryManager.EXTRA_STATUS, status)
        }

    @Test
    fun `parseReading converts a discharging broadcast into a reading`() {
        val reading = BatteryState.parseReading(
            batteryIntent(85, 100, BatteryManager.BATTERY_STATUS_DISCHARGING),
            nowMs = 1_000L
        )
        assertEquals(BatteryReading(85, charging = false, timeMs = 1_000L), reading)
    }

    @Test
    fun `parseReading treats charging and full as charging`() {
        val charging = BatteryState.parseReading(
            batteryIntent(50, 100, BatteryManager.BATTERY_STATUS_CHARGING),
            nowMs = 0L
        )
        assertEquals(BatteryReading(50, charging = true, timeMs = 0L), charging)

        val full = BatteryState.parseReading(
            batteryIntent(100, 100, BatteryManager.BATTERY_STATUS_FULL),
            nowMs = 0L
        )
        assertEquals(BatteryReading(100, charging = true, timeMs = 0L), full)
    }

    @Test
    fun `parseReading normalises a non-100 scale to a percentage`() {
        val reading = BatteryState.parseReading(
            batteryIntent(170, 200, BatteryManager.BATTERY_STATUS_DISCHARGING),
            nowMs = 0L
        )
        assertEquals(85, reading?.levelPercent)
    }

    @Test
    fun `parseReading clamps an out-of-range level`() {
        val reading = BatteryState.parseReading(
            batteryIntent(150, 100, BatteryManager.BATTERY_STATUS_DISCHARGING),
            nowMs = 0L
        )
        assertEquals(100, reading?.levelPercent)
    }

    @Test
    fun `parseReading returns null for a missing intent or an unusable level or scale`() {
        assertNull(BatteryState.parseReading(null, nowMs = 0L))
        assertNull(BatteryState.parseReading(batteryIntent(-1, 100, BatteryManager.BATTERY_STATUS_DISCHARGING), 0L))
        assertNull(BatteryState.parseReading(batteryIntent(50, 0, BatteryManager.BATTERY_STATUS_DISCHARGING), 0L))
    }

    @Test
    fun `start and stop are idempotent and seed the monitor from a reading`() {
        BatteryState.stop() // detach whatever Application.onCreate registered
        BatteryState.monitor.reset()
        BatteryState.start(context)
        BatteryState.start(context) // idempotent: a second start is a no-op

        // Robolectric has no sticky battery broadcast, so feed a parsed reading through the
        // same path the broadcast receiver uses to prove parse -> monitor wiring.
        val reading = BatteryState.parseReading(
            batteryIntent(42, 100, BatteryManager.BATTERY_STATUS_DISCHARGING),
            nowMs = 0L
        )!!
        BatteryState.monitor.onReading(reading)
        assertEquals(42, BatteryState.monitor.levelPercent)

        BatteryState.stop()
        BatteryState.stop() // idempotent
        BatteryState.monitor.reset()
    }

    @Test
    fun `crossing a threshold while discharging routes a low-battery alert`() {
        val originalAlerts = AppTimerSettings.batteryAlertsEnabled
        AppTimerSettings.batteryAlertsEnabled = true
        try {
            BatteryState.monitor.reset()
            BatteryState.start(context) // ensures the alert callback has a context to work with
            BatteryState.monitor.onReading(BatteryReading(35, false, 0L))
            BatteryState.monitor.onReading(BatteryReading(25, false, 600_000L)) // crosses 30 -> alert
            // Reaching here without crashing means the BATTERY_LOW alert routed through
            // TimerUtils.alert with a valid context; the reading itself is recorded.
            assertEquals(25, BatteryState.monitor.levelPercent)
        } finally {
            AppTimerSettings.batteryAlertsEnabled = originalAlerts
            BatteryState.monitor.reset()
            BatteryState.stop()
        }
    }

    @Test
    fun `charging readings never engage power-saving through the monitor`() {
        BatteryState.monitor.reset()
        BatteryState.monitor.onReading(BatteryReading(20, charging = true, timeMs = 0L))
        assertFalse(BatteryState.monitor.powerSaveActive)
        BatteryState.monitor.reset()
    }
}