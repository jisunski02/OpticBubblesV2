package dev.jaysonguillen.opticbubbles.sheet

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.scan.SheetScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class ResultImageTest {
    private val px = 8.0

    @Before fun load() { assertTrue(SheetScanner.ensureLoaded()) }

    private fun renderPage(layout: SheetLayout, pageIndex: Int): Mat {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, "result-test-${layout.spec.questions}.pdf")
        file.outputStream().use { AnswerSheetPdf.write(layout, it) }
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(pageIndex).use { page ->
                    val bmp = Bitmap.createBitmap((layout.pageWidth * px).toInt(), (layout.pageHeight * px).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val rgba = Mat(); Utils.bitmapToMat(bmp, rgba)
                    val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                    return gray
                }
            }
        }
    }

    private fun shade(sheet: Mat, p: PageLayout, marks: Map<Int, Set<Int>>) {
        for (b in p.bubbles) if (b.choiceIndex in (marks[b.question] ?: continue)) {
            Imgproc.circle(sheet, Point(b.cx * px, b.cy * px), (2.0 * px).roundToInt(), Scalar(25.0), -1)
        }
    }

    private fun isGreen(c: Int) = Color.green(c) > Color.red(c) + 50 && Color.green(c) > Color.blue(c) + 30
    private fun isRed(c: Int) = Color.red(c) > Color.green(c) + 90 && Color.red(c) > Color.blue(c) + 90

    /** Strongest match for [test] in a few pixels around a point, so antialiasing and rounding don't matter. */
    private fun near(bmp: Bitmap, xMm: Float, yMm: Float, test: (Int) -> Boolean): Boolean {
        val scale = bmp.width / 210f
        val cx = (xMm * scale).roundToInt(); val cy = (yMm * scale).roundToInt()
        for (dx in -2..2) for (dy in -2..2) {
            val x = (cx + dx).coerceIn(0, bmp.width - 1); val y = (cy + dy).coerceIn(0, bmp.height - 1)
            if (test(bmp.getPixel(x, y))) return true
        }
        return false
    }

    @Test
    fun marksCorrectWrongBlankAndMultipleAndFillsTheHeader() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val page = layout.pages[0]
        val keyAnswers = "ABCDABCDABCDABCDABCD"
        val key = AnswerKey(1, 1, "Quiz", spec, keyAnswers)

        // Student: items 3 and 7 wrong, 5 blank, 12 double-shaded, the rest right.
        val chars = keyAnswers.toCharArray()
        chars[2] = 'A'; chars[6] = 'A'; chars[4] = '_'; chars[11] = '*'
        val answers = String(chars)
        val marks = (1..20).associateWith { q ->
            when (answers[q - 1]) { '_' -> emptySet(); '*' -> setOf(0, 2); else -> setOf(answers[q - 1] - 'A') }
        }

        val sheet = renderPage(layout, 0)
        shade(sheet, page, marks)
        val jpeg = SheetScanner.encodePage(sheet, layout)
        val out = ResultImage.render(layout, listOf(jpeg), key, answers)
        assertTrue("image must stay well under the 2 MB cursor window, was ${out.size}", out.size < 900_000)

        val bmp = BitmapFactory.decodeByteArray(out, 0, out.size)
        val r = layout.bubbleRadius
        fun bubble(q: Int, c: Int) = page.bubbles.first { it.question == q && it.choiceIndex == c }
        val ringMm = ResultImage.ringRadius(layout)
        fun ring(q: Int, c: Int) = bubble(q, c).let { it.cx + ringMm to it.cy }

        // correct: green ring on what they marked
        val (gx, gy) = ring(1, 0); assertTrue("item 1 should be green", near(bmp, gx, gy, ::isGreen))
        // wrong: red on their answer, green on the right one
        val (rx, ry) = ring(3, 0); assertTrue("item 3 their answer should be red", near(bmp, rx, ry, ::isRed))
        val (cx3, cy3) = ring(3, 2); assertTrue("item 3 right answer should be green", near(bmp, cx3, cy3, ::isGreen))
        val (rx7, ry7) = ring(7, 0); assertTrue("item 7 their answer should be red", near(bmp, rx7, ry7, ::isRed))
        // blank and double: green on the right answer, red box round the number
        val (cx5, cy5) = ring(5, 0); assertTrue("item 5 right answer should be green", near(bmp, cx5, cy5, ::isGreen))
        val label5 = page.labels.first { it.question == 5 }
        assertTrue("item 5 number should be boxed in red", near(bmp, label5.right - 9f + 1.2f, label5.cy, ::isRed))
        val (cx12, cy12) = ring(12, 3); assertTrue("item 12 right answer should be green", near(bmp, cx12, cy12, ::isGreen))
        val label12 = page.labels.first { it.question == 12 }
        assertTrue("item 12 number should be boxed in red", near(bmp, label12.right - 9f + 1.2f, label12.cy, ::isRed))

        // header: the score is written on its line, and the Name line is left blank
        fun coloured(x0: Float, y0: Float, x1: Float, y1: Float): Int {
            val s = bmp.width / 210f
            var n = 0
            for (x in (x0 * s).toInt()..(x1 * s).toInt()) for (y in (y0 * s).toInt()..(y1 * s).toInt()) {
                val c = bmp.getPixel(x, y)
                if (maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c)) > 60) n++
            }
            return n
        }
        assertEquals("name must not be written", 0, coloured(SheetLayout.NAME_X, SheetLayout.NAME_Y, SheetLayout.NAME_X + SheetLayout.NAME_WIDTH, SheetLayout.NAME_Y + SheetLayout.NAME_HEIGHT))
        assertTrue("score should be written at the top right", coloured(145f, 13f, 183f, 24f) > 15)

        // on the bubbles: solid green with a tick when right, solid red with a cross when wrong. The point just beside the
        // glyph, still inside the disc, shows the colour.
        fun disc(q: Int, c: Int) = bubble(q, c).let { it.cx + r * 0.95f to it.cy - r * 0.2f }
        val (dx1, dy1) = disc(1, 0); assertTrue("item 1's shaded bubble should be solid green", near(bmp, dx1, dy1, ::isGreen))
        val (dx3, dy3) = disc(3, 0); assertTrue("item 3's shaded bubble should be solid red", near(bmp, dx3, dy3, ::isRed))
        // the glyph itself is white on the disc, so the very centre is light
        fun light(xMm: Float, yMm: Float): Boolean { val s = bmp.width / 210f; val c = bmp.getPixel((xMm * s).toInt(), (yMm * s).toInt()); return Color.red(c) > 200 && Color.green(c) > 200 && Color.blue(c) > 200 }
        val b1 = bubble(1, 0); assertTrue("item 1 should carry a white tick", (-2..2).any { dx -> (-2..2).any { dy -> light(b1.cx + 0.1f * dx, b1.cy + 0.45f + 0.1f * dy) } })
        // no letter is written after the row of a wrong item: the green ring and tick on the right bubble already say it
        val (lx, ly) = bubble(3, spec.choices - 1).let { it.cx + ringMm + 1.6f to it.cy }
        assertTrue("item 3 should not write its right letter at the end of the row", (-8..8).none { dx -> near(bmp, lx + 0.15f * dx, ly, ::isGreen) })

        saveForInspection("annotated-20.jpg", out)
    }

    @Test
    fun aFullHundredAndFiftyItemSheetIsOneImage() {
        val spec = SheetSpec(150, 5)
        val layout = SheetLayout.build(spec)
        val page = layout.pages.single()
        val keyAnswers = String(CharArray(150) { 'A' + it % 5 })
        val key = AnswerKey(1, 1, "Long", spec, keyAnswers)
        val chars = keyAnswers.toCharArray().also { it[76] = if (it[76] == 'B') 'C' else 'B' }   // item 77 wrong
        val answers = String(chars)

        val sheet = renderPage(layout, 0)
        shade(sheet, page, (1..150).associateWith { setOf(answers[it - 1] - 'A') })
        val out = ResultImage.render(layout, listOf(SheetScanner.encodePage(sheet, layout)), key, answers)
        val bmp = BitmapFactory.decodeByteArray(out, 0, out.size)
        assertEquals(bmp.width * 297f / 210f, bmp.height.toFloat(), 2f)
        assertTrue("image was ${out.size} bytes", out.size < 900_000)

        val ringMm = ResultImage.ringRadius(layout)
        fun at(q: Int, c: Int) = page.bubbles.first { it.question == q && it.choiceIndex == c }.let { it.cx + ringMm to it.cy }
        val (gx, gy) = at(1, 0); assertTrue("item 1 should be green", near(bmp, gx, gy, ::isGreen))
        val (wx, wy) = at(77, answers[76] - 'A'); assertTrue("item 77 their answer should be red", near(bmp, wx, wy, ::isRed))
        val (rx, ry) = at(77, keyAnswers[76] - 'A'); assertTrue("item 77 right answer should be green", near(bmp, rx, ry, ::isGreen))
        val (lx, ly) = at(150, keyAnswers[149] - 'A'); assertTrue("item 150 should be green", near(bmp, lx, ly, ::isGreen))
        saveForInspection("annotated-150.jpg", out)
    }

    /** Leaves a copy in the app's cache so it can be pulled off the device and looked at. */
    private fun saveForInspection(name: String, bytes: ByteArray) {
        File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, name).writeBytes(bytes)
    }
}
