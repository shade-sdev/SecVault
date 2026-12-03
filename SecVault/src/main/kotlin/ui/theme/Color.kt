package ui.theme

import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * SecVault design tokens: "glass" panels over one dark navy-to-wine gradient.
 *
 * Panels are translucent (white or black at low alpha) so the window gradient shows through; borders are hairlines.
 * Color is used sparingly: mint marks the active place, purple marks the main action, red marks danger.
 * Popups and dialogs use the opaque [surfaceSolid] because they render outside the gradient.
 */
object SvColors {
    // Surfaces (translucent, over the window gradient)
    val background = Color.Transparent
    val sidebar = Color(0x40000000)
    val panel = Color(0x0AFFFFFF)
    val card = Color(0x0DFFFFFF)
    val elevated = Color(0x38000000)
    val hover = Color(0x12FFFFFF)
    val selected = Color(0x40000000)
    val border = Color(0x14FFFFFF)
    val borderStrong = Color(0x26FFFFFF)

    /** Opaque surface for dialogs, menus and tooltips. */
    val surfaceSolid = Color(0xFF1C1F2C)
    val windowBase = Color(0xFF171A27)

    // Text
    val textPrimary = Color(0xFFF1F3F7)
    val textSecondary = Color(0xFFA4AAB7)
    val textMuted = Color(0xFF838A99)
    val textDisabled = Color(0xFF575E6C)

    // Accents
    val accent = Color(0xFF6E3CF6)            // primary actions
    val accentHover = Color(0xFF8257FF)
    val onAccent = Color.White
    val accentContainer = Color(0x2E6E3CF6)
    val onAccentContainer = Color(0xFFD3C6FF)
    val highlight = Color(0xFF2FD9B3)         // active navigation, "on" states
    val link = Color(0xFFAE93FF)              // text links (readable violet)

    // Semantic
    val success = Color(0xFF2FD9B3)
    val successContainer = Color(0x222FD9B3)
    val warning = Color(0xFFE8B661)
    val warningContainer = Color(0x22E8B661)
    val danger = Color(0xFFFF5468)
    val dangerContainer = Color(0x22FF5468)
    val favorite = Color(0xFFFFC857)

    val scrim = Color(0xB3000000)
}

object SvBrushes {
    /** The single background behind every screen. */
    val window = Brush.linearGradient(
        colors = listOf(Color(0xFF131A2B), Color(0xFF181A29), Color(0xFF231725), Color(0xFF2B1620)),
        start = Offset.Zero,
        end = Offset.Infinite
    )

    /** The same gradient, translucent, for use over the Windows Mica backdrop. */
    val windowOverMica = Brush.linearGradient(
        colors = listOf(Color(0x59131A2B), Color(0x4D181A29), Color(0x4D231725), Color(0x592B1620)),
        start = Offset.Zero,
        end = Offset.Infinite
    )

    /** Subtle tint for card previews. */
    val card = Brush.linearGradient(
        colors = listOf(Color(0xFF3A2580), Color(0xFF22184F), Color(0xFF1A1431)),
        start = Offset.Zero,
        end = Offset.Infinite
    )
}

// Legacy names, mapped onto the new palette.
val primary = SvColors.card
val secondary = SvColors.panel
val tertiary = SvColors.windowBase
val onSurface = SvColors.elevated
val outline = SvColors.textSecondary
val outlineVariant = SvColors.textMuted
val orange = SvColors.accent
val surfaceContainer = SvColors.surfaceSolid
val primaryContainer = SvColors.card
val scrim = SvColors.warning
val surfaceBright = SvColors.success
val surfaceContainerLow = SvColors.textMuted
val inverseOnSurface = SvColors.danger
val onTertiaryContainer = SvColors.panel
val inversePrimary = SvColors.danger

val selectionColors = TextSelectionColors(
    handleColor = SvColors.accent,
    backgroundColor = SvColors.accent.copy(alpha = 0.4f)
)
