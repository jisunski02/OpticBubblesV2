package dev.jaysonguillen.opticbubbles.sheet

import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/**
 * Draws a [SheetLayout] to an A4 PDF. 1 mm = 72 / 25.4 pt, so printing at 100% scale keeps the physical geometry
 * the scanner expects. The artwork itself is [SheetDrawing], shared with every other platform.
 *
 * [shadedAnswers] is only for testing the scanner: question number -> the choice indexes to fill in.
 */
object AnswerSheetPdf {
    private const val PT_PER_MM = 72f / 25.4f

    fun write(
        layout: SheetLayout,
        out: OutputStream,
        header: SheetHeader = SheetHeader(),
        shadedAnswers: Map<Int, Set<Int>> = emptyMap(),
        /** Drawn over each page after the sheet itself, in the same millimetre units; for test sheets. */
        overlay: ((page: PageLayout, painter: Painter) -> Unit)? = null,
    ) {
        val doc = PdfDocument()
        try {
            val w = (layout.pageWidth * PT_PER_MM).toInt()
            val h = (layout.pageHeight * PT_PER_MM).toInt()
            for (page in layout.pages) {
                val pdfPage = doc.startPage(PdfDocument.PageInfo.Builder(w, h, page.pageIndex + 1).create())
                val painter = CanvasPainter(pdfPage.canvas, PT_PER_MM)
                SheetDrawing.draw(painter, layout, page, header, shadedAnswers)
                overlay?.invoke(page, painter)
                doc.finishPage(pdfPage)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
