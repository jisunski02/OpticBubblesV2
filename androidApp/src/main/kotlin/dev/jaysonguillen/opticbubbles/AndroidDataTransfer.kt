package dev.jaysonguillen.opticbubbles

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import java.io.File

/** Shares spreadsheets and pictures through the Android share sheet, and picks a text file to import. */
class AndroidDataTransfer(
    private val activity: ComponentActivity,
    private val launchTextPicker: (onText: (String) -> Unit) -> Unit,
) : DataTransfer {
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

    /** The folder shared files are made in, emptied first so old exports don't pile up. */
    private fun freshDir(): File = File(activity.cacheDir, "exports").apply {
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
}
