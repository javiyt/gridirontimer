package yt.javi.gridirontimer.presentation.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Process-wide battery state. Holds the shared [BatteryMonitor], registers the system
 * battery broadcast in [start] and feeds every reading to the monitor. The alert callback
 * routes through [TimerUtils.alert] so low-battery alerts share the match alert system
 * (vibration pattern plus the configurable alert volume, individually muteable in Settings).
 */
object BatteryState {

    /** Shared monitor; the UI reads battery level, estimate and power-saving as Compose state. */
    val monitor = BatteryMonitor { event -> appContext?.let { TimerUtils.alert(it, event) } }

    private var appContext: Context? = null
    private var receiver: BroadcastReceiver? = null

    /**
     * Parses an [Intent.ACTION_BATTERY_CHANGED] intent into a [BatteryReading], or null when
     * the intent carries no usable level/scale. Pure so it can be unit-tested.
     */
    fun parseReading(intent: Intent?, nowMs: Long): BatteryReading? {
        val source = intent ?: return null
        val level = source.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = source.getIntExtra(BatteryManager.EXTRA_SCALE, 0)
        if (level < 0 || scale <= 0) return null
        val status = source.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryReading(((level * 100L) / scale).toInt().coerceIn(0, 100), charging, nowMs)
    }

    /**
     * Registers the battery broadcast and seeds the monitor with the current sticky value.
     * Idempotent; safe to call from `Application.onCreate`.
     */
    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (receiver != null) return
        val broadcast = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                parseReading(intent, System.currentTimeMillis())?.let(monitor::onReading)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        runCatching { app.registerReceiver(broadcast, filter) }.getOrNull()
        receiver = broadcast
        // A null-receiver query returns the latest sticky battery broadcast immediately, so the
        // indicator is populated on the very first frame instead of waiting for the next change.
        val sticky = runCatching { app.registerReceiver(null, filter) }.getOrNull()
        parseReading(sticky, System.currentTimeMillis())?.let(monitor::onReading)
    }

    /** Unregisters the battery broadcast. The monitor keeps its last state. */
    fun stop() {
        val registered = receiver ?: return
        receiver = null
        runCatching { appContext?.unregisterReceiver(registered) }.getOrNull()
    }
}