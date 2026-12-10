package dev.jaysonguillen.opticbubbles.sheet

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.scan.PaperNote
import java.io.ByteArrayOutputStream

/**
 * Marks a scanned sheet: green rings on correct answers, red on wrong ones with the right answer
 * ringed in green, and the score filled into the header. The student's name is left off on purpose.
 */
object ResultImage {
    val GREEN: Int = ResultMarks.GREEN
    val RED: Int = ResultMarks.RED

    /** An Android cursor window holds about 2 MB per row, so stay well under it. */
    private const val MAX_BYTES = 900_000
    private val QUALITIES = intArrayOf(85, 70, 55, 40)

    fun ringRadius(layout: SheetLayout): Float = ResultMarks.ringRadius(layout)

    /** [pages] are JPEGs of the flattened pages, in order. Pages are stacked top to bottom in the result. */
    fun render(layout: SheetLayout, pages: List<ByteArray>, key: AnswerKey, answers: String, doubtful: List<Int> = emptyList()): ByteArray {
        require(pages.size == layout.pages.size) { "expected ${layout.pages.size} page images, got ${pages.size}" }
        val drawn = pages.mapIndexed { i, jpeg -> drawPage(layout, layout.pages[i], jpeg, key, answers, doubtful) }
        val sheet = if (drawn.size == 1) drawn[0] else stack(drawn)
        return try {
            compress(sheet)
        } finally {
            sheet.recycle()
            drawn.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun drawPage(layout: SheetLayout, page: PageLayout, jpeg: ByteArray, key: AnswerKey, answers: String, doubtful: List<Int>): Bitmap {
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: error("page image could not be decoded")
        val bmp = decoded.copy(Bitmap.Config.ARGB_8888, true)
        decoded.recycle()
        ResultMarks.draw(CanvasPainter(Canvas(bmp), bmp.width / layout.pageWidth), layout, page, key, answers, doubtful)
        // Keep only the paper: what the scanner noted as the page's real edges, so nothing around the sheet is saved.
        val box = PaperNote.read(jpeg)
        if (box == null || !box.cutsInto(bmp.width, bmp.height)) return bmp
        val cut = Bitmap.createBitmap(bmp, box.left, box.top, box.width, box.height)
        if (cut !== bmp) bmp.recycle()
        return cut
    }

    private fun stack(pages: List<Bitmap>): Bitmap {
        val out = Bitmap.createBitmap(pages.maxOf { it.width }, pages.sumOf { it.height }, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        var y = 0f
        for (p in pages) { canvas.drawBitmap(p, 0f, y, null); y += p.height }
        return out
    }

    private fun compress(bmp: Bitmap): ByteArray {
        var last = ByteArray(0)
        for (q in QUALITIES) {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, q, out)
            last = out.toByteArray()
            if (last.size <= MAX_BYTES) break
        }
        return last
    }
}
