package ui.components.design

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** App-wide keyboard shortcuts, raised by the window and handled by whichever screen is showing. */
enum class Shortcut { Search, New, Save, Clone }

object AppShortcuts {
    private val _events = MutableSharedFlow<Shortcut>(extraBufferCapacity = 8)
    val events: SharedFlow<Shortcut> = _events

    fun emit(shortcut: Shortcut) {
        _events.tryEmit(shortcut)
    }
}

/** Window actions the UI can trigger (set up by the window in Main.kt). */
object WindowControls {
    var toggleFullscreen: () -> Unit = {}
    var minimize: () -> Unit = {}
    var bringToFront: () -> Unit = {}
}
