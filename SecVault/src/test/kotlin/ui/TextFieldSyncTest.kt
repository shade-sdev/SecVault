package ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import ui.components.design.rememberSyncedTextFieldState
import kotlin.test.Test
import kotlin.test.assertEquals

/** SvTextField keeps its own TextFieldState; these check it stays in step with the caller's value. */
class TextFieldSyncTest {
    private var time = 0L
    private fun ImageComposeScene.frames(n: Int = 3) = repeat(n) { time += 16_000_000; render(time) }

    /** What typing at the end of the field does to its state. */
    private fun TextFieldState.type(text: String) = edit { append(text) }

    @Test
    fun sync() {
        var value by mutableStateOf("start")
        var limit = 100
        var calls = 0
        lateinit var state: TextFieldState
        val scene = ImageComposeScene(100, 100, Density(1f)) {
            state = rememberSyncedTextFieldState(value) { calls++; if (it.length <= limit) value = it }
        }
        try {
            scene.frames()
            assertEquals("start", state.text.toString(), "initial value shown")
            assertEquals(0, calls, "no callback for the initial value")

            state.edit { replace(0, length, "") }; scene.frames()
            state.type("a"); state.type("b"); scene.frames()   // two keystrokes in one frame
            state.type("c"); scene.frames()
            assertEquals("abc", value, "typing reaches the caller")
            assertEquals("abc", state.text.toString())

            value = "xyz"; scene.frames()
            assertEquals("xyz", state.text.toString(), "a value set by the caller is shown")
            val before = calls
            scene.frames()
            assertEquals(before, calls, "showing the caller's value doesn't echo back")
            state.type("1"); scene.frames()
            assertEquals("xyz1", value, "cursor is at the end after a programmatic change")

            limit = 4
            state.type("2"); scene.frames()
            assertEquals("xyz1", value, "caller rejected the change")
            assertEquals("xyz1", state.text.toString(), "rejected input is undone in the field")
        } finally {
            scene.close()
        }
    }
}
