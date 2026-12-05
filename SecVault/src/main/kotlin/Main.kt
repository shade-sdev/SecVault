import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import core.AppState
import core.UpdaterBootstrap
import core.windows.WindowsBackdrop
import core.autotype.AutoTypeService
import di.appModule
import di.repositoryModule
import di.viewModelModule
import org.koin.core.context.GlobalContext.startKoin
import ui.App
import ui.components.design.AppShortcuts
import ui.components.design.Shortcut
import ui.components.design.WindowControls
import ui.theme.SvBrushes
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.imageio.ImageIO
import javax.swing.WindowConstants

/**
 * Main entry point of the application.
 * Initializes Koin for dependency injection and sets up the main application window.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // The backdrop needs a rendering surface whose alpha Windows' compositor respects. Compose's default on
    // Windows (Direct3D) composites as opaque, so use OpenGL when the backdrop is available.
    if (WindowsBackdrop.isMicaSupported && System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "OPENGL")
    }

    // A release may ship a new updater under a staging name; put it in place.
    UpdaterBootstrap.installStagedUpdaterAsync()

    // Started once, outside composition.
    val koin = startKoin {
        modules(appModule, repositoryModule, viewModelModule)
    }.koin
    val appState = koin.get<AppState>()
    val autoType = koin.get<AutoTypeService>()
    autoType.startHotkey()

    // SSH agent integration: add keys after unlocking, remove them when the vault locks or the app exits.
    val sshAgent = koin.get<core.ssh.SshAgentService>()
    appState.addLockListener { unlocked ->
        Thread({
            if (unlocked) kotlinx.coroutines.runBlocking { sshAgent.addKeysOnUnlock() } else sshAgent.removeKeysOnLock()
        }, "ssh-agent").apply { isDaemon = true }.start()
    }
    Runtime.getRuntime().addShutdownHook(Thread { sshAgent.removeKeysOnLock() })

    application {
        var mica by remember { mutableStateOf(false) }
        var composeWindow by remember { mutableStateOf<ComposeWindow?>(null) }
        var lastPlacement by remember { mutableStateOf(WindowPlacement.Floating) }

        fun toggleFullscreen() {
            val window = composeWindow ?: return
            if (window.placement == WindowPlacement.Fullscreen) {
                window.placement = lastPlacement
            } else {
                lastPlacement = window.placement
                window.placement = WindowPlacement.Fullscreen
            }
        }
        WindowControls.toggleFullscreen = ::toggleFullscreen
        WindowControls.minimize = { composeWindow?.isMinimized = true }
        WindowControls.bringToFront = {
            composeWindow?.let {
                it.isMinimized = false
                it.toFront()
                it.requestFocus()
            }
        }

        // A native window built by hand, so the backdrop transparency can be prepared before it is shown.
        // Windows handles dragging, snapping, resizing and maximizing.
        Window(
            onPreviewKeyEvent = { event ->
                appState.recordActivity()
                if (event.type != KeyEventType.KeyDown) return@Window false
                if (event.key == Key.F11) {
                    toggleFullscreen(); return@Window true
                }
                if (!event.isCtrlPressed) return@Window false
                when (event.key) {
                    Key.L -> { appState.clearMasterPassword(); true }
                    Key.F -> { AppShortcuts.emit(Shortcut.Search); true }
                    Key.N -> { AppShortcuts.emit(Shortcut.New); true }
                    Key.S -> { AppShortcuts.emit(Shortcut.Save); true }
                    Key.D -> { AppShortcuts.emit(Shortcut.Clone); true }
                    else -> false
                }
            },
            create = {
                ComposeWindow().apply {
                    title = "SecVault"
                    runCatching { iconImage = ImageIO.read(javaClass.getResource("/assets/icon.png")) }
                    size = Dimension(1240, 780)
                    minimumSize = Dimension(1040, 640)
                    setLocationRelativeTo(null)
                    defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
                    addWindowListener(object : WindowAdapter() {
                        override fun windowClosing(e: WindowEvent) {
                            autoType.stopHotkey()
                            exitApplication()
                        }
                    })
                    WindowsBackdrop.prepareTransparency(this)
                    composeWindow = this
                }
            },
            dispose = { it.dispose() }
        ) {
            LaunchedEffect(Unit) { mica = WindowsBackdrop.applyMica(window) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Over the backdrop, a translucent tint keeps the app's colors while the blur shows through.
                    .background(if (mica) SvBrushes.windowOverMica else SvBrushes.window)
                    .onPointerEvent(PointerEventType.Move) { appState.recordActivity() }
                    .onPointerEvent(PointerEventType.Press) { appState.recordActivity() }
                    .onPointerEvent(PointerEventType.Scroll) { appState.recordActivity() }
            ) {
                App()
            }
        }
    }
}
