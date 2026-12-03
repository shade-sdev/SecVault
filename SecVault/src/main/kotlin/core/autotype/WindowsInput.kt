package core.autotype

import com.sun.jna.platform.win32.BaseTSD
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import org.slf4j.LoggerFactory

/** Sends keystrokes to whatever window has focus. */
interface Typer {
    fun type(text: String)
    fun press(key: AutoTypeSequence.Key)
}

/** A window another app owns, identified by its native handle. */
data class TargetWindow(val handle: Long, val title: String)

/** Access to the desktop's windows (foreground window, activation). */
interface Desktop {
    fun foreground(): TargetWindow?
    fun activate(window: TargetWindow): Boolean
    /** Waits until Ctrl/Alt/Shift/Win are released, so they don't modify what is typed. */
    fun waitForModifiersReleased(timeoutMillis: Long = 2000)
}

val isWindowsOs: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows")

/**
 * Types with SendInput in Unicode mode: each character is sent as itself, so the keyboard layout doesn't matter.
 */
class WindowsTyper(private val charDelayMillis: Long = 8) : Typer {

    override fun type(text: String) {
        text.forEach { ch ->
            send(vk = 0, scan = ch.code, flags = WinUser.KEYBDINPUT.KEYEVENTF_UNICODE)
            send(vk = 0, scan = ch.code, flags = WinUser.KEYBDINPUT.KEYEVENTF_UNICODE or WinUser.KEYBDINPUT.KEYEVENTF_KEYUP)
            Thread.sleep(charDelayMillis)
        }
    }

    override fun press(key: AutoTypeSequence.Key) {
        val (vk, extended) = when (key) {
            AutoTypeSequence.Key.TAB -> 0x09 to false
            AutoTypeSequence.Key.ENTER -> 0x0D to false
            AutoTypeSequence.Key.SPACE -> 0x20 to false
            AutoTypeSequence.Key.BACKSPACE -> 0x08 to false
            AutoTypeSequence.Key.ESC -> 0x1B to false
            AutoTypeSequence.Key.UP -> 0x26 to true
            AutoTypeSequence.Key.DOWN -> 0x28 to true
            AutoTypeSequence.Key.LEFT -> 0x25 to true
            AutoTypeSequence.Key.RIGHT -> 0x27 to true
        }
        val ext = if (extended) WinUser.KEYBDINPUT.KEYEVENTF_EXTENDEDKEY else 0
        send(vk = vk, scan = 0, flags = ext)
        send(vk = vk, scan = 0, flags = ext or WinUser.KEYBDINPUT.KEYEVENTF_KEYUP)
        Thread.sleep(charDelayMillis * 3)
    }

    private fun send(vk: Int, scan: Int, flags: Int) {
        val input = WinUser.INPUT()
        input.type = WinDef.DWORD(WinUser.INPUT.INPUT_KEYBOARD.toLong())
        input.input.setType("ki")
        input.input.ki.wVk = WinDef.WORD(vk.toLong())
        input.input.ki.wScan = WinDef.WORD(scan.toLong())
        input.input.ki.dwFlags = WinDef.DWORD(flags.toLong())
        input.input.ki.time = WinDef.DWORD(0)
        input.input.ki.dwExtraInfo = BaseTSD.ULONG_PTR(0)
        User32.INSTANCE.SendInput(WinDef.DWORD(1), arrayOf(input), input.size())
    }
}

class WindowsDesktop : Desktop {

    override fun foreground(): TargetWindow? {
        val hwnd = User32.INSTANCE.GetForegroundWindow() ?: return null
        val buffer = CharArray(512)
        val length = User32.INSTANCE.GetWindowText(hwnd, buffer, buffer.size)
        return TargetWindow(com.sun.jna.Pointer.nativeValue(hwnd.pointer), String(buffer, 0, length))
    }

    override fun activate(window: TargetWindow): Boolean {
        val hwnd = WinDef.HWND(com.sun.jna.Pointer(window.handle))
        User32.INSTANCE.ShowWindow(hwnd, 9) // SW_RESTORE if minimized
        return User32.INSTANCE.SetForegroundWindow(hwnd)
    }

    override fun waitForModifiersReleased(timeoutMillis: Long) {
        val modifiers = intArrayOf(0x10, 0x11, 0x12, 0x5B, 0x5C) // Shift, Ctrl, Alt, LWin, RWin
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline &&
            modifiers.any { User32.INSTANCE.GetAsyncKeyState(it).toInt() and 0x8000 != 0 }
        ) {
            Thread.sleep(20)
        }
    }
}

/**
 * A system-wide hotkey (RegisterHotKey) served by its own thread's message loop.
 */
class GlobalHotkey(
    private val modifiers: Int,
    private val virtualKey: Int,
    private val onPressed: () -> Unit,
) {
    private val logger = LoggerFactory.getLogger(GlobalHotkey::class.java)
    private var threadId = 0

    @Volatile
    var registered = false
        private set

    fun start() {
        if (!isWindowsOs) return
        Thread({
            threadId = Kernel32.INSTANCE.GetCurrentThreadId()
            registered = User32.INSTANCE.RegisterHotKey(null, HOTKEY_ID, modifiers or MOD_NOREPEAT, virtualKey)
            if (!registered) {
                logger.warn("Could not register the Auto-Type hotkey; another app may be using it.")
                return@Thread
            }
            val msg = WinUser.MSG()
            while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                if (msg.message == WM_HOTKEY) {
                    runCatching(onPressed).onFailure { logger.error("Auto-Type failed: ${it.message}", it) }
                }
            }
            User32.INSTANCE.UnregisterHotKey(null, HOTKEY_ID)
        }, "secvault-hotkey").apply { isDaemon = true }.start()
    }

    fun stop() {
        if (threadId != 0) User32.INSTANCE.PostThreadMessage(threadId, WM_QUIT, WinDef.WPARAM(0), WinDef.LPARAM(0))
    }

    companion object {
        const val MOD_ALT = 0x0001
        const val MOD_CONTROL = 0x0002
        const val MOD_SHIFT = 0x0004
        private const val MOD_NOREPEAT = 0x4000
        private const val WM_HOTKEY = 0x0312
        private const val WM_QUIT = 0x0012
        private const val HOTKEY_ID = 0x5EC1
    }
}
