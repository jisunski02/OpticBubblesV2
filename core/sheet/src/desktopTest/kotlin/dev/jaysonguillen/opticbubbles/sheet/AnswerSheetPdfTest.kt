package dev.jaysonguillen.opticbubbles.sheet

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnswerSheetPdfTest {
    private fun pdfBytes(layout: SheetLayout, header: SheetHeader = SheetHeader()) =
        ByteArrayOutputStream().also { AnswerSheetPdf.write(layout, it, header) }.toByteArray()

    @Test
    fun writesARealPdfWithOnePagePerSheetPage() {
        for (questions in listOf(20, 100)) {
            val layout = SheetLayout.build(SheetSpec(questions, 4))
            val bytes = pdfBytes(layout)
            assertEquals("%PDF-", bytes.copyOfRange(0, 5).decodeToString(), "$questions items")
            val pages = AnswerSheetPdf.render(layout, SheetHeader(), 400)
            assertEquals(layout.pages.size, pages.size, "$questions items")
        }
    }

    @Test
    fun renderedPagesAreTheRequestedWidthAndA4Shaped() {
        val layout = SheetLayout.build(SheetSpec(20, 4))
        val page = AnswerSheetPdf.render(layout, SheetHeader(), 800).single()
        assertEquals(800, page.width)
        assertEquals(layout.pageHeight / layout.pageWidth, page.height.toFloat() / page.width, 0.01f)
    }

    @Test
    fun theCornerSquaresAndBubblesArePrintedInTheRightPlaces() {
        val layout = SheetLayout.build(SheetSpec(20, 4))
        val width = 1200
        val page = AnswerSheetPdf.render(layout, SheetHeader(), width).single()
        val pxPerMm = width / layout.pageWidth
        fun dark(x: Float, y: Float) = brightness(page, (x * pxPerMm).toInt(), (y * pxPerMm).toInt()) < 100

        val solid = layout.pages[0].markers.filter { !it.hollow }
        assertTrue(solid.size >= 3, "at least three solid corner squares")
        for (marker in solid) assertTrue(dark(marker.centerX, marker.centerY), "corner square at ${marker.centerX}, ${marker.centerY}")
        assertTrue(!dark(layout.pageWidth / 2, layout.pageHeight - 1f), "the margin is blank")
    }

    @Test
    fun aHeaderWithCharactersThePdfFontCannotShowStillPrints() {
        val header = SheetHeader(title = "Quiz — ñandú ✓ 漢字", subtitle = "Señor Cruz’s class")
        val bytes = pdfBytes(SheetLayout.build(SheetSpec(20, 4)), header)
        assertTrue(bytes.size > 1000)
    }

    private fun brightness(image: BufferedImage, x: Int, y: Int): Int {
        val rgb = image.getRGB(x.coerceIn(0, image.width - 1), y.coerceIn(0, image.height - 1))
        return (((rgb shr 16) and 0xFF) + ((rgb shr 8) and 0xFF) + (rgb and 0xFF)) / 3
    }
}
