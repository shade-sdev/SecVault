package ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import cafe.adriel.voyager.core.stack.StackEvent
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.ScreenTransition
import core.AppState
import core.SessionLockWatcher
import kotlinx.coroutines.delay
import org.koin.java.KoinJavaComponent.getKoin
import org.slf4j.LoggerFactory
import ui.components.secvault.AutoTypePicker
import ui.screens.SecVaultScreen
import ui.theme.PasswordColors
import ui.theme.SvEasing
import ui.theme.SvTypography
import ui.theme.svDuration

/**
 * Root composable: theme, navigation and the auto-lock watcher.
 */
@Composable
fun App() {
    val appState = getKoin().get<AppState>()

    // Auto-lock: wipe the vault key when idle, when Windows locks, or after sleep.
    LaunchedEffect(Unit) {
        val watcher = SessionLockWatcher(appState)
        while (true) {
            delay(3_000)
            val reason = watcher.tick()
            if (reason != null) LoggerFactory.getLogger("AutoLock").info("Vault locked because {}.", reason)
        }
    }

    // Load the signed-in user's profile (name, picture, background); clear it on sign-out.
    val user = core.security.SecurityContext.authenticatedUser
    LaunchedEffect(user?.id?.value) { core.ProfileState.load(user?.id?.value, user?.email.orEmpty()) }

    MaterialTheme(colorScheme = PasswordColors, typography = SvTypography) {
        Navigator(appState.initialScreen()) { navigator: Navigator ->
            // When the vault locks, leave editors and reports (they show decrypted values) for the lock screen.
            val locked = !appState.isMasterPasswordPresent()
            LaunchedEffect(locked) {
                if (locked && navigator.lastItem !is SecVaultScreen && navigator.items.any { it is SecVaultScreen }) {
                    navigator.popUntil { it is SecVaultScreen }
                }
            }
            // Forward: the new screen slides in from the right and settles; back: the reverse. Replacing the
            // whole stack (sign in, sign out) is a soft zoom instead.
            ScreenTransition(navigator, transition = {
                val enter = tween<Float>(svDuration(340), easing = SvEasing.Emphasized)
                val exit = tween<Float>(svDuration(180), easing = SvEasing.Accelerate)
                val slideEnter = tween<androidx.compose.ui.unit.IntOffset>(svDuration(340), easing = SvEasing.Emphasized)
                when (navigator.lastEvent) {
                    StackEvent.Push -> (slideInHorizontally(slideEnter) { it / 14 } + fadeIn(enter) + scaleIn(enter, 0.99f)) togetherWith
                            (fadeOut(exit) + scaleOut(exit, 0.985f))
                    StackEvent.Pop -> (slideInHorizontally(slideEnter) { -it / 14 } + fadeIn(enter)) togetherWith
                            (slideOutHorizontally(tween(svDuration(180), easing = SvEasing.Accelerate)) { it / 14 } + fadeOut(exit))
                    else -> (fadeIn(enter) + scaleIn(enter, 1.02f)) togetherWith (fadeOut(exit) + scaleOut(exit, 0.98f))
                }
            })
        }
        AutoTypePicker()
    }
}
