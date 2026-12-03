package ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp

object Font {
    val RussoOne = FontFamily(Font("fonts/RussoOne.ttf"))
    val Aldrich = FontFamily(Font("fonts/Aldrich-Regular.ttf"))
    val RobotoThin = FontFamily(Font("fonts/Roboto-Light.ttf"))
    val RobotoRegular = FontFamily(Font("fonts/Roboto-Regular.ttf"))
    val RobotoBold = FontFamily(Font("fonts/Roboto-Bold.ttf"))

    /** Roboto with all three weights, so FontWeight picks the right file. */
    val Roboto = FontFamily(
        Font("fonts/Roboto-Light.ttf", FontWeight.Light),
        Font("fonts/Roboto-Regular.ttf", FontWeight.Normal),
        Font("fonts/Roboto-Bold.ttf", FontWeight.Bold),
    )
}

/**
 * Type scale (desktop): 12 / 13 / 14 / 16 / 20 / 28.
 */
object SvType {
    val display = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
    val headline = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp)
    val title = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp)
    val bodySmall = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp)
    val label = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp)
    val caption = TextStyle(fontFamily = Font.Roboto, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp)
    val brand = TextStyle(fontFamily = Font.RussoOne, fontSize = 18.sp)
}

val SvTypography = Typography(
    displaySmall = SvType.display,
    headlineSmall = SvType.headline,
    titleLarge = SvType.headline,
    titleMedium = SvType.title,
    titleSmall = SvType.label,
    bodyLarge = SvType.body,
    bodyMedium = SvType.body,
    bodySmall = SvType.bodySmall,
    labelLarge = SvType.label,
    labelMedium = SvType.label,
    labelSmall = SvType.caption,
)
