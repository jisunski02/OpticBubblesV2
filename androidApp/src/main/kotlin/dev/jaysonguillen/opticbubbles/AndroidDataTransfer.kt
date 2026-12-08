package dev.jaysonguillen.opticbubbles

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.data.LocalDatabase
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import java.io.File

/**
 * Shares spreadsheets and backups through the Android share sheet. Picking a backup to restore is started by
 * [launchRestorePicker]; the activity does the rest, because it has to rebuild the screens afterwards.
 */
class AndroidDataTransfer(
    private val activity: ComponentActivity,
    private val database: LocalDatabase,
    private val launchRestorePicker: () -> Unit,
    private val startUndoRestore: () -> Unit,
    private val launchTextPicker: (onText: (String) -> Unit) -> Unit,
) : DataTransfer {
    private val prefs = activity.getSharedPreferences("backup", Context.MODE_PRIVATE)

    override val available = true

    override fun shareText(fileName: String, mimeType: String, text: String) {
        val file = File(freshDir(), safe(fileName))
        file.writeText(text, Charsets.UTF_8)
        share(file, mimeType, "Share scores")
    }

    override fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray) {
        val file = File(freshDir(), safe(fileName))
        file.writeBytes(bytes)
        share(file, mimeType, "Share")
    }

    override fun pickText(onText: (String) -> Unit) = launchTextPicker(onText)

    override fun backup() {
        val now = System.currentTimeMillis()
        val file = File(freshDir(), "OpticBubbles-backup-${Dates.iso(now).substringBefore(' ')}.db")
        database.backupTo(file)
        prefs.edit().putLong(LAST_BACKUP, now).apply()
        share(file, "application/octet-stream", "Save your backup")
    }

    override fun restore() = launchRestorePicker()

    override fun canUndoRestore(): Boolean = File(activity.filesDir, BEFORE_RESTORE).exists()

    override fun undoRestore() = startUndoRestore()

    override fun lastBackupAt(): Long? = prefs.getLong(LAST_BACKUP, 0L).takeIf { it > 0 }

    override fun backupOverdue(): Boolean = lastBackupAt()?.let { System.currentTimeMillis() - it > OVERDUE_MS } ?: true

    /** The folder shared files are made in, emptied first so old exports don't pile up. */
    private fun freshDir(): File = File(activity.cacheDir, "backups").apply {
        mkdirs()
        listFiles()?.forEach { it.delete() }
    }

    private fun safe(name: String) = name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "export" }

    private fun share(file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(send, title))
    }

    companion object {
        /** What the app held just before the last restore. */
        const val BEFORE_RESTORE = "before-restore.db"
        private const val LAST_BACKUP = "lastBackupAt"
        private const val OVERDUE_MS = 14L * 24 * 60 * 60 * 1000
    }
}
