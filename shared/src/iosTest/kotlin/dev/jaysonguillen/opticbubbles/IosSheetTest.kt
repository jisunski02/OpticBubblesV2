@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.scan.GrayImage
import dev.jaysonguillen.opticbubbles.scan.SheetReader
import dev.jaysonguillen.opticbubbles.scan.SheetReading
import dev.jaysonguillen.opticbubbles.sheet.IosSheetRendering
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosSheetTest {
    @Test
    fun theSheetPdfIsOneA4PageAtTheRightSize() {
        for (spec in listOf(SheetSpec(20, 4), SheetSpec(150, 5))) {
            val info = PdfInspector.inspect(IosSheetRendering.pdf(SheetLayout.build(spec)))
            assertEquals(1, info.pages, "$spec")
            assertTrue(kotlin.math.abs(info.width - 595.28) < 0.6 && kotlin.math.abs(info.height - 841.89) < 0.6, "A4 expected, got ${info.width} x ${info.height}")
        }
    }

    /** The iPhone-drawn PDF, drawn back to pixels like a flat scan, is read exactly by the scanner. */
    @Test
    fun everyShadedSheetThePhoneDrawsReadsBackExactly() {
        val failures = ArrayList<String>()
        for (choices in 3..5) for (n in listOf(20, 37, 50, 75, 100, 101, 125, 150)) {
            val spec = SheetSpec(n, choices)
            val layout = SheetLayout.build(spec)
            val rnd = Random(n * 10 + choices)
            val answers = IntArray(n) { rnd.nextInt(choices) }
            val shaded = (1..n).associateWith { setOf(answers[it - 1]) }
            val flat = PdfInspector.render(IosSheetRendering.pdf(layout, shaded = shaded), layout)
            val frame = framed(flat)
            val result = SheetReader.read(frame, layout, layout.pages[0])
            val want = answers.map { 'A' + it }.joinToString("")
            when {
                result !is SheetReading.Success -> failures += "$n items A-${'A' + choices - 1}: not read ($result)"
                result.answers != want -> failures += "$n items A-${'A' + choices - 1}: wrong at ${want.indices.filter { want[it] != result.answers[it] }.take(8).map { it + 1 }}"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} sheet(s) did not read back: ${failures.take(6)}")
    }

    @Test
    fun blankItemsStayBlank() {
        val layout = SheetLayout.build(SheetSpec(40, 4))
        val shaded = (1..40).filter { it % 3 != 0 }.associateWith { setOf(it % 4) }
        val result = SheetReader.read(framed(PdfInspector.render(IosSheetRendering.pdf(layout, shaded = shaded), layout)), layout, layout.pages[0]) as SheetReading.Success
        for (q in 1..40) assertEquals(if (q % 3 == 0) '_' else 'A' + q % 4, result.answers[q - 1], "item $q")
    }

    @Test
    fun theOnScreenPreviewShowsTheCornerSquaresAndPaper() {
        val layout = SheetLayout.build(SheetSpec(20, 4))
        val previews = IosSheetRendering.previews(layout, widthPx = 1000)
        assertEquals(1, previews.size)
        val image = previews[0]
        assertEquals(1000, image.width)
        assertTrue(kotlin.math.abs(image.height - 1000 * 297.0 / 210) < 2)
        val px = IntArray(image.width * image.height)
        image.readPixels(px)
        fun gray(x: Double, y: Double): Int { val c = px[(y * 1000 / 210).toInt() * image.width + (x * 1000 / 210).toInt()]; return ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3 }
        assertTrue(gray(16.0, 16.0) < 40, "top-left corner square should be black")
        assertTrue(gray(105.0, 285.0) > 220, "empty paper should be white")
    }

    /** The page placed in a larger darker picture, the way a camera sees a sheet on a desk. */
    private fun framed(page: GrayImage, border: Int = 150): GrayImage {
        val out = GrayImage(page.width + 2 * border, page.height + 2 * border, ByteArray((page.width + 2 * border) * (page.height + 2 * border)) { 90.toByte() })
        for (y in 0 until page.height) page.pixels.copyInto(out.pixels, (y + border) * out.width + border, y * page.width, (y + 1) * page.width)
        return out
    }
}
