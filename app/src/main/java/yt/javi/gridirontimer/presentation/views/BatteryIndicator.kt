package yt.javi.gridirontimer.presentation.views

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import yt.javi.gridirontimer.presentation.viewmodel.BatteryRules
import yt.javi.gridirontimer.presentation.viewmodel.BatteryState

/**
 * Discreet battery readout for long games: the current charge plus, while discharging, an
 * observed-consumption runtime estimate (e.g. "85%  ~2h 10m"). Renders nothing until the
 * first battery reading arrives and never competes with the clocks: small font, muted color,
 * turning to the error color at or below the lowest alert threshold.
 */
@Composable
internal fun BatteryIndicator(modifier: Modifier = Modifier) {
    val level = BatteryState.monitor.levelPercent
    if (level < 0) return
    val charging = BatteryState.monitor.charging
    val estimate = BatteryState.monitor.estimatedMinutesRemaining
    val estimateLabel = if (!charging && estimate != null) {
        "  " + BatteryRules.formatEstimate(estimate)
    } else {
        ""
    }
    val color = if (level <= BatteryRules.ALERT_THRESHOLDS.last()) {
        MaterialTheme.colors.error
    } else {
        MaterialTheme.colors.onSurface
    }
    Text(
        text = "$level%$estimateLabel",
        modifier = modifier,
        style = TextStyle(
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    )
}