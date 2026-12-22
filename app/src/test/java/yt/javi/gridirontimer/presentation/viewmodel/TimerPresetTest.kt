package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerPresetTest {

    @Test
    fun `Game clock preset shows the game clock primary with a 25-40 secondary`() {
        val layout = TimerPresets.layoutFor(TimerPreset.GAME_CLOCK)
        assertTrue(layout.primaryIsGameClock)
        assertEquals(SecondaryClockKind.PLAY_25_40, layout.secondary)
        assertEquals(0L, layout.primaryDurationMs)
        assertEquals(0L, layout.secondaryDurationMs)
    }

    @Test
    fun `Flag football preset shows the game clock primary with a 25-7 secondary`() {
        val layout = TimerPresets.layoutFor(TimerPreset.FLAG_FOOTBALL)
        assertTrue(layout.primaryIsGameClock)
        assertEquals(SecondaryClockKind.PLAY_25_7, layout.secondary)
    }

    @Test
    fun `Play clock preset shows the play clock primary with a game secondary`() {
        val layout = TimerPresets.layoutFor(TimerPreset.PLAY_CLOCK)
        assertFalse(layout.primaryIsGameClock)
        assertEquals(SecondaryClockKind.GAME, layout.secondary)
    }

    @Test
    fun `Play clock only preset has no secondary clock`() {
        val layout = TimerPresets.layoutFor(TimerPreset.PLAY_CLOCK_ONLY)
        assertFalse(layout.primaryIsGameClock)
        assertEquals(SecondaryClockKind.NONE, layout.secondary)
    }

    @Test
    fun `Custom preset with a game primary carries its configured durations`() {
        val custom = CustomPresetConfig(
            primaryIsGameClock = true,
            primaryDurationMs = 900_000L,
            secondary = SecondaryClockKind.GAME,
            secondaryDurationMs = 600_000L
        )
        val layout = TimerPresets.layoutFor(TimerPreset.CUSTOM, custom)
        assertTrue(layout.primaryIsGameClock)
        assertEquals(SecondaryClockKind.GAME, layout.secondary)
        assertEquals(900_000L, layout.primaryDurationMs)
        assertEquals(600_000L, layout.secondaryDurationMs)
    }

    @Test
    fun `Custom preset with a play primary and no secondary resolves to play only`() {
        val custom = CustomPresetConfig(
            primaryIsGameClock = false,
            primaryDurationMs = 30_000L,
            secondary = SecondaryClockKind.NONE
        )
        val layout = TimerPresets.layoutFor(TimerPreset.CUSTOM, custom)
        assertFalse(layout.primaryIsGameClock)
        assertEquals(SecondaryClockKind.NONE, layout.secondary)
        assertEquals(30_000L, layout.primaryDurationMs)
    }

    @Test
    fun `Built-in presets ignore the custom configuration`() {
        val custom = CustomPresetConfig(primaryIsGameClock = false, primaryDurationMs = 999L)
        val layout = TimerPresets.layoutFor(TimerPreset.GAME_CLOCK, custom)
        assertTrue(layout.primaryIsGameClock)
        assertEquals(0L, layout.primaryDurationMs)
    }

    @Test
    fun `Unknown or missing preset ids fall back to the game clock preset`() {
        assertEquals(TimerPreset.GAME_CLOCK, TimerPreset.fromId(null))
        assertEquals(TimerPreset.GAME_CLOCK, TimerPreset.fromId("does_not_exist"))
        assertEquals(TimerPreset.CUSTOM, TimerPreset.fromId("custom"))
    }

    @Test
    fun `Unknown or missing secondary kinds fall back to none`() {
        assertEquals(SecondaryClockKind.NONE, SecondaryClockKind.fromId(null))
        assertEquals(SecondaryClockKind.NONE, SecondaryClockKind.fromId("weird"))
        assertEquals(SecondaryClockKind.GAME, SecondaryClockKind.fromId("game"))
    }

    @Test
    fun `Custom match start uses the primary game clock duration`() {
        val custom = CustomPresetConfig(primaryIsGameClock = true, primaryDurationMs = 900_000L)
        val (duration, flag) = TimerPresets.customMatchStart(custom, tackleDurationMs = 720_000L)
        assertEquals(900_000L, duration)
        assertFalse(flag)
    }

    @Test
    fun `Custom match start with a play primary uses the secondary game clock duration`() {
        val custom = CustomPresetConfig(
            primaryIsGameClock = false,
            secondary = SecondaryClockKind.GAME,
            secondaryDurationMs = 600_000L,
            isFlagGame = true
        )
        val (duration, flag) = TimerPresets.customMatchStart(custom, tackleDurationMs = 720_000L)
        assertEquals(600_000L, duration)
        assertTrue(flag)
    }

    @Test
    fun `Custom match start with a play primary and no game secondary falls back to the tackle duration`() {
        val custom = CustomPresetConfig(
            primaryIsGameClock = false,
            secondary = SecondaryClockKind.PLAY_25_40
        )
        val (duration, flag) = TimerPresets.customMatchStart(custom, tackleDurationMs = 720_000L)
        assertEquals(720_000L, duration)
        assertFalse(flag)
    }

    @Test
    fun `AppTimerSettings exposes the active preset and resolves the current layout`() {
        val originalPreset = AppTimerSettings.presetId
        val originalSecondary = AppTimerSettings.customSecondaryKind
        val originalPrimaryIsGame = AppTimerSettings.customPrimaryIsGameClock

        try {
            AppTimerSettings.presetId = TimerPreset.PLAY_CLOCK.id
            assertEquals(TimerPreset.PLAY_CLOCK, AppTimerSettings.activePreset)
            val layout = AppTimerSettings.currentLayout()
            assertFalse(layout.primaryIsGameClock)
            assertEquals(SecondaryClockKind.GAME, layout.secondary)

            AppTimerSettings.presetId = TimerPreset.CUSTOM.id
            AppTimerSettings.customPrimaryIsGameClock = false
            AppTimerSettings.customSecondaryKind = SecondaryClockKind.NONE.id
            val customLayout = AppTimerSettings.currentLayout()
            assertFalse(customLayout.primaryIsGameClock)
            assertEquals(SecondaryClockKind.NONE, customLayout.secondary)
            assertEquals(AppTimerSettings.customPrimaryDurationMs, customLayout.primaryDurationMs)
        } finally {
            AppTimerSettings.presetId = originalPreset
            AppTimerSettings.customSecondaryKind = originalSecondary
            AppTimerSettings.customPrimaryIsGameClock = originalPrimaryIsGame
        }
    }

    @Test
    fun `play idle duration uses the configured length when present`() {
        val layout = PresetLayout(
            primaryIsGameClock = false,
            secondary = SecondaryClockKind.NONE,
            primaryDurationMs = 30_000L
        )
        assertEquals(30_000L, layout.playIdleDurationMs(true, TimerConfigs.Default))
        assertEquals(30_000L, layout.playIdleDurationMs(false, TimerConfigs.Default))
    }

    @Test
    fun `play idle duration falls back to the mode default when not configured`() {
        val layout = PresetLayout(
            primaryIsGameClock = false,
            secondary = SecondaryClockKind.GAME
        )
        assertEquals(TimerConfigs.Default.flagPlayClockMs, layout.playIdleDurationMs(true, TimerConfigs.Default))
        assertEquals(TimerConfigs.Default.tacklePlayClock40Ms, layout.playIdleDurationMs(false, TimerConfigs.Default))
    }

    @Test
    fun `AppTimerSettings custom config reflects the stored fields`() {
        val original = AppTimerSettings.customPresetConfig

        try {
            AppTimerSettings.customPrimaryIsGameClock = false
            AppTimerSettings.customPrimaryDurationMs = 45_000L
            AppTimerSettings.customSecondaryKind = SecondaryClockKind.PLAY_25_7.id
            AppTimerSettings.customSecondaryDurationMs = 300_000L
            AppTimerSettings.customIsFlagGame = true

            val config = AppTimerSettings.customPresetConfig
            assertFalse(config.primaryIsGameClock)
            assertEquals(45_000L, config.primaryDurationMs)
            assertEquals(SecondaryClockKind.PLAY_25_7, config.secondary)
            assertEquals(300_000L, config.secondaryDurationMs)
            assertTrue(config.isFlagGame)
        } finally {
            AppTimerSettings.customPrimaryIsGameClock = original.primaryIsGameClock
            AppTimerSettings.customPrimaryDurationMs = original.primaryDurationMs
            AppTimerSettings.customSecondaryKind = original.secondary.id
            AppTimerSettings.customSecondaryDurationMs = original.secondaryDurationMs
            AppTimerSettings.customIsFlagGame = original.isFlagGame
        }
    }
}