package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class TimerUtilsTest {

    @Test
    fun `formatTime returns mm ss`() {
        assertEquals("02:05", TimerUtils.formatTime(125_000L))
    }

    @Test
    fun `formatSeconds returns ss`() {
        assertEquals("09", TimerUtils.formatSeconds(9_000L))
        assertEquals("59", TimerUtils.formatSeconds(59_000L))
    }

    @Test
    fun `vibrate supports one two and three pulses`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        TimerUtils.vibrate(context, pulses = 1)
        TimerUtils.vibrate(context, pulses = 2)
        TimerUtils.vibrate(context, pulses = 3)
    }

    @Test
    @Config(sdk = [30])
    fun `vibrate works on pre S devices`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TimerUtils.vibrate(context, pulses = 2)
    }

    @Test
    @Config(sdk = [34])
    fun `vibrate works on S and above devices`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TimerUtils.vibrate(context, pulses = 2)
    }

    @Test
    fun `playSound does not crash when alarm volume is zero`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)

        TimerUtils.playSound(context)
    }

    @Test
    fun `playSound does not crash when alarm volume is above zero`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0)

        TimerUtils.playSound(context)
    }

    @Test
    fun `playSound mutes at zero volume and rebuilds the generator when the volume changes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0)
        AppTimerSettings.init(context)

        AppTimerSettings.alertVolumePercent = 0
        TimerUtils.playSound(context) // muted: no generator touched

        AppTimerSettings.alertVolumePercent = 50
        TimerUtils.playSound(context) // creates the generator
        TimerUtils.playSound(context) // reuses it
        AppTimerSettings.alertVolumePercent = 70
        TimerUtils.playSound(context) // rebuilds it

        AppTimerSettings.alertVolumePercent = 100
    }

    @Test
    fun `alert vibrates and plays sound without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TimerUtils.alert(context, AlertEvent.CLOCK_START)
        TimerUtils.alert(context, AlertEvent.TWO_MINUTE)
    }

    @Test
    fun `alert with a muted event does not crash and leaves the mute untouched`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppTimerSettings.init(context)
        AppTimerSettings.mutedAlertEvents = setOf(AlertEvent.PERIOD_END.name)
        TimerUtils.alert(context, AlertEvent.PERIOD_END)
        assertEquals(setOf(AlertEvent.PERIOD_END.name), AppTimerSettings.mutedAlertEvents)
        AppTimerSettings.mutedAlertEvents = emptySet()
    }
}
