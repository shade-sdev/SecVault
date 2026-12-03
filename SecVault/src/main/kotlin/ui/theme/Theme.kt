package ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.unit.dp

/** 4/8 spacing scale. */
object SvSpace {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

object SvShapes {
    val sm = RoundedCornerShape(6.dp)
    val md = RoundedCornerShape(10.dp)
    val lg = RoundedCornerShape(14.dp)
    val xl = RoundedCornerShape(20.dp)
    val pill = RoundedCornerShape(50)
}

/** Motion durations (ms): micro-interactions and content transitions. */
object SvMotion {
    const val fast = 120
    const val normal = 200
    const val slow = 300
}

val PasswordColors = darkColorScheme(
    primary = SvColors.accent,
    onPrimary = SvColors.onAccent,
    primaryContainer = SvColors.accentContainer,
    onPrimaryContainer = SvColors.onAccentContainer,
    secondary = SvColors.surfaceSolid,
    onSecondary = SvColors.textPrimary,
    tertiary = SvColors.windowBase,
    onTertiary = SvColors.textPrimary,
    background = SvColors.windowBase,
    onBackground = SvColors.textPrimary,
    surface = SvColors.surfaceSolid,
    onSurface = SvColors.textPrimary,
    surfaceVariant = SvColors.surfaceSolid,
    onSurfaceVariant = SvColors.textSecondary,
    surfaceContainer = SvColors.surfaceSolid,
    surfaceContainerHigh = SvColors.surfaceSolid,
    surfaceContainerHighest = SvColors.surfaceSolid,
    surfaceContainerLow = SvColors.surfaceSolid,
    outline = SvColors.borderStrong,
    outlineVariant = SvColors.border,
    error = SvColors.danger,
    onError = SvColors.onAccent,
    errorContainer = SvColors.dangerContainer,
    scrim = SvColors.scrim,
    inverseOnSurface = SvColors.danger,
    inversePrimary = SvColors.danger,
)
