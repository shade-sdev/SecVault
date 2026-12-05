package ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import core.security.SecurityContext
import kotlinx.coroutines.delay
import ui.components.design.SvAvatar
import ui.theme.*

/**
 * Short welcome after signing in, then the vault.
 */
class LoginSplashScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        var visible by remember { mutableStateOf(false) }
        val name = core.ProfileState.profile.displayName ?: SecurityContext.authenticatedUser?.userName ?: "there"

        LaunchedEffect(Unit) {
            visible = true
            delay(700)
            navigator?.replaceAll(SecVaultScreen())
        }

        Box(Modifier.fillMaxSize().background(SvColors.background), contentAlignment = Alignment.Center) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(SvMotion.slow)) + slideInVertically(tween(SvMotion.slow)) { it / 6 }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                    val avatar = core.ProfileState.avatar
                    if (avatar != null) androidx.compose.foundation.Image(
                        avatar, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.svPopIn(0.6f).size(72.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    ) else SvAvatar(name, size = 72.dp, modifier = Modifier.svPopIn(0.6f))
                    Text("Welcome back, $name", style = SvType.display.copy(color = SvColors.textPrimary))
                    Text("Unlocking your vault…", style = SvType.body.copy(color = SvColors.textMuted))
                }
            }
        }
    }
}
