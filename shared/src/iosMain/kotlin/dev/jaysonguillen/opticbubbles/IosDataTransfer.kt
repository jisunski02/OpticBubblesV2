@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.data.IosLocalDatabase
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeCommaSeparatedText
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.UniformTypeIdentifiers.UTTypeText
import platform.darwin.NSObject

/**
 * Shares spreadsheets, pictures and backups through the system share sheet, and picks files to bring in. Choosing a backup
 * to restore is handed to [onRestoreFile], because the screens have to be rebuilt on the new data afterwards.
 */
class IosDataTransfer(
    private val database: IosLocalDatabase,
    private val onRestoreFile: (path: String) -> Unit,
    private val onUndoRestore: (safetyCopyPath: String) -> Unit,
) : DataTransfer {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val files = NSFileManager.defaultManager

    // The picker only holds its delegate weakly, so it is kept here while the picker is open.
    private var pickerDelegate: PickerDelegate? = null

    override val available = true

    override fun shareText(fileName: String, mimeType: String, text: String) = shareBytes(fileName, mimeType, text.encodeToByteArray())

    override fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray) {
        val url = NSURL.fileURLWithPath(freshFolder() + "/" + safe(fileName))
        writeFile(bytes, url)
        presentShareSheet(listOf(url))
    }

    override fun backup() {
        val now = (NSDate().timeIntervalSince1970 * 1000).toLong()
        val path = freshFolder() + "/OpticBubbles-backup-${Dates.iso(now).substringBefore(' ')}.db"
        database.backupTo(path)
        defaults.setDouble(now.toDouble(), forKey = LAST_BACKUP)
        presentShareSheet(listOf(NSURL.fileURLWithPath(path)))
    }

    override fun restore() = pick(listOf(UTTypeData)) { url -> onRestoreFile(url.path ?: return@pick) }

    override fun pickText(onText: (String) -> Unit) =
        pick(listOf(UTTypePlainText, UTTypeCommaSeparatedText, UTTypeText)) { url ->
            val text = readFile(url)?.decodeToString()?.removePrefix("\uFEFF")
            if (text != null) onText(text)
        }

    override fun canUndoRestore(): Boolean = files.fileExistsAtPath(safetyCopyPath)

    override fun undoRestore() = onUndoRestore(safetyCopyPath)

    override fun lastBackupAt(): Long? = defaults.doubleForKey(LAST_BACKUP).takeIf { it > 0 }?.toLong()

    override fun backupOverdue(): Boolean =
        lastBackupAt()?.let { (NSDate().timeIntervalSince1970 * 1000).toLong() - it > OVERDUE_MS } ?: true

    /** What the app held just before the last restore. */
    val safetyCopyPath: String get() = iosSafetyCopyPath()

    private fun pick(types: List<platform.UniformTypeIdentifiers.UTType>, onPicked: (NSURL) -> Unit) {
        val top = topViewController() ?: return
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val delegate = PickerDelegate { url -> pickerDelegate = null; onPicked(url) }
        pickerDelegate = delegate
        picker.delegate = delegate
        top.presentViewController(picker, animated = true, completion = null)
    }

    /** A temporary folder for the file being shared, emptied first so old exports don't pile up. */
    private fun freshFolder(): String {
        val dir = NSTemporaryDirectory() + "shared"
        files.removeItemAtPath(dir, null)
        files.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return dir
    }

    private fun safe(name: String) = name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "export" }

    private class PickerDelegate(private val onPick: (NSURL) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onPick)
        }
    }

    private companion object {
        const val LAST_BACKUP = "lastBackupAt"
        const val OVERDUE_MS = 14L * 24 * 60 * 60 * 1000
    }
}

/** Where the data from just before the last restore is kept. */
fun iosSafetyCopyPath(): String =
    (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String) + "/before-restore.db"
