package ui.components.forms.passwordmgnt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.koin.koinScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.rememberToasterState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import core.bestEffort
import core.models.FormType
import core.models.UiState
import core.models.view.NoteView
import kotlinx.coroutines.delay
import ui.components.design.SvIconButton
import ui.components.design.SvTextField
import ui.components.design.rememberSvRichTextState
import ui.components.forms.EditorScaffold
import ui.components.forms.EditorSection
import ui.theme.*
import viewmodel.PasswordMgntScreenModel
import kotlin.time.Duration.Companion.seconds

class NoteForm(note: NoteView?, formType: FormType) : Screen {

    private val _note = note
    private val _formType = formType

    companion object {
        /** Excel cells hold at most 32,767 characters; notes must fit in a backup cell. */
        const val MAX_NOTE_LENGTH = 30_000
    }

    @Composable
    override fun Content() {
        val screenModel = koinScreenModel<PasswordMgntScreenModel>()
        val saveState by screenModel.passwordState.collectAsState()
        val navigator = LocalNavigator.current
        val toaster = rememberToasterState()
        val state = rememberSvRichTextState()
        val titleFocus = remember { FocusRequester() }
        val creating = _formType == FormType.CREATION

        var title by remember { mutableStateOf(_note?.title.orEmpty()) }
        var titleError by remember { mutableStateOf<String?>(null) }
        var bodyError by remember { mutableStateOf<String?>(null) }
        var initialBody by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(Unit) {
            _note?.let { state.setMarkdown(it.content) }
            initialBody = state.toMarkdown()
            if (creating) bestEffort { titleFocus.requestFocus() }
        }

        val dirty = title != _note?.title.orEmpty() || (initialBody != null && state.toMarkdown() != initialBody)

        fun save() {
            val content = state.toMarkdown()
            titleError = if (title.isBlank()) "Title is required" else null
            bodyError = if (content.length > MAX_NOTE_LENGTH) "Too long: ${content.length} of $MAX_NOTE_LENGTH characters" else null
            if (titleError == null && bodyError == null) {
                screenModel.saveNote(_note?.id, title, content, _formType)
            }
        }

        EditorScaffold(
            title = if (creating && _note != null) "Clone note" else if (creating) "New note" else "Edit note",
            subtitle = if (creating) "Saved encrypted in your vault" else _note?.title.orEmpty(),
            icon = Icons.AutoMirrored.Filled.StickyNote2,
            saving = saveState is UiState.Loading,
            dirty = dirty,
            onSave = ::save,
            onClose = { navigator?.pop() }
        ) {
            SvTextField(
                value = title,
                onValueChange = { title = it; titleError = null },
                label = "Title",
                leadingIcon = Icons.Default.Title,
                placeholder = "e.g. Wi-Fi at home",
                required = true,
                error = titleError,
                focusRequester = titleFocus,
                modifier = Modifier.fillMaxWidth()
            )

            EditorSection("Note") {
                // Formatting toolbar: only styles that survive the Markdown round trip.
                Row(horizontalArrangement = Arrangement.spacedBy(SvSpace.xs), verticalAlignment = Alignment.CenterVertically) {
                    val span = state.currentSpanStyle
                    FormatButton(Icons.Default.FormatBold, "Bold", span.fontWeight == FontWeight.Bold) {
                        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    }
                    FormatButton(Icons.Default.FormatItalic, "Italic", span.fontStyle == FontStyle.Italic) {
                        state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    }
                    FormatButton(Icons.Default.FormatStrikethrough, "Strikethrough", span.textDecoration?.contains(TextDecoration.LineThrough) == true) {
                        state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    }
                    FormatButton(Icons.Default.Code, "Code", state.isCodeSpan) { state.toggleCodeSpan() }
                    Spacer(Modifier.width(SvSpace.sm))
                    FormatButton(Icons.AutoMirrored.Filled.FormatListBulleted, "Bulleted list", state.isUnorderedList) { state.toggleUnorderedList() }
                    FormatButton(Icons.Default.FormatListNumbered, "Numbered list", state.isOrderedList) { state.toggleOrderedList() }
                }

                CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                    BasicRichTextEditor(
                        state = state,
                        textStyle = SvType.body.copy(color = SvColors.textPrimary),
                        cursorBrush = SolidColor(SvColors.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 260.dp)
                            .clip(SvShapes.md)
                            .background(SvColors.elevated)
                            .border(1.dp, if (bodyError != null) SvColors.danger else SvColors.border, SvShapes.md)
                            .padding(SvSpace.md)
                    )
                }
                bodyError?.let { Text(it, style = SvType.caption.copy(color = SvColors.danger)) }
            }
        }

        Toaster(state = toaster, alignment = Alignment.BottomEnd, darkTheme = true, showCloseButton = true, richColors = true)

        when (val current = saveState) {
            is UiState.Success -> LaunchedEffect(current) {
                toaster.show(if (creating) "Note added" else "Note updated", type = ToastType.Success, duration = 2.seconds)
                delay(400)
                navigator?.pop()
            }

            is UiState.Error -> LaunchedEffect(current) {
                toaster.show(current.message, type = ToastType.Error, duration = 5.seconds)
                screenModel.clearError()
            }

            else -> {}
        }
    }

}

@Composable
private fun FormatButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(SvShapes.sm).background(if (active) SvColors.accentContainer else SvColors.elevated.copy(alpha = 0f))
    ) {
        SvIconButton(icon, label, onClick = onClick, tint = if (active) SvColors.accent else SvColors.textSecondary, size = 32)
    }
}
