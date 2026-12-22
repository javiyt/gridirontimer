package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import android.content.Context.VIBRATOR_MANAGER_SERVICE
import android.content.Context.VIBRATOR_SERVICE
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.DEFAULT_AMPLITUDE
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.text.intl.Locale

object TimerUtils {

    fun formatTime(time: Long): String {
        val minutes = (time / 1000) / 60
        val seconds = (time / 1000) % 60
        return String.format(Locale.current.platformLocale, "%02d:%02d", minutes, seconds)
    }

    fun formatSeconds(time: Long): String {
        val seconds = (time / 1000) % 60
        return String.format(Locale.current.platformLocale, "%02d", seconds)
    }

    fun vibrate(context: Context, pulses: Int = 1, pulseMs: Long = 220L) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(VIBRATOR_SERVICE) as Vibrator
        }

        if (pulses <= 1) {
            vibrator.timerAlert(VibrationEffect.createOneShot(pulseMs, DEFAULT_AMPLITUDE))
            return
        }

        val timings = mutableListOf(0L)
        repeat(pulses) { index ->
            timings.add(pulseMs)
            if (index < pulses - 1) {
                timings.add(120L)
            }
        }
        vibrator.timerAlert(VibrationEffect.createWaveform(timings.toLongArray(), -1))
    }

    private fun Vibrator.timerAlert(effect: VibrationEffect) {
        // Background timer alerts need an explicit usage when the watch face is visible.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private var toneGenerator: ToneGenerator? = null
    private var toneGeneratorVolume = -1

    /**
     * Plays a short beep on the alarm stream so alerts stay audible while running even when the
     * notification stream is muted or the watch is in silent / DND mode (alarm usage bypasses it).
     * The amplitude follows the user-configurable alert volume in Settings; 0 mutes the beep.
     * The [ToneGenerator] is reused for the lifetime of the process and rebuilt when the volume
     * changes, so adjustments take effect on the very next alert.
     */
    fun playSound(context: Context) {
        val volume = AppTimerSettings.alertVolumePercent.coerceIn(0, 100)
        if (volume == 0) return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == 0) return
        runCatching {
            val generator = toneGenerator
            if (generator == null || toneGeneratorVolume != volume) {
                generator?.release()
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, volume)
                toneGeneratorVolume = volume
            }
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
        }
    }

    /** Vibrates with the event's pattern (unless muted in Settings) and plays an audible beep. */
    fun alert(context: Context, event: AlertEvent) {
        if (AppTimerSettings.isVibrationEnabled(event)) {
            vibrate(context, event.pulses, event.pulseMs)
        }
        playSound(context)
    }

}
