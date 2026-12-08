package dev.jaysonguillen.opticbubbles.sheet

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jaysonguillen.opticbubbles.scan.AnswerReader
import dev.jaysonguillen.opticbubbles.scan.SheetScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Builds the partial-shading test sheet (a printable PDF and a PNG to show on a screen), then reads it back with the real
 * scanner and checks what each kind of mark reads as.
 */
@RunWith(AndroidJUnit4::class)
class PartialShadingSheetTest {
    private val px = 8.0
    private val layout = SheetLayout.build(PartialShadingSample.spec)
    private val page = layout.pages[0]

    @Before fun load() { assertTrue(SheetScanner.ensureLoaded()) }

    private fun pdf(): File {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.getExternalFilesDir(null), "partial-shading-test-sheet.pdf")
        file.outputStream().use { out ->
            AnswerSheetPdf.write(layout, out, SheetHeader(title = "Partial Shading Test", subtitle = "Scanner test sheet: every mark here is deliberately awkward"), overlay = { _, painter ->
                PartialShadingSample.draw(painter, layout, page)
            })
        }
        return file
    }

    private fun render(file: File, scale: Double): Bitmap =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(0).use { p ->
                    val bmp = Bitmap.createBitmap((layout.pageWidth * scale).toInt(), (layout.pageHeight * scale).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }

    /** The page on a grey desk with a margin, as a camera would see it. */
    private fun frame(bmp: Bitmap): Mat {
        val rgba = Mat(); Utils.bitmapToMat(bmp, rgba)
        val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        val m = (25 * px).toInt()
        val out = Mat(); Core.copyMakeBorder(gray, out, m, m, m, m, Core.BORDER_CONSTANT, Scalar(110.0))
        return out
    }

    @Test fun buildsTheSheetAndReadsEachKindOfMark() {
        val file = pdf()
        // A picture of the sheet to put on a screen or print as an image.
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val png = File(ctx.getExternalFilesDir(null), "partial-shading-test-sheet.png")
        png.outputStream().use { render(file, 12.0).compress(Bitmap.CompressFormat.PNG, 100, it) }

        val result = SheetScanner.scan(frame(render(file, px)), layout, page)
        assertTrue("the sheet should be read, got $result", result is SheetScanner.Result.Success)
        result as SheetScanner.Result.Success

        val report = StringBuilder()
        for (item in PartialShadingSample.items) {
            val i = item.question - 1
            val fills = result.fills[i]
            report.append("${item.question}|${item.marks.joinToString("+") { "${'A' + it.choice}:${it.style}" }}|read=${result.answers[i]}|doubtful=${AnswerReader.isDoubtful(fills)}|fills=${fills.joinToString(",") { "%.2f".format(it) }}\n")
        }
        File(ctx.getExternalFilesDir(null), "partial-shading-report.txt").writeText(report.toString())
        assertEquals(20, result.answers.length)

        // What each kind of mark reads as ("~" = only partly shaded, which never scores as right), and whether the review screen is told to look at it. Item 20 is a very faint
        // pencil mark that the scanner cannot see at all: it is here so that gap stays visible, not because it is right.
        val expected = mapOf(
            1 to ('B' to false), 2 to ('C' to false), 3 to ('~' to true), 4 to ('~' to true), 5 to ('~' to true),
            6 to ('~' to true), 7 to ('~' to true), 8 to ('~' to true), 9 to ('~' to true), 10 to ('~' to true),
            11 to ('~' to true), 12 to ('~' to true), 13 to ('~' to true), 14 to ('*' to false), 15 to ('~' to true),
            16 to ('~' to true), 17 to ('_' to false), 18 to ('_' to false), 19 to ('_' to false), 20 to ('_' to false),
        )
        for ((q, want) in expected) {
            val what = PartialShadingSample.items[q - 1].marks.joinToString { it.style.label }.ifEmpty { "nothing" }
            assertEquals("item $q ($what): read", want.first, result.answers[q - 1])
            assertEquals("item $q ($what): flagged for a second look", want.second, AnswerReader.isDoubtful(result.fills[q - 1]))
        }
    }

    /**
     * Live camera: many slightly different pictures of the same sheet (noise, light, blur), as a hand-held phone gives. The
     * marks must not flicker, and a partly shaded bubble must never be shown, or scored, as a correct answer.
     */
    @Test fun liveScanningOfThePartialSheetStaysSteadyAndNeverCountsPartialMarksAsRight() {
        val base = frame(render(pdf(), px))
        val rnd = java.util.Random(11)
        val overlays = ArrayList<Pair<Int, Int>>()   // (right, wrong) per picture
        val rightDots = ArrayList<Int>()
        var taken: String? = null
        val processor = dev.jaysonguillen.opticbubbles.scan.FrameProcessor(
            layout, PartialShadingSample.key, keepScanning = false,
            onStatus = {}, onOverlay = { o -> if (o != null) { overlays += o.right to o.wrong; rightDots += o.marks.count { it.kind == dev.jaysonguillen.opticbubbles.scan.MarkKind.RightDot } } },
            onPage = { answers, _, _, _ -> taken = answers },
        )
        repeat(40) { n ->
            val noisy = Mat()
            base.convertTo(noisy, CvType.CV_8UC1, 1.0, (rnd.nextDouble() - 0.5) * 24)
            val noise = Mat(noisy.size(), CvType.CV_8SC1)
            Core.randn(noise, 0.0, 7.0)
            val signed = Mat(); noisy.convertTo(signed, CvType.CV_16SC1)
            val n16 = Mat(); noise.convertTo(n16, CvType.CV_16SC1)
            Core.add(signed, n16, signed)
            signed.convertTo(noisy, CvType.CV_8UC1)
            if (n % 3 == 1) Imgproc.GaussianBlur(noisy, noisy, org.opencv.core.Size(3.0, 3.0), 0.8 + rnd.nextDouble())
            processor.process(noisy) { null }
            if (n == 20) processor.capture()
            noisy.release(); noise.release(); signed.release(); n16.release()
        }
        assertTrue("the sheet should be read", overlays.isNotEmpty())
        // After the first few pictures the live tally never changes again.
        val steady = overlays.drop(8).toSet()
        assertEquals("the live tally flickered: $steady", 1, steady.size)
        // Items 1 and 2 are the only clean answers that match the key (B, C). Items 13 and 15 have a fully shaded bubble that
        // matches the key, but a partly shaded one beside it, so they are wrong. Nothing partly shaded is ever right.
        val read = taken
        assertTrue("a sheet should have been taken", read != null)
        for (item in PartialShadingSample.items) {
            val partial = item.question in setOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 15, 16)
            if (partial) assertEquals("item ${item.question} must read as partly shaded", '~', read!![item.question - 1])
        }
        assertTrue("a partly shaded bubble must never count as right: $steady", rightDots.drop(8).all { it == rightDots.last() })
        assertEquals("right answers on the sheet: items 1 and 2 only", 2, overlays.last().first)
    }
}
