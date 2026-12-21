package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
}