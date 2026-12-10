package ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.components.design.SvButton
import ui.components.design.SvButtonStyle
import ui.theme.*

/** How long the intro plays before the app appears (the database opens meanwhile). */
const val INTRO_MS = 1600L

/**
 * The intro: the app icon builds itself (tile, coloured light, glass pane, lock body, then the shackle traced
 * open and snapping shut), followed by the name and tagline. It plays for [INTRO_MS] while the database opens; a click skips it.
 * If starting fails, the error is shown under the logo with a way out instead of a silent crash.
 */
@Composable
fun LaunchScreen(error: Throwable?, onFinished: () -> Unit, onQuit: () -> Unit) {
    val motion = SvMotionSettings.enabled
    val t = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion) launch { t.animateTo(1f, tween((INTRO_MS - 400).toInt(), easing = LinearEasing)) }
        delay(if (motion) INTRO_MS else 0)
        onFinished()
    }

    // A soft breathing glow once the logo is built.
    val glow = rememberInfiniteTransition(label = "glow")
    val pulse by glow.animateFloat(
        0.55f, if (motion) 1f else 0.55f,
        infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
    )

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { if (error == null) onFinished() } },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.xl)) {
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                // Halo behind the icon.
                Canvas(Modifier.fillMaxSize()) {
                    val appear = phase(t.value, 0f, 0.2f)
                    drawCircle(
                        Brush.radialGradient(listOf(SvColors.accent.copy(alpha = 0.5f * appear * pulse), Color.Transparent)),
                        radius = size.minDimension / 2
                    )
                }
                Canvas(Modifier.size(150.dp)) { drawLogo(t.value) }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.xs)) {
                val title = phase(t.value, 0.55f, 0.78f)
                Text(
                    "SecVault",
                    style = SvType.brand.copy(color = SvColors.textPrimary, fontSize = 30.sp, letterSpacing = (6 * (1 - title)).sp),
                    modifier = Modifier.graphicsLayer { alpha = title; translationY = (1 - title) * 18.dp.toPx() }
                )
                val sub = phase(t.value, 0.68f, 0.9f)
                Text(
                    "Your passwords, locked tight.",
                    style = SvType.body.copy(color = SvColors.textSecondary),
                    modifier = Modifier.graphicsLayer { alpha = sub; translationY = (1 - sub) * 12.dp.toPx() }
                )
                Text(
                    core.AppVersion.label,
                    style = SvType.caption.copy(color = SvColors.textMuted),
                    modifier = Modifier.graphicsLayer { alpha = sub }
                )
            }

            if (error == null) {
                SweepBar(Modifier.graphicsLayer { alpha = phase(t.value, 0.75f, 0.95f) })
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SvSpace.md),
                    modifier = Modifier.widthIn(max = 440.dp).svPopIn()
                ) {
                    Icon(Icons.Default.ErrorOutline, null, tint = SvColors.danger, modifier = Modifier.size(28.dp))
                    Text("SecVault couldn't start", style = SvType.title.copy(color = SvColors.textPrimary))
                    Text(
                        error.message ?: error.javaClass.simpleName,
                        style = SvType.bodySmall.copy(color = SvColors.textSecondary), textAlign = TextAlign.Center
                    )
                    SvButton("Quit", onClick = onQuit, style = SvButtonStyle.Secondary)
                }
            }
        }
    }
}

/** 0 before [start], 1 after [end], eased in between ([t] runs 0..1 over the intro). */
private fun phase(t: Float, start: Float, end: Float, easing: Easing = SvEasing.Emphasized): Float =
    easing.transform(((t - start) / (end - start)).coerceIn(0f, 1f))

// Geometry of assets/icon.svg (1024 × 1024).
private val shacklePath = PathParser().parsePathString("M432 500 V430 A80 80 0 0 1 592 430 V500").toPath()

/**
 * Draws the app icon as it builds up over the intro's progress [t]: the tile pops in, coloured light drifts in
 * behind it, the glass pane settles, the lock body rises, its shackle is traced open and then snaps shut.
 */
private fun DrawScope.drawLogo(t: Float) {
    val s = size.minDimension / 1024f
    scale(s, s, pivot = Offset.Zero) {
        // 1. Tile pops in with a little overshoot.
        val tile = phase(t, 0f, 0.22f, easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f))
        if (tile <= 0f) return@scale
        val tileAlpha = tile.coerceIn(0f, 1f)
        val tileScale = 0.7f + 0.3f * tile
        val tileOrigin = Offset(32f, 32f)
        val tileSize = Size(960f, 960f)
        val corner = CornerRadius(224f)
        scale(tileScale, tileScale, pivot = Offset(512f, 512f)) {
            drawRoundRect(
                Brush.linearGradient(listOf(Color(0xFF241F48), Color(0xFF0D0A20)), tileOrigin, Offset(992f, 992f)),
                tileOrigin, tileSize, corner, alpha = tileAlpha
            )

            // 2. Coloured light drifts in towards its place.
            val light = phase(t, 0.08f, 0.42f, easing = SvEasing.Decelerate)
            if (light > 0f) {
                val drift = 90f * (1 - light)
                fun glow(colors: List<Color>, center: Offset, radius: Float) = drawRoundRect(
                    Brush.radialGradient(colors, center, radius), tileOrigin, tileSize, corner, alpha = light * tileAlpha
                )
                glow(
                    listOf(Color(0xFFF472B6), Color(0xFFEC4899).copy(alpha = 0.7f), Color(0x00EC4899)),
                    Offset(330f - drift, 320f - drift), 330f
                )
                glow(
                    listOf(Color(0xFFA78BFA), Color(0xFF8B5CF6).copy(alpha = 0.8f), Color(0x007C3AED)),
                    Offset(710f + drift, 700f + drift), 380f
                )
                glow(listOf(Color(0xFF22D3EE).copy(alpha = 0.55f), Color(0x0022D3EE)), Offset(780f + drift, 260f - drift), 220f)
            }
        }

        // 3. The frosted glass pane settles into place.
        val glass = phase(t, 0.24f, 0.44f)
        if (glass > 0f) {
            val g = 0.86f + 0.14f * glass
            scale(g, g, pivot = Offset(512f, 512f)) {
                drawRoundRect(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.10f)), Offset(232f, 232f), Offset(792f, 792f)
                    ),
                    Offset(232f, 232f), Size(560f, 560f), CornerRadius(140f), alpha = glass
                )
                drawRoundRect(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.15f)), Offset(232f, 232f), Offset(792f, 792f)
                    ),
                    Offset(235f, 235f), Size(554f, 554f), CornerRadius(137f), alpha = glass, style = Stroke(6f)
                )
            }
        }

        // 4. The shackle is traced while held open, then snaps shut once the body is in place.
        val trace = phase(t, 0.42f, 0.58f, easing = FastOutSlowInEasing)
        if (trace > 0f) {
            val shut = phase(t, 0.6f, 0.68f, easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f))
            val measure = PathMeasure().apply { setPath(shacklePath, false) }
            val partial = Path()
            measure.getSegment(0f, measure.length * trace, partial, true)
            translate(0f, -70f * (1 - shut)) {
                drawPath(partial, Color.White, style = Stroke(width = 40f, cap = StrokeCap.Round))
            }
        }

        // 5. The lock body rises in.
        val body = phase(t, 0.36f, 0.52f)
        if (body > 0f) {
            translate(0f, 60f * (1 - body)) {
                drawRoundRect(Color(0xFF0D0A20), Offset(380f, 506f), Size(264f, 200f), CornerRadius(44f), alpha = 0.28f * body)
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White, Color(0xFFE4DCFF)), 490f, 690f),
                    Offset(380f, 490f), Size(264f, 200f), CornerRadius(44f), alpha = body
                )
                // 6. The keyhole pops in after the shackle clicks shut.
                val key = phase(t, 0.66f, 0.76f, easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f))
                if (key > 0f) {
                    val k = key.coerceAtLeast(0f)
                    scale(k, k, pivot = Offset(512f, 600f)) {
                        drawCircle(Color(0xFF1E1B3A), radius = 26f, center = Offset(512f, 580f))
                        drawRoundRect(Color(0xFF1E1B3A), Offset(500f, 590f), Size(24f, 54f), CornerRadius(12f))
                    }
                }
            }
        }
    }
}

/** A thin track with a highlight sweeping across it. */
@Composable
private fun SweepBar(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "sweep")
    val x by transition.animateFloat(
        -0.4f, 1.4f,
        infiniteRepeatable(tween(1300, easing = SvEasing.Emphasized)), label = "x"
    )
    Canvas(modifier.width(160.dp).height(3.dp).clip(SvShapes.pill)) {
        drawRect(SvColors.border)
        val w = size.width
        drawRect(
            Brush.horizontalGradient(
                listOf(Color.Transparent, SvColors.accent, SvColors.highlight, Color.Transparent),
                startX = (x - 0.35f) * w, endX = x * w
            ),
            topLeft = Offset((x - 0.35f) * w, 0f)
        )
    }
}
