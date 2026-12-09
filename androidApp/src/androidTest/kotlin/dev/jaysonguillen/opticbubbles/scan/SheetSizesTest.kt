package dev.jaysonguillen.opticbubbles.scan

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.random.Random

/**
 * Every sheet size from 1 to 150 items, for A-C, A-D and A-E, is generated as a shaded PDF and read back
 * through the scanner. The PDFs are left in the app cache (shaded-sheets/A-C, A-D, A-E) so they can be
 * pulled off the device and printed.
 */
@RunWith(AndroidJUnit4::class)
class SheetSizesTest {
    private val px = 8.0

    @Before fun load() { assertTrue(SheetScanner.ensureLoaded()) }

    @Test fun everyAtoCSheetReadsBackExactly() = sweep(3)

    @Test fun everyAtoDSheetReadsBackExactly() = sweep(4)

    @Test fun everyAtoESheetReadsBackExactly() = sweep(5)

    private fun sweep(choices: Int) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.cacheDir, "shaded-sheets/A-${'A' + choices - 1}").apply { deleteRecursively(); mkdirs() }
        // One master key per choice count: item N has the same shaded letter on every sheet, so a sheet's key is a prefix of it.
        val rnd = Random(7 + choices)
        val master = String(CharArray(SheetSpec.MAX_QUESTIONS) { 'A' + rnd.nextInt(choices) })
        File(dir, "ANSWERS.txt").writeText(master)

        val failures = ArrayList<String>()
        for (n in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS) {
            val spec = SheetSpec(n, choices)
            val layout = SheetLayout.build(spec)
            val file = File(dir, "answer-sheet-%03d-shaded.pdf".format(n))
            file.outputStream().use { out ->
                AnswerSheetPdf.write(layout, out, shadedAnswers = (1..n).associateWith { setOf(master[it - 1] - 'A') })
            }

            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    assertEquals("page count for $n items", layout.pages.size, renderer.pageCount)
                    for ((i, page) in layout.pages.withIndex()) {
                        val frame = renderer.openPage(i).use { p ->
                            val bmp = Bitmap.createBitmap((layout.pageWidth * px).toInt(), (layout.pageHeight * px).toInt(), Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val rgba = Mat(); Utils.bitmapToMat(bmp, rgba)
                            val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                            val framed = Mat()
                            Core.copyMakeBorder(gray, framed, 120, 120, 120, 120, Core.BORDER_CONSTANT, Scalar(90.0))
                            framed
                        }
                        val want = master.substring(page.firstQuestion - 1, page.lastQuestion)
                        val result = SheetScanner.scan(frame, layout, page)
                        if (result !is SheetScanner.Result.Success) failures += "$n items A-${'A' + choices - 1} page ${i + 1}: not read ($result)"
                        else if (result.answers != want) {
                            val bad = want.indices.filter { want[it] != result.answers[it] }.map { page.firstQuestion + it }
                            failures += "$n items A-${'A' + choices - 1} page ${i + 1}: wrong at items ${bad.take(10)}"
                        }
                    }
                }
            }
        }
        assertTrue("${failures.size} sheet(s) did not read back: ${failures.take(10)}", failures.isEmpty())
    }
}
