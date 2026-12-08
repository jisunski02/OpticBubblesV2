package dev.jaysonguillen.opticbubbles.ui

/** Getting data off the phone and back on: spreadsheet exports and whole-app backups. Android only for now. */
interface DataTransfer {
    val available: Boolean

    /** Shares a text file, e.g. scores as a CSV spreadsheet. */
    fun shareText(fileName: String, mimeType: String, text: String)

    /** Shares a file, e.g. a picture of a marked sheet. */
    fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray)

    /** Lets the teacher choose a text or CSV file and hands back what it contains. */
    fun pickText(onText: (String) -> Unit)

    /** Shares a copy of everything in the app as one file. */
    fun backup()

    /** Lets the teacher pick a backup file, then replaces everything in the app with it if the file is valid. */
    fun restore()

    /** True when a restore has been done and the data from just before it is still kept. */
    fun canUndoRestore(): Boolean

    /** Puts back the data that was in the app before the last restore. */
    fun undoRestore()

    /** When this phone last made a backup (epoch milliseconds), or null if never. */
    fun lastBackupAt(): Long?

    /** True when it has been a long time (or forever) since the last backup. */
    fun backupOverdue(): Boolean
}

/** For platforms that can't do it yet. */
object NoDataTransfer : DataTransfer {
    override val available = false
    override fun shareText(fileName: String, mimeType: String, text: String) = Unit
    override fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray) = Unit
    override fun pickText(onText: (String) -> Unit) = Unit
    override fun backup() = Unit
    override fun restore() = Unit
    override fun canUndoRestore() = false
    override fun undoRestore() = Unit
    override fun lastBackupAt(): Long? = null
    override fun backupOverdue() = false
}
