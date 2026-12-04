package ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.FadeTransition
import core.AppState
import core.SessionLockWatcher
import org.slf4j.LoggerFactory
import kotlinx.coroutines.delay
import org.koin.java.KoinJavaComponent.getKoin
import ui.theme.PasswordColors
import ui.theme.SvTypography
import ui.components.secvault.AutoTypePicker
import ui.screens.SecVaultScreen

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

    MaterialTheme(colorScheme = PasswordColors, typography = SvTypography) {
        Navigator(appState.initialScreen()) { navigator: Navigator ->
            // When the vault locks, leave editors and reports (they show decrypted values) for the lock screen.
            val locked = !appState.isMasterPasswordPresent()
            LaunchedEffect(locked) {
                if (locked && navigator.lastItem !is SecVaultScreen && navigator.items.any { it is SecVaultScreen }) {
                    navigator.popUntil { it is SecVaultScreen }
                }
            }
            FadeTransition(navigator)
        }
        AutoTypePicker()
    }
}
