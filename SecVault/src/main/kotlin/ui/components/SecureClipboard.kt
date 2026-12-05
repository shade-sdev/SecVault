package ui.components

import core.bestEffort
import kotlinx.coroutines.*
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

/** How long a copied value stays on the clipboard. */
const val CLIPBOARD_CLEAR_MILLIS = 30_000L

/** Outlives any screen, so the clipboard is still cleared after navigating away. */
private val clipboardScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private val systemClipboard get() = Toolkit.getDefaultToolkit().systemClipboard

/** The clipboard's text, or null when it holds something else or another app has it locked. */
private fun clipboardText(): String? = try {
    systemClipboard.getData(DataFlavor.stringFlavor) as? String
} catch (_: Exception) {
    null
}

/**
 * Copies [text] and clears the clipboard after [CLIPBOARD_CLEAR_MILLIS], unless something else was copied since.
 */
fun copySecret(text: String) {
    bestEffort { systemClipboard.setContents(StringSelection(text), null) }
    clipboardScope.launch {
        delay(CLIPBOARD_CLEAR_MILLIS)
        if (clipboardText() == text) {
            bestEffort { systemClipboard.setContents(StringSelection(""), null) }
        }
    }
}
