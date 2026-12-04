package core.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import org.slf4j.LoggerFactory

/**
 * Tells whether the Windows session is locked (Win+L, lock screen after sleep, switching user).
 */
object WindowsSession {

    private val logger = LoggerFactory.getLogger(WindowsSession::class.java)

    @Suppress("FunctionName")
    private interface Wtsapi32 : StdCallLibrary {
        fun WTSQuerySessionInformationW(
            server: WinNT.HANDLE?,
            sessionId: Int,
            infoClass: Int,
            buffer: PointerByReference,
            bytes: IntByReference
        ): Boolean

        fun WTSFreeMemory(memory: Pointer)

        companion object {
            val INSTANCE: Wtsapi32? = runCatching {
                Native.load("Wtsapi32", Wtsapi32::class.java, W32APIOptions.DEFAULT_OPTIONS)
            }.getOrNull()
        }
    }

    private const val WTS_CURRENT_SESSION = -1
    private const val WTS_SESSION_INFO_EX = 25

    /**
     * WTSINFOEXW: Level (DWORD), then WTSINFOEX_LEVEL1_W at offset 8 (8-byte aligned, it holds LARGE_INTEGERs):
     * SessionId (8), SessionState (12), SessionFlags (16).
     */
    private const val SESSION_FLAGS_OFFSET = 16
    private const val WTS_SESSIONSTATE_LOCK = 0

    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    /** True if the session is locked; false if unlocked or unknown. */
    fun isLocked(): Boolean {
        val api = Wtsapi32.INSTANCE ?: return false
        if (!isWindows) return false
        val buffer = PointerByReference()
        val bytes = IntByReference()
        return try {
            if (!api.WTSQuerySessionInformationW(null, WTS_CURRENT_SESSION, WTS_SESSION_INFO_EX, buffer, bytes)) return false
            val pointer = buffer.value ?: return false
            try {
                bytes.value > SESSION_FLAGS_OFFSET && pointer.getInt(SESSION_FLAGS_OFFSET.toLong()) == WTS_SESSIONSTATE_LOCK
            } finally {
                api.WTSFreeMemory(pointer)
            }
        } catch (e: Throwable) {
            logger.debug("Could not read the session state: {}", e.message)
            false
        }
    }
}
