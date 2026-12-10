package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cutting a scanned page to the real edges of the paper (CamScanner style), and carrying that box inside the page's JPEG. */
class PaperTrimTest {
    private val layout = SheetLayout.build(SheetSpec(20, 4))
    private val scale = ScanImages.STORED_PX_PER_MM
    private val width = (layout.pageWidth * scale).toInt()
    private val height = (layout.pageHeight * scale).toInt()

    /** A flat page: white paper with the four corner squares, the way the reader straightens a sheet. */
    private fun page(): GrayImage {
        val image = GrayImage(width, height).also { it.pixels.fill(0xF0.toByte()) }
        for (marker in layout.pages[0].markers) {
            for (y in (marker.y * scale).toInt() until ((marker.y + marker.size) * scale).toInt()) {
                for (x in (marker.x * scale).toInt() until ((marker.x + marker.size) * scale).toInt()) image[x, y] = 0
            }
        }
        return image
    }

    /** Paints everything left of/above/right of/below a millimetre line as table: darker than the paper. */
    private fun GrayImage.table(leftMm: Float = 0f, topMm: Float = 0f, rightFromMm: Float = layout.pageWidth, bottomFromMm: Float = layout.pageHeight, shade: Int = 90) {
        for (y in 0 until height) for (x in 0 until width) {
            val xMm = x / scale.toFloat(); val yMm = y / scale.toFloat()
            if (xMm < leftMm || yMm < topMm || xMm >= rightFromMm || yMm >= bottomFromMm) this[x, y] = shade
        }
    }

    private fun assertNear(expected: Int, actual: Int, what: String) = assertTrue(abs(expected - actual) <= 3, "$what: expected about $expected, got $actual")

    @Test
    fun aSheetPrintedOnShorterPaperIsCutWhereThePaperEnds() {
        val flat = page().also { it.table(bottomFromMm = 291f, rightFromMm = 203f) }     // the paper ends 6 mm below and 3 mm right of the squares

        val box = PaperTrim.bounds(flat, layout)

        assertEquals(PaperBox(0, 0, box.right, box.bottom), PaperBox(box.left, box.top, box.right, box.bottom), "nothing is cut at the top or the left")
        assertNear(291 * scale, box.bottom, "bottom")
        assertNear(203 * scale, box.right, "right")
        assertTrue(box.cutsInto(width, height))
    }

    @Test
    fun tableOnEverySideIsCutOff() {
        val flat = page().also { it.table(leftMm = 4f, topMm = 3f, rightFromMm = 205f, bottomFromMm = 292f) }

        val box = PaperTrim.bounds(flat, layout)

        assertNear(4 * scale, box.left, "left")
        assertNear(3 * scale, box.top, "top")
        assertNear(205 * scale, box.right, "right")
        assertNear(292 * scale, box.bottom, "bottom")
    }

    @Test
    fun aSheetPrintedExactlyToTheFrameIsNotCutAtAll() {
        val box = PaperTrim.bounds(page(), layout)

        assertEquals(PaperBox(0, 0, width, height), box)
        assertFalse(box.cutsInto(width, height), "there is nothing to cut off")
    }

    @Test
    fun aSpeckAtTheEdgeOfThePaperDoesNotEndItEarly() {
        val flat = page()
        for (x in 0 until width) flat[x, 8 * scale] = 20                              // one dark line, a pixel thick, 8 mm from the top

        assertEquals(0, PaperTrim.bounds(flat, layout).top)
    }

    @Test
    fun theCornerSquaresAreNeverCutIntoWhateverTheBackgroundIs() {
        val flat = page().also { it.table(leftMm = 9f, topMm = 9f, rightFromMm = 201f, bottomFromMm = 288f, shade = 0) }   // black table right up to the squares

        val box = PaperTrim.bounds(flat, layout)

        assertTrue(box.left <= 10 * scale && box.top <= 10 * scale, "the top-left square is inside: $box")
        assertTrue(box.right >= 200 * scale && box.bottom >= 287 * scale, "the bottom-right square is inside: $box")
    }

    // ---- The box inside the JPEG --------------------------------------------------------------------------------------

    private val tiny = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02, 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
    private val withJfif = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x4A, 0x46) + tiny.copyOfRange(2, tiny.size)

    @Test
    fun theBoxSurvivesBeingWrittenIntoAndReadBackFromAJpeg() {
        val box = PaperBox(5, 12, 1020, 1400)

        assertEquals(box, PaperNote.read(PaperNote.embed(tiny, box)))
        assertEquals(box, PaperNote.read(PaperNote.embed(withJfif, box)))
        val embedded = PaperNote.embed(withJfif, box)
        assertEquals(listOf<Byte>(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()), embedded.take(4), "a JFIF header stays first")
        assertTrue(embedded.size > withJfif.size && embedded.takeLast(5) == withJfif.takeLast(5), "the picture itself is untouched")
    }

    @Test
    fun aPictureWithoutABoxOrNotAJpegGivesNone() {
        assertNull(PaperNote.read(tiny), "an older scan has no box")
        assertNull(PaperNote.read(byteArrayOf(1, 2, 3)))
        assertNull(PaperNote.read(ByteArray(0)))
        val notJpeg = byteArrayOf(9, 9, 9, 9)
        assertEquals(notJpeg.toList(), PaperNote.embed(notJpeg, PaperBox(0, 0, 1, 1)).toList(), "left alone")
    }
}
