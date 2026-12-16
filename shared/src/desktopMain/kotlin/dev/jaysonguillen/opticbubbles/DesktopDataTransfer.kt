package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import dev.jaysonguillen.opticbubbles.ui.FileChooser

/** Saves spreadsheets and pictures wherever the teacher chooses, and picks files to import. */
class DesktopDataTransfer(private val chooser: FileChooser) : DataTransfer {
    override val available = true

    override fun shareText(fileName: String, mimeType: String, text: String) {
        val target = chooser.save("Save scores", safe(fileName)) ?: return
        target.writeText(text, Charsets.UTF_8)
    }

    override fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray) {
        val target = chooser.save("Save", safe(fileName)) ?: return
        target.writeBytes(bytes)
    }

    override fun pickText(onText: (String) -> Unit) {
        val picked = chooser.open("Choose a class list", listOf("csv", "txt")).firstOrNull() ?: return
        val text = runCatching { picked.readText(Charsets.UTF_8).removePrefix("﻿") }.getOrNull() ?: return
        onText(text)
    }

    private fun safe(name: String) = name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "export" }
}
