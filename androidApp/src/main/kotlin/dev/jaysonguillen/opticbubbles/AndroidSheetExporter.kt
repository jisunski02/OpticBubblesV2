package dev.jaysonguillen.opticbubbles

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import java.io.File

class AndroidSheetExporter(private val context: Context) : SheetExporter {
    override fun export(spec: SheetSpec, fileName: String, header: SheetHeader) {
        val dir = File(context.cacheDir, "sheets").apply { mkdirs() }
        val safeName = fileName.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "answer-sheet" }
        val file = File(dir, "$safeName.pdf")
        file.outputStream().use { AnswerSheetPdf.write(SheetLayout.build(spec), it, header) }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share answer sheet"))
    }
}
