package ui.components.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import ui.theme.SvColors

/** Rich text state styled for the SecVault theme (links, inline code, list indents). */
@Composable
fun rememberSvRichTextState(): RichTextState {
    val state = rememberRichTextState()
    remember(state) {
        state.config.linkColor = SvColors.accent
        state.config.codeSpanColor = SvColors.onAccentContainer
        state.config.codeSpanBackgroundColor = SvColors.elevated
        state.config.codeSpanStrokeColor = SvColors.border
        state.config.listIndent = 24
    }
    return state
}
