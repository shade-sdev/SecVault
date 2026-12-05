package ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import core.ProfileState
import ui.theme.SvEasing
import ui.theme.svDuration

/**
 * The background image chosen on the Profile page, drawn behind every screen: cropped to fill the window,
 * blurred for a frosted-glass look and faded to the chosen strength over the app's gradient. A dark wash on top
 * keeps text readable; the translucent panels then read as glass over it. Nothing is drawn without an image.
 */
@Composable
fun WindowBackground() {
    val profile = ProfileState.profile
    val opacity by animateFloatAsState(profile.backgroundOpacity, tween(svDuration(250)))
    Crossfade(ProfileState.background, animationSpec = tween(svDuration(500), easing = SvEasing.Emphasized), label = "background") { image ->
        if (image != null) Box(Modifier.fillMaxSize()) {
            Image(
                image, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
                    // Slightly larger than the window, so the blurred edges never show.
                    .graphicsLayer { scaleX = 1.06f; scaleY = 1.06f; alpha = opacity }
                    .blur(profile.backgroundBlur.dp, BlurredEdgeTreatment.Rectangle)
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x59000000), Color(0x33000000), Color(0x66000000)))
                )
            )
        }
    }
}
