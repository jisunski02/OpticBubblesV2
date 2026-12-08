package dev.jaysonguillen.opticbubbles.ui

import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** The desktop's own open and save dialogs. Both block until the teacher answers, so call them from a click handler. */
object DesktopFiles {
    /** Lets the teacher choose files; [extensions] (without dots) narrows what is offered. Empty if they cancel. */
    fun open(title: String, extensions: List<String> = emptyList(), multiple: Boolean = false): List<File> {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.isMultipleMode = multiple
        if (extensions.isNotEmpty()) {
            val allowed = extensions.map { it.lowercase() }
            dialog.setFilenameFilter { _, name -> allowed.any { name.lowercase().endsWith(".$it") } }
            // Windows ignores the filter above but honours a name pattern.
            if (System.getProperty("os.name").orEmpty().startsWith("Windows")) dialog.file = extensions.joinToString(";") { "*.$it" }
        }
        dialog.isVisible = true
        val folder = dialog.directory ?: return emptyList()
        return dialog.files?.takeIf { it.isNotEmpty() }?.toList() ?: dialog.file?.let { listOf(File(folder, it)) } ?: emptyList()
    }

    /** Asks where to save a file called [suggestedName]. Null if they cancel. */
    fun save(title: String, suggestedName: String): File? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = suggestedName
        dialog.isVisible = true
        val folder = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(folder, name)
    }
}
