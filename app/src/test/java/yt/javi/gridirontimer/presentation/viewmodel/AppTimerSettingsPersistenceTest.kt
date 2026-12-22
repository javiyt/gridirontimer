package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AppTimerSettingsPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `alert volume defaults to loudest and survives a restart`() {
        // Fresh prefs in this Robolectric environment: the default is the loudest level.
        AppTimerSettings.init(context)
        assertEquals(100, AppTimerSettings.alertVolumePercent)

        AppTimerSettings.alertVolumePercent = 40
        AppTimerSettings.save()

        AppTimerSettings.init(context)
        assertEquals(40, AppTimerSettings.alertVolumePercent)
    }

    @Test
    fun `alert volume is clamped to the 0-100 range on load`() {
        val store = context.getSharedPreferences("timer_settings_v1", Context.MODE_PRIVATE)
        store.edit().putInt("alertVolumePercent", 250).apply()

        AppTimerSettings.init(context)
        assertEquals(100, AppTimerSettings.alertVolumePercent)

        store.edit().putInt("alertVolumePercent", -5).apply()
        AppTimerSettings.init(context)
        assertEquals(0, AppTimerSettings.alertVolumePercent)

        // Leave the store clean for other tests in this class.
        store.edit().remove("alertVolumePercent").apply()
    }

    @Test
    fun `muted vibration events survive a restart`() {
        AppTimerSettings.init(context)
        assertEquals(0, AppTimerSettings.mutedAlertEvents.size)
        assertTrue(AppTimerSettings.isVibrationEnabled(AlertEvent.TWO_MINUTE))

        AppTimerSettings.mutedAlertEvents = setOf(AlertEvent.TWO_MINUTE.name, AlertEvent.PERIOD_END.name)
        AppTimerSettings.save()

        AppTimerSettings.init(context)
        assertEquals(setOf(AlertEvent.TWO_MINUTE.name, AlertEvent.PERIOD_END.name), AppTimerSettings.mutedAlertEvents)
        assertFalse(AppTimerSettings.isVibrationEnabled(AlertEvent.TWO_MINUTE))
        assertTrue(AppTimerSettings.isVibrationEnabled(AlertEvent.CLOCK_START))

        // Leave the store clean for other tests in this class.
        context.getSharedPreferences("timer_settings_v1", Context.MODE_PRIVATE)
            .edit().remove("mutedAlertEvents").apply()
        AppTimerSettings.init(context)
        assertTrue(AppTimerSettings.isVibrationEnabled(AlertEvent.TWO_MINUTE))
    }

    @Test
    fun `preset and custom configuration survive a restart`() {
        AppTimerSettings.init(context)
        assertEquals(TimerPreset.GAME_CLOCK.id, AppTimerSettings.presetId)

        AppTimerSettings.presetId = TimerPreset.CUSTOM.id
        AppTimerSettings.customPrimaryIsGameClock = false
        AppTimerSettings.customPrimaryDurationMs = 35_000L
        AppTimerSettings.customSecondaryKind = SecondaryClockKind.GAME.id
        AppTimerSettings.customSecondaryDurationMs = 480_000L
        AppTimerSettings.customIsFlagGame = true
        AppTimerSettings.save()

        AppTimerSettings.init(context)
        assertEquals(TimerPreset.CUSTOM, AppTimerSettings.activePreset)
        val config = AppTimerSettings.customPresetConfig
        assertFalse(config.primaryIsGameClock)
        assertEquals(35_000L, config.primaryDurationMs)
        assertEquals(SecondaryClockKind.GAME, config.secondary)
        assertEquals(480_000L, config.secondaryDurationMs)
        assertTrue(config.isFlagGame)

        // Leave the store clean for other tests in this class.
        context.getSharedPreferences("timer_settings_v1", Context.MODE_PRIVATE)
            .edit()
            .remove("presetId")
            .remove("customPrimaryIsGame")
            .remove("customPrimaryDurationMs")
            .remove("customSecondaryKind")
            .remove("customSecondaryDurationMs")
            .remove("customIsFlagGame")
            .apply()
        AppTimerSettings.init(context)
        assertEquals(TimerPreset.GAME_CLOCK, AppTimerSettings.activePreset)
    }

    @Test
    fun `battery management settings survive a restart`() {
        AppTimerSettings.init(context)
        // Sensible defaults for a long game: alerts and animations on, power-saving on, pure black off.
        assertTrue(AppTimerSettings.batteryAlertsEnabled)
        assertTrue(AppTimerSettings.autoPowerSaveEnabled)
        assertTrue(AppTimerSettings.animationsEnabled)
        assertFalse(AppTimerSettings.pureBlackAmoled)

        AppTimerSettings.batteryAlertsEnabled = false
        AppTimerSettings.autoPowerSaveEnabled = false
        AppTimerSettings.animationsEnabled = false
        AppTimerSettings.pureBlackAmoled = true
        AppTimerSettings.save()

        AppTimerSettings.init(context)
        assertFalse(AppTimerSettings.batteryAlertsEnabled)
        assertFalse(AppTimerSettings.autoPowerSaveEnabled)
        assertFalse(AppTimerSettings.animationsEnabled)
        assertTrue(AppTimerSettings.pureBlackAmoled)

        // Leave the store clean for other tests in this class.
        context.getSharedPreferences("timer_settings_v1", Context.MODE_PRIVATE)
            .edit()
            .remove("batteryAlertsEnabled")
            .remove("autoPowerSaveEnabled")
            .remove("animationsEnabled")
            .remove("pureBlackAmoled")
            .apply()
        AppTimerSettings.init(context)
        assertTrue(AppTimerSettings.batteryAlertsEnabled)
    }

    @Test
    fun `flag and tackle timeout allowances are saved separately and survive a restart`() {
        AppTimerSettings.init(context)
        assertEquals(DEFAULT_TIMEOUTS_PER_HALF, AppTimerSettings.flagTimeoutsPerHalf)
        assertEquals(DEFAULT_TIMEOUTS_PER_HALF, AppTimerSettings.tackleTimeoutsPerHalf)

        AppTimerSettings.flagTimeoutsPerHalf = 3
        AppTimerSettings.tackleTimeoutsPerHalf = 4
        AppTimerSettings.save()

        AppTimerSettings.init(context)
        assertEquals(3, AppTimerSettings.flagTimeoutsPerHalf)
        assertEquals(4, AppTimerSettings.tackleTimeoutsPerHalf)
        assertEquals(3, AppTimerSettings.timeoutsPerHalfFor(true))
        assertEquals(4, AppTimerSettings.timeoutsPerHalfFor(false))

        // Leave the store clean for other tests in this class.
        context.getSharedPreferences("timer_settings_v1", Context.MODE_PRIVATE)
            .edit().remove("flagTimeoutsPerHalf").remove("tackleTimeoutsPerHalf").apply()
        AppTimerSettings.init(context)
        assertEquals(DEFAULT_TIMEOUTS_PER_HALF, AppTimerSettings.flagTimeoutsPerHalf)
    }

    @Test
    fun `negative timeout allowances are clamped to zero on load`() {
        val store = context.getSharedPreferences("timer_settings_v1", Context.MODE_PRIVATE)
        store.edit().putInt("flagTimeoutsPerHalf", -2).putInt("tackleTimeoutsPerHalf", -1).apply()

        AppTimerSettings.init(context)
        assertEquals(0, AppTimerSettings.flagTimeoutsPerHalf)
        assertEquals(0, AppTimerSettings.tackleTimeoutsPerHalf)

        // Leave the store clean for other tests in this class.
        store.edit().remove("flagTimeoutsPerHalf").remove("tackleTimeoutsPerHalf").apply()
        AppTimerSettings.init(context)
    }
}