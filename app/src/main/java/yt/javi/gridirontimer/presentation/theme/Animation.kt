package yt.javi.gridirontimer.presentation.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.BatteryState

/**
 * Whether UI animations should run: the user's "Animations" setting is on and automatic
 * power-saving is not engaged. Clocks keep running either way; only the visual transitions
 * are suppressed, which saves CPU/GPU work over a long game.
 */
@Composable
fun animationsAllowed(): Boolean =
    AppTimerSettings.animationsEnabled && !BatteryState.monitor.powerSaveActive

/**
 * Runs [animateFloatAsState] but returns [target] directly while animations are disabled
 * (settings toggle or power-saving). The animation composable is always invoked so the
 * composition stays structurally stable; its animated value is simply ignored when the
 * feature is off.
 */
@Composable
fun animatedValue(target: Float, animationSpec: AnimationSpec<Float>, label: String): Float {
    val animated = animateFloatAsState(
        targetValue = target,
        animationSpec = animationSpec,
        label = label
    )
    return if (animationsAllowed()) animated.value else target
}