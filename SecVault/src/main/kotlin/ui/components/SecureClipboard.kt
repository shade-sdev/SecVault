package ui.components

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long a copied value stays on the clipboard. */
const val CLIPBOARD_CLEAR_MILLIS = 30_000L

/** Outlives any screen, so the clipboard is still cleared after navigating away. */
private val clipboardScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/**
 * Copies [text] and clears the clipboard after [CLIPBOARD_CLEAR_MILLIS], unless something else was copied since.
 */
fun ClipboardManager.copySecret(text: String) {
    setText(AnnotatedString(text))
    clipboardScope.launch {
        delay(CLIPBOARD_CLEAR_MILLIS)
        if (getText()?.text == text) {
            setText(AnnotatedString(""))
        }
    }
}
