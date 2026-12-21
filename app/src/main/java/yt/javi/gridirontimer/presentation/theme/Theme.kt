package yt.javi.gridirontimer.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings

private val GridironColors = Colors(
    primary = Color(0xFF66C3FF),
    primaryVariant = Color(0xFF3EA1E0),
    secondary = Color(0xFFFFB74D),
    secondaryVariant = Color(0xFFE0942E),
    error = Color(0xFFFF6B6B),
    onPrimary = Color(0xFF0E1A24),
    onSecondary = Color(0xFF23180A),
    onError = Color(0xFF2A0C0C),
    background = Color(0xFF060A12),
    onBackground = Color(0xFFEAF2FF),
    surface = Color(0xFF0D1522),
    onSurface = Color(0xFFDCE8FF)
)

/** Perceived-luminance grayscale, used by the black & white battery-saver mode. */
private fun Color.toGrayscale(): Color {
    val l = 0.299f * red + 0.587f * green + 0.114f * blue
    return Color(l, l, l)
}

private val GridironColorsBw = Colors(
    primary = GridironColors.primary.toGrayscale(),
    primaryVariant = GridironColors.primaryVariant.toGrayscale(),
    secondary = GridironColors.secondary.toGrayscale(),
    secondaryVariant = GridironColors.secondaryVariant.toGrayscale(),
    error = GridironColors.error.toGrayscale(),
    onPrimary = GridironColors.onPrimary.toGrayscale(),
    onSecondary = GridironColors.onSecondary.toGrayscale(),
    onError = GridironColors.onError.toGrayscale(),
    background = GridironColors.background.toGrayscale(),
    onBackground = GridironColors.onBackground.toGrayscale(),
    surface = GridironColors.surface.toGrayscale(),
    onSurface = GridironColors.onSurface.toGrayscale()
)

@Composable
fun GridironTimerTheme(
    content: @Composable () -> Unit
) {
    // Black & white mode keeps the AMOLED panel spending the least power and maximises contrast.
    val colors = if (AppTimerSettings.blackAndWhite) GridironColorsBw else GridironColors
    MaterialTheme(
        colors = colors,
        content = content
    )
}

/**
 * Radial background gradient shared by the screens. The fixed center tint is converted to
 * grayscale in black & white mode so the entire backdrop stays monochrome on the AMOLED panel.
 */
@Composable
fun backgroundGradientBrush(center: Color, radius: Float = 360f): Brush {
    val tint = if (AppTimerSettings.blackAndWhite) center.toGrayscale() else center
    return Brush.radialGradient(
        colors = listOf(tint, MaterialTheme.colors.background),
        radius = radius
    )
}