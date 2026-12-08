package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.data.RestoreResult
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import dev.jaysonguillen.opticbubbles.ui.FileChooser
import java.io.File

/**
 * Saves spreadsheets and backups wherever the teacher chooses, and picks files to import. Choosing a backup to restore
 * is handed to [onRestoreFile]; the window does the swap, because it has to rebuild the screens afterwards.
 */
class DesktopDataTransfer(
    private val database: DesktopLocalDatabase,
    private val chooser: FileChooser,
    private val onRestoreFile: (File) -> Unit,
    private val onUndoRestore: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) : DataTransfer {
    private val folder: File get() = database.file.parentFile
    private val lastBackupFile: File get() = File(folder, LAST_BACKUP)

    /** What the app held just before the last restore. */
    val beforeRestoreFile: File get() = File(folder, BEFORE_RESTORE)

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

    override fun backup() {
        val moment = now()
        val target = chooser.save("Save your backup", "OpticBubbles-backup-${Dates.iso(moment).substringBefore(' ')}.db") ?: return
        database.backupTo(target)
        lastBackupFile.writeText(moment.toString())
    }

    override fun restore() {
        val picked = chooser.open("Choose a backup", listOf("db")).firstOrNull() ?: return
        onRestoreFile(picked)
    }

    override fun canUndoRestore(): Boolean = beforeRestoreFile.exists()

    override fun undoRestore() = onUndoRestore()

    override fun lastBackupAt(): Long? = runCatching { lastBackupFile.readText().trim().toLong() }.getOrNull()?.takeIf { it > 0 }

    override fun backupOverdue(): Boolean = lastBackupAt()?.let { now() - it > OVERDUE_MS } ?: true

    private fun safe(name: String) = name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "export" }

    companion object {
        const val BEFORE_RESTORE = "before-restore.db"
        private const val LAST_BACKUP = "last-backup.txt"
        private const val OVERDUE_MS = 14L * 24 * 60 * 60 * 1000
    }
}

/** The one-line note shown after a restore, the same wording as on the phone. */
fun restoreNotice(result: RestoreResult): String = when (result) {
    is RestoreResult.Restored ->
        "Restored ${result.subjects} subject${plural(result.subjects)}, ${result.students} student${plural(result.students)} and ${result.scores} score${plural(result.scores)}"
    is RestoreResult.Rejected -> result.reason
}

private fun plural(count: Int) = if (count == 1) "" else "s"
