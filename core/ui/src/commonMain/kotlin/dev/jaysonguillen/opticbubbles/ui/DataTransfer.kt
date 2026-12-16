package dev.jaysonguillen.opticbubbles.ui

/** Getting data off the phone and back on: spreadsheet exports, pictures and imported files. (The school's server keeps the records, so there is no backup or restore.) */
interface DataTransfer {
    val available: Boolean

    /** Shares a text file, e.g. scores as a CSV spreadsheet. */
    fun shareText(fileName: String, mimeType: String, text: String)

    /** Shares a file, e.g. a picture of a marked sheet. */
    fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray)

    /** Lets the teacher choose a text or CSV file and hands back what it contains. */
    fun pickText(onText: (String) -> Unit)
}

/** For platforms that can't do it yet. */
object NoDataTransfer : DataTransfer {
    override val available = false
    override fun shareText(fileName: String, mimeType: String, text: String) = Unit
    override fun shareBytes(fileName: String, mimeType: String, bytes: ByteArray) = Unit
    override fun pickText(onText: (String) -> Unit) = Unit
}
