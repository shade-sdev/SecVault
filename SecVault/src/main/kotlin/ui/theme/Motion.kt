package ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sun.jna.Native
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import kotlinx.coroutines.delay

/** Easing curves for the app's motion (Fluent / Material 3 "emphasized" family). */
object SvEasing {
    /** Most enters and moves: quick start, long soft landing. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Things arriving on screen. */
    val Decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Things leaving the screen. */
    val Accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

/** Spring used for press and pop feedback: snappy, with a little overshoot. */
fun <T> svSpring(): SpringSpec<T> = spring(dampingRatio = 0.55f, stiffness = 700f)

/**
 * Whether decorative motion is on. Follows Windows' "Animation effects" setting (Settings → Accessibility →
 * Visual effects), so people who turn animations off get an app without them.
 */
object SvMotionSettings {

    private interface User32 : StdCallLibrary {
        fun SystemParametersInfoW(action: Int, param: Int, value: IntByReference, winIni: Int): Boolean
    }

    private const val SPI_GETCLIENTAREAANIMATION = 0x1042

    val enabled: Boolean by lazy {
        if (System.getProperty("os.name").orEmpty().startsWith("Windows")) runCatching {
            val value = IntByReference(1)
            val user32 = Native.load("user32", User32::class.java)
            !user32.SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, value, 0) || value.value != 0
        }.getOrDefault(true) else true
    }
}

/**
 * Fades and slides the element up into place once, when it's first composed. [index] staggers siblings so a
 * group arrives as a cascade; [play] = false shows it immediately (for example rows scrolled into view later).
 */
fun Modifier.svEnter(index: Int = 0, play: Boolean = true, offset: Dp = 14.dp, stepMs: Int = 40, maxDelayMs: Int = 320): Modifier =
    composed {
        if (!play || !SvMotionSettings.enabled) return@composed this
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            delay(minOf(index * stepMs, maxDelayMs).toLong())
            progress.animateTo(1f, tween(420, easing = SvEasing.Decelerate))
        }
        graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = (1f - p) * offset.toPx()
        }
    }

/** Pops in from slightly smaller, for dialogs and floating panels. */
fun Modifier.svPopIn(from: Float = 0.92f): Modifier = composed {
    if (!SvMotionSettings.enabled) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(260, easing = SvEasing.Emphasized)) }
    graphicsLayer {
        val p = progress.value
        alpha = p
        val s = from + (1f - from) * p
        scaleX = s
        scaleY = s
    }
}

/** Shrinks a little while pressed and springs back: tactile feedback for buttons and rows. */
fun Modifier.svPress(interaction: InteractionSource, pressed: Float = 0.96f, hovered: Float = 1f): Modifier = composed {
    if (!SvMotionSettings.enabled) return@composed this
    val isPressed by interaction.collectIsPressedAsState()
    val isHovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        when {
            isPressed -> pressed
            isHovered -> hovered
            else -> 1f
        },
        svSpring()
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Shakes sideways whenever [trigger] changes to a non-null value: "that's not right" for wrong passwords. */
fun Modifier.svShake(trigger: Any?): Modifier = composed {
    if (!SvMotionSettings.enabled) return@composed this
    val offset = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == null) return@LaunchedEffect
        offset.snapTo(0f)
        offset.animateTo(0f, keyframes {
            durationMillis = 420
            -12f at 50
            11f at 110
            -8f at 170
            7f at 230
            -4f at 300
            2f at 360
        })
    }
    graphicsLayer { translationX = offset.value * density }
}

/** A gentle up-and-down float, for empty-state and lock illustrations. */
fun Modifier.svFloat(distance: Dp = 4.dp, periodMs: Int = 2600): Modifier = composed {
    if (!SvMotionSettings.enabled) return@composed this
    val transition = rememberInfiniteTransition(label = "float")
    val t by transition.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(periodMs / 2, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "float"
    )
    graphicsLayer { translationY = t * distance.toPx() }
}

/** Duration that collapses to 0 when motion is off, for transitions built from tween(). */
fun svDuration(ms: Int): Int = if (SvMotionSettings.enabled) ms else 0

/** Pops (grows and springs back) each time [key] changes after the first composition: favorite, copied, revealed. */
fun Modifier.svBump(key: Any?, to: Float = 1.25f): Modifier = composed {
    if (!SvMotionSettings.enabled) return@composed this
    val scale = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        scale.animateTo(to, tween(90, easing = SvEasing.Decelerate))
        scale.animateTo(1f, svSpring())
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
