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
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import core.security.SecurityContext
import kotlinx.coroutines.delay
import ui.components.design.SvAvatar
import ui.theme.SvColors
import ui.theme.SvMotion
import ui.theme.SvSpace
import ui.theme.SvType

/**
 * Short welcome after signing in, then the vault.
 */
class LoginSplashScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        var visible by remember { mutableStateOf(false) }
        val name = SecurityContext.authenticatedUser?.userName ?: "there"

        LaunchedEffect(Unit) {
            visible = true
            delay(900)
            navigator?.replaceAll(SecVaultScreen())
        }

        Box(Modifier.fillMaxSize().background(SvColors.background), contentAlignment = Alignment.Center) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(SvMotion.slow)) + slideInVertically(tween(SvMotion.slow)) { it / 6 }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(SvSpace.lg)) {
                    SvAvatar(name, size = 72.dp)
                    Text("Welcome back, $name", style = SvType.display.copy(color = SvColors.textPrimary))
                    Text("Unlocking your vault…", style = SvType.body.copy(color = SvColors.textMuted))
                }
            }
        }
    }
}
