package yt.javi.gridirontimer.presentation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import yt.javi.gridirontimer.R
import yt.javi.gridirontimer.presentation.viewmodel.TimerState

internal const val HOME_IDLE_MS = 60_000L

class TimerService : Service() {
    private val sessions get() = (application as TimerApplication).sessions
    private val handler = Handler(Looper.getMainLooper())
    private val stopIfIdle = Runnable {
        if (sessions.idle) {
            sessions.onServiceUpdate = null
            stopSelf()
        }
    }
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastMessage: String? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (sessions.current == null) {
            // Android 12+ crashes the app if a service started with startForegroundService()
            // is stopped before startForeground() is called (ForegroundServiceDidNotStartInTimeException).
            // Promote to foreground first, then stop.
            showNotification(getString(R.string.status_ready))
            stopSelf(startId)
            return START_NOT_STICKY
        }
        sessions.onServiceUpdate = ::refresh
        // Force a fresh post; this also covers the notification permission being granted
        // after the service already started (blocked notifications are not re-shown later).
        lastMessage = null
        refresh()
        return START_STICKY
    }

    private fun refresh() {
        val match = sessions.current
        handler.removeCallbacks(stopIfIdle)
        if (sessions.idle) handler.postDelayed(stopIfIdle, HOME_IDLE_MS)

        val message = when {
            match == null -> getString(R.string.status_ready)
            match.running -> getString(R.string.status_running)
            else -> getString(R.string.match_open)
        }
        if (lastMessage != message) {
            showNotification(message)
            lastMessage = message
        }

        // CPU only, bounded by the longest live clock. A paused game needs no wake lock.
        releaseWakeLock()
        val remaining = match?.clocks?.values
            ?.filter { it.state.value == TimerState.Running }?.maxOfOrNull { it.time.value } ?: return
        val power = getSystemService(PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GridironTimer:Match").apply {
            acquire(remaining + 5_000L)
        }
    }

    private fun showNotification(message: String) {
        val touch = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(message)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentIntent(touch)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)

        OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_timer)
            .setTouchIntent(touch)
            .build()
            .apply(applicationContext)
        startForeground(NOTIFICATION_ID, builder.build())
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        sessions.onServiceUpdate = null
        handler.removeCallbacks(stopIfIdle)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "timer_service_channel"
    }
}
