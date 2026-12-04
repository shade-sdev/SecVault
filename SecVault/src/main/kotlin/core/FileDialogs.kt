package core

import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** Native open/save dialogs. Return null when the user cancels. */
object FileDialogs {

    fun open(title: String): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply { isVisible = true }
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, name).takeIf { it.isFile }
    }

    /** Adds [extension] to the chosen name when it's missing (null keeps the name as typed). */
    fun save(title: String, defaultName: String, extension: String? = null): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
            file = defaultName
            isVisible = true
        }
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        val fileName = if (extension == null || name.endsWith(".$extension", ignoreCase = true)) name else "$name.$extension"
        return File(dir, fileName)
    }
}
