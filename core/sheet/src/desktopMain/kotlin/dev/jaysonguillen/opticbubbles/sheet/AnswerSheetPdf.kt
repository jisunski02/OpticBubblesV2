package dev.jaysonguillen.opticbubbles.sheet

import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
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
        PDDocument().use { document ->
            val width = layout.pageWidth * PT_PER_MM
            val height = layout.pageHeight * PT_PER_MM
            for (page in layout.pages) {
                val pdfPage = PDPage(PDRectangle(width, height))
                document.addPage(pdfPage)
                PDPageContentStream(document, pdfPage).use { stream ->
                    val painter = PdfPainter(stream, height)
                    SheetDrawing.draw(painter, layout, page, header, shadedAnswers)
                    overlay?.invoke(page, painter)
                }
            }
            document.save(out)
        }
    }

    /** The sheet as it prints, one picture per page, [widthPx] pixels wide. Drawn from the real PDF so a preview can't drift from the print. */
    fun render(layout: SheetLayout, header: SheetHeader, widthPx: Int, shadedAnswers: Map<Int, Set<Int>> = emptyMap()): List<BufferedImage> {
        val bytes = ByteArrayOutputStream().also { write(layout, it, header, shadedAnswers) }.toByteArray()
        return Loader.loadPDF(bytes).use { document ->
            val renderer = PDFRenderer(document)
            List(document.numberOfPages) { index ->
                val pageWidthPt = document.getPage(index).mediaBox.width
                renderer.renderImage(index, widthPx / pageWidthPt)
            }
        }
    }

    /** Writes the artwork into a PDF page; PDF's origin is the bottom-left corner, so y is flipped. */
    private class PdfPainter(private val stream: PDPageContentStream, private val pageHeight: Float) : Painter {
        private val regular = PDType1Font(Standard14Fonts.FontName.HELVETICA)
        private val bold = PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)

        private fun x(mm: Float) = mm * PT_PER_MM
        private fun y(mm: Float) = pageHeight - mm * PT_PER_MM
        private fun paint(argb: Int) = Color(argb, true).let { Color(it.red, it.green, it.blue) }

        override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) {
            stream.setNonStrokingColor(paint(color))
            stream.addRect(x(x), y(y + h), w * PT_PER_MM, h * PT_PER_MM)
            stream.fill()
        }

        override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) {
            stream.setNonStrokingColor(paint(color))
            circle(x(cx), y(cy), r * PT_PER_MM)
            stream.fill()
        }

        override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) {
            stream.setStrokingColor(paint(color))
            stream.setLineWidth(width * PT_PER_MM)
            circle(x(cx), y(cy), r * PT_PER_MM)
            stream.stroke()
        }

        override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {
            stream.setStrokingColor(paint(color))
            stream.setLineWidth(width * PT_PER_MM)
            stream.setLineCapStyle(1)
            stream.moveTo(x(x1), y(y1))
            stream.lineTo(x(x2), y(y2))
            stream.stroke()
            stream.setLineCapStyle(0)
        }

        override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) {
            stream.setStrokingColor(paint(color))
            stream.setLineWidth(width * PT_PER_MM)
            val left = x(x); val right = x(x + w); val top = y(y); val bottom = y(y + h)
            val r = radius * PT_PER_MM
            val k = r * KAPPA
            stream.moveTo(left + r, top)
            stream.lineTo(right - r, top)
            stream.curveTo(right - r + k, top, right, top - r + k, right, top - r)
            stream.lineTo(right, bottom + r)
            stream.curveTo(right, bottom + r - k, right - r + k, bottom, right - r, bottom)
            stream.lineTo(left + r, bottom)
            stream.curveTo(left + r - k, bottom, left, bottom + r - k, left, bottom + r)
            stream.lineTo(left, top - r)
            stream.curveTo(left, top - r + k, left + r - k, top, left + r, top)
            stream.closePath()
            stream.stroke()
        }

        override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) {
            val font = if (bold) this.bold else regular
            val safe = encodable(font, text)
            if (safe.isEmpty()) return
            val sizePt = size * PT_PER_MM
            val widthPt = font.getStringWidth(safe) / 1000f * sizePt
            val left = when (align) {
                TextAlign.LEFT -> x(x)
                TextAlign.CENTER -> x(x) - widthPt / 2f
                TextAlign.RIGHT -> x(x) - widthPt
            }
            stream.setNonStrokingColor(paint(color))
            stream.beginText()
            stream.setFont(font, sizePt)
            stream.newLineAtOffset(left, y(y))
            stream.showText(safe)
            stream.endText()
        }

        /** A circle as four curves, centred at ([cx], [cy]) in points. */
        private fun circle(cx: Float, cy: Float, r: Float) {
            val k = r * KAPPA
            stream.moveTo(cx + r, cy)
            stream.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
            stream.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
            stream.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
            stream.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
            stream.closePath()
        }

        /** The standard PDF fonts only cover Western characters; anything else prints as a question mark instead of failing. */
        private fun encodable(font: PDType1Font, text: String): String = buildString {
            for (ch in text) append(if (runCatching { font.encode(ch.toString()) }.isSuccess) ch else '?')
        }

        private companion object {
            /** How far along a quarter-circle's tangent the Bezier control points sit. */
            const val KAPPA = 0.5522847f
        }
    }
}
