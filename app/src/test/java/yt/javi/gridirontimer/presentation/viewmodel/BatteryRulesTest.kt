package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryRulesTest {

    @Test
    fun `alert thresholds are 30 20 10 and power-saving engages at 30`() {
        assertEquals(listOf(30, 20, 10), BatteryRules.ALERT_THRESHOLDS)
        assertEquals(30, BatteryRules.POWER_SAVE_THRESHOLD)
    }

    @Test
    fun `crossedAlertThresholds reports each downward crossing`() {
        assertEquals(listOf(30), BatteryRules.crossedAlertThresholds(35, 25))
        assertEquals(listOf(20), BatteryRules.crossedAlertThresholds(25, 15))
        assertEquals(listOf(10), BatteryRules.crossedAlertThresholds(15, 5))
    }

    @Test
    fun `crossedAlertThresholds reports every threshold skipped in one drop`() {
        assertEquals(listOf(30, 20, 10), BatteryRules.crossedAlertThresholds(35, 5))
    }

    @Test
    fun `crossedAlertThresholds fires when the level first reaches a threshold`() {
        // Dropping onto 30 alerts once; sitting at or sinking below it does not re-alert.
        assertEquals(listOf(30), BatteryRules.crossedAlertThresholds(31, 30))
        assertEquals(emptyList<Int>(), BatteryRules.crossedAlertThresholds(30, 30))
        assertEquals(emptyList<Int>(), BatteryRules.crossedAlertThresholds(30, 29))
    }

    @Test
    fun `crossedAlertThresholds ignores rising and flat levels`() {
        assertEquals(emptyList<Int>(), BatteryRules.crossedAlertThresholds(50, 40))
        assertEquals(emptyList<Int>(), BatteryRules.crossedAlertThresholds(25, 35))
        assertEquals(emptyList<Int>(), BatteryRules.crossedAlertThresholds(40, 40))
    }

    @Test
    fun `shouldUsePowerSave needs the toggle on, discharging and a low level`() {
        assertTrue(BatteryRules.shouldUsePowerSave(25, charging = false, userEnabled = true))
        assertTrue(BatteryRules.shouldUsePowerSave(30, charging = false, userEnabled = true))
        assertTrue(BatteryRules.shouldUsePowerSave(0, charging = false, userEnabled = true))
        assertFalse(BatteryRules.shouldUsePowerSave(31, charging = false, userEnabled = true))
        assertFalse(BatteryRules.shouldUsePowerSave(25, charging = true, userEnabled = true))
        assertFalse(BatteryRules.shouldUsePowerSave(25, charging = false, userEnabled = false))
    }

    @Test
    fun `estimateRemainingMinutes extrapolates the observed drain`() {
        assertEquals(250, BatteryRules.estimateRemainingMinutes(50, 12.0))
        assertEquals(360, BatteryRules.estimateRemainingMinutes(60, 10.0))
        assertEquals(3, BatteryRules.estimateRemainingMinutes(5, 100.0))
    }

    @Test
    fun `estimateRemainingMinutes is null without a positive drain or a viable level`() {
        assertNull(BatteryRules.estimateRemainingMinutes(0, 10.0))
        assertNull(BatteryRules.estimateRemainingMinutes(50, 0.0))
        assertNull(BatteryRules.estimateRemainingMinutes(50, -5.0))
        assertNull(BatteryRules.estimateRemainingMinutes(50, Double.NaN))
        assertNull(BatteryRules.estimateRemainingMinutes(1, 100.0)) // 0.6 min rounds below 1
    }

    @Test
    fun `formatEstimate renders compact hour and minute labels`() {
        assertEquals("~4h 10m", BatteryRules.formatEstimate(250))
        assertEquals("~6h", BatteryRules.formatEstimate(360))
        assertEquals("~45m", BatteryRules.formatEstimate(45))
    }
}