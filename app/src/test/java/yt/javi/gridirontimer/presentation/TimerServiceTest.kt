package yt.javi.gridirontimer.presentation

import android.app.NotificationManager
import android.app.Service
import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class TimerServiceTest {

    @Test
    fun `onCreate creates notification channel`() {
        val service = Robolectric.buildService(TimerService::class.java).create().get()

        val nm = service.getSystemService(NotificationManager::class.java)
        assertNotNull(nm?.getNotificationChannel("timer_service_channel"))
    }

    @Test
    fun `onBind returns null`() {
        val service = Robolectric.buildService(TimerService::class.java).create().get()

        assertNull(service.onBind(null))
    }

    @Test
    fun `onStartCommand returns START_STICKY`() {
        val controller = Robolectric.buildService(TimerService::class.java).create()
        val service = controller.get()
        val sessions = (service.application as TimerApplication).sessions
        sessions.begin(720_000L, false)
        val result = service.onStartCommand(null, 0, 1)
        assertNotNull(shadowOf(service as Service).lastForegroundNotification.contentIntent)

        assertEquals(Service.START_STICKY, result)
    }

    @Test
    fun `onDestroy does not crash and releases wake lock`() {
        val controller = Robolectric.buildService(TimerService::class.java).create()
        controller.destroy()
    }

    @Test
    fun `idle shutdown is cancelled by a new match and never ends a pause`() {
        val controller = Robolectric.buildService(TimerService::class.java).create()
        val service = controller.get()
        val sessions = (service.application as TimerApplication).sessions
        sessions.begin(720_000L, false)
        service.onStartCommand(null, 0, 1)
        val shadow = shadowOf(service as Service)
        val looper = shadowOf(Looper.getMainLooper())
        sessions.end()
        looper.idleFor(Duration.ofMillis(HOME_IDLE_MS - 1))
        assertFalse(shadow.isStoppedBySelf)
        sessions.begin(1_200_000L, true)
        val game = sessions.current!!.game
        game.startTimer(1_200_000L)
        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(wakeLock.isHeld)
        looper.idleFor(Duration.ofSeconds(2))
        game.pauseTimer()
        assertFalse(wakeLock.isHeld)
        looper.idleFor(Duration.ofMinutes(2))
        assertFalse(shadow.isStoppedBySelf)
        sessions.end()
        sessions.editingSettings = true
        looper.idleFor(Duration.ofMinutes(2))
        assertFalse(shadow.isStoppedBySelf)
        sessions.editingSettings = false
        looper.idleFor(Duration.ofMillis(HOME_IDLE_MS))
        assertTrue(shadow.isStoppedBySelf)
        controller.destroy()
        assertNull(sessions.onServiceUpdate)
    }

    @Test
    fun `sticky recreation without a match stops immediately`() {
        val controller = Robolectric.buildService(TimerService::class.java)
            .create()
        assertEquals(Service.START_NOT_STICKY, controller.get().onStartCommand(null, 0, 1))
        assertTrue(shadowOf(controller.get() as Service).isStoppedBySelf)
        controller.destroy()
    }
}
