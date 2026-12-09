package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import java.io.File

/** Saves the printable answer sheet as a PDF wherever the teacher chooses. */
object DesktopSheetExporter : SheetExporter {
    override fun export(spec: SheetSpec, fileName: String, header: SheetHeader) {
        val safeName = fileName.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "answer-sheet" }
        val chosen = DesktopFiles.save("Save answer sheet", "$safeName.pdf") ?: return
        val target = if (chosen.name.endsWith(".pdf", ignoreCase = true)) chosen else File(chosen.path + ".pdf")
        target.outputStream().use { AnswerSheetPdf.write(SheetLayout.build(spec), it, header) }
    }
}

/** Draws the real PDF, so the preview can't drift from what gets printed. */
object DesktopSheetPreviewer : SheetPreviewer {
    /** About 180 dpi on A4: small print stays readable when zoomed in. */
    private const val WIDTH_PX = 1500

    override fun render(spec: SheetSpec, header: SheetHeader, shaded: Map<Int, Set<Int>>): List<ImageBitmap> =
        AnswerSheetPdf.render(SheetLayout.build(spec), header, WIDTH_PX, shaded).map { it.toComposeImageBitmap() }
}
