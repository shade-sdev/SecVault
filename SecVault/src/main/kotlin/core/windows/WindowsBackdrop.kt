package core.windows

import androidx.compose.ui.awt.ComposeWindow
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import org.jetbrains.skiko.SkiaLayer
import org.slf4j.LoggerFactory
import java.awt.AlphaComposite
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Container
import java.awt.Graphics
import java.awt.Graphics2D
import javax.swing.JPanel
import java.awt.Color as AwtColor

/**
 * Applies the Windows 11 Mica backdrop (and a dark title bar) to a native window through DWM.
 *
 * Mica needs Windows 11: build 22621+ uses the documented DWMWA_SYSTEMBACKDROP_TYPE, build 22000 the older
 * DWMWA_MICA_EFFECT. On anything else nothing changes and the app keeps its opaque background.
 */
object WindowsBackdrop {

    private val logger = LoggerFactory.getLogger(WindowsBackdrop::class.java)

    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_SYSTEMBACKDROP_TYPE = 38
    private const val DWMWA_MICA_EFFECT = 1029
    private const val DWMWA_CAPTION_COLOR = 35
    private const val DWMWA_COLOR_NONE = 0xFFFFFFFE.toInt() // let the backdrop show in the title bar
    private const val DWMSBT_MAINWINDOW = 2       // Mica: subtle, wallpaper-tinted
    private const val DWMSBT_TRANSIENTWINDOW = 3  // Acrylic: live blur of whatever is behind the window

    @Suppress("FunctionName")
    private interface DwmApi : StdCallLibrary {
        fun DwmSetWindowAttribute(hwnd: HWND, attribute: Int, value: IntByReference, size: Int): Int
        fun DwmExtendFrameIntoClientArea(hwnd: HWND, margins: Margins): Int
    }

    @Structure.FieldOrder("cxLeftWidth", "cxRightWidth", "cyTopHeight", "cyBottomHeight")
    class Margins(
        @JvmField var cxLeftWidth: Int = -1,
        @JvmField var cxRightWidth: Int = -1,
        @JvmField var cyTopHeight: Int = -1,
        @JvmField var cyBottomHeight: Int = -1,
    ) : Structure(), Structure.ByReference

    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    private val dwm: DwmApi? by lazy {
        if (!isWindows) null else runCatching { Native.load("dwmapi", DwmApi::class.java) }.getOrNull()
    }

    private val windowsBuild: Int by lazy {
        if (!isWindows) 0 else runCatching {
            Advapi32Util.registryGetStringValue(
                WinReg.HKEY_LOCAL_MACHINE, "SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion", "CurrentBuildNumber"
            ).toInt()
        }.getOrDefault(0)
    }

    /** True when this Windows version can show Mica. */
    val isMicaSupported: Boolean get() = isWindows && windowsBuild >= 22000 && dwm != null

    /**
     * Prepares a window that is not yet showing so the backdrop can show through it:
     * the Compose (Skia) surface draws with alpha, and Swing's opaque content pane is replaced by one that
     * clears to transparent. This must happen before the window is shown: moving Compose's surface while it
     * is live invalidates its Direct3D device.
     */
    fun prepareTransparency(window: ComposeWindow) {
        if (!isMicaSupported || window.isDisplayable) return
        findSkiaLayer(window)?.transparency = true
        val old = window.contentPane
        val replacement = TransparentContentPane()
        old.components.toList().forEach { child ->
            val constraints = (old.layout as? BorderLayout)?.getConstraints(child) ?: BorderLayout.CENTER
            old.remove(child)
            replacement.add(child, constraints)
        }
        window.contentPane = replacement
        window.rootPane.isOpaque = false
        window.layeredPane.isOpaque = false
    }

    /**
     * Turns on the dark title bar and the backdrop for [window] (which must be showing and prepared with
     * [prepareTransparency]).
     * @return True if the backdrop was applied, so the UI should let it show through.
     */
    fun applyMica(window: ComposeWindow): Boolean {
        val api = dwm ?: return false
        return runCatching {
            val hwnd = HWND(Pointer(window.windowHandle))
            api.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, IntByReference(1), 4)
            if (!isMicaSupported || window.contentPane !is TransparentContentPane) return false

            api.DwmExtendFrameIntoClientArea(hwnd, Margins())
            api.DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, IntByReference(DWMWA_COLOR_NONE), 4)

            // Acrylic gives the see-through, blurred-background look; fall back to Mica on early Windows 11.
            val result = if (windowsBuild >= 22621) {
                api.DwmSetWindowAttribute(hwnd, DWMWA_SYSTEMBACKDROP_TYPE, IntByReference(DWMSBT_TRANSIENTWINDOW), 4)
            } else {
                api.DwmSetWindowAttribute(hwnd, DWMWA_MICA_EFFECT, IntByReference(1), 4)
            }
            result == 0
        }.onFailure { logger.warn("Could not apply the backdrop: {}", it.message) }.getOrDefault(false)
    }

    /** Content pane that clears to fully transparent before its children paint. */
    private class TransparentContentPane : JPanel(BorderLayout()) {
        init {
            background = AwtColor(0, 0, 0, 0)
            isOpaque = false
        }

        override fun paint(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.composite = AlphaComposite.Src
            g2.color = background
            g2.fillRect(0, 0, width, height)
            g2.dispose()
            super.paint(g)
        }
    }

    private fun findSkiaLayer(component: Component): SkiaLayer? {
        if (component is SkiaLayer) return component
        if (component is Container) {
            component.components.forEach { child -> findSkiaLayer(child)?.let { return it } }
        }
        return null
    }

}
