package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import kotlin.math.roundToInt

/** The part of a straightened page picture that is paper, in pixels of that picture: [right] and [bottom] are the first pixels outside it. */
data class PaperBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    /** True when the box is a real, smaller rectangle inside a picture of [pictureWidth] x [pictureHeight] (so there is something to cut off). */
    fun cutsInto(pictureWidth: Int, pictureHeight: Int): Boolean =
        left >= 0 && top >= 0 && right <= pictureWidth && bottom <= pictureHeight && width > 0 && height > 0 && (width < pictureWidth || height < pictureHeight)
}

/**
 * CamScanner-style trimming of a scanned page. The reader straightens the picture into the printed sheet's rectangle, measured from the four corner squares. When the
 * sheet was printed on other paper, or scaled, that rectangle reaches past the real edge of the paper and shows the table or the floor. This finds where the paper really
 * ends, on each side, so the saved marked sheet can be cut there and nothing around the paper is kept.
 *
 * From the corner squares outwards, row by row (or column by column) over the span between the squares, the paper is as bright as the page itself; the first stretch that
 * is clearly darker is where it ends. A background as white as the paper cannot be told apart, and then nothing is cut.
 */
object PaperTrim {
    /** The page picture is at this many pixels per millimetre (see [ScanImages.STORED_PX_PER_MM]). */
    private const val PX_PER_MM = ScanImages.STORED_PX_PER_MM

    /** Darker than this share of the page's own brightness is not paper. */
    private const val PAPER_SHARE = 0.80

    /** A dark stretch has to last this long (in millimetres) to count, so a stray speck at the edge of the paper does not end it early. */
    private const val RUN_MM = 0.6

    fun bounds(page: GrayImage, layout: SheetLayout): PaperBox {
        val whole = PaperBox(0, 0, page.width, page.height)
        val markers = layout.pages.firstOrNull()?.markers ?: return whole
        if (markers.size < 4) return whole
        val scale = page.width / layout.pageWidth.toDouble()
        val left = markers.minOf { it.x } * scale
        val top = markers.minOf { it.y } * scale
        val right = markers.maxOf { it.x + it.size } * scale
        val bottom = markers.maxOf { it.y + it.size } * scale
        val inset = markers.first().size * scale * 1.3        // stay clear of the squares themselves when measuring a strip
        val level = paperLevel(page, left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())
        val limit = level * PAPER_SHARE
        val run = (RUN_MM * PX_PER_MM).roundToInt().coerceAtLeast(2)

        val fromX = (left + inset).roundToInt().coerceIn(0, page.width - 1)
        val toX = (right - inset).roundToInt().coerceIn(fromX + 1, page.width)
        val fromY = (top + inset).roundToInt().coerceIn(0, page.height - 1)
        val toY = (bottom - inset).roundToInt().coerceIn(fromY + 1, page.height)

        val paperTop = edge(from = top.roundToInt() - 1, step = -1, end = 0, run = run, limit = limit) { y -> rowMean(page, y, fromX, toX) }
        val paperBottom = edge(from = bottom.roundToInt(), step = 1, end = page.height - 1, run = run, limit = limit) { y -> rowMean(page, y, fromX, toX) } + 1
        val paperLeft = edge(from = left.roundToInt() - 1, step = -1, end = 0, run = run, limit = limit) { x -> columnMean(page, x, fromY, toY) }
        val paperRight = edge(from = right.roundToInt(), step = 1, end = page.width - 1, run = run, limit = limit) { x -> columnMean(page, x, fromY, toY) } + 1
        return PaperBox(paperLeft, paperTop, paperRight.coerceAtMost(page.width), paperBottom.coerceAtMost(page.height))
    }

    /**
     * The last line that is still paper, walking from [from] towards [end]: it stops at the first stretch of [run] lines that are darker than [limit].
     * The line before that stretch is the edge; reaching [end] means the paper runs to the edge of the picture.
     */
    private fun edge(from: Int, step: Int, end: Int, run: Int, limit: Double, brightness: (Int) -> Double): Int {
        var position = from
        var dark = 0
        var lastPaper = from - step
        while (if (step > 0) position <= end else position >= end) {
            if (brightness(position) < limit) {
                dark++
                if (dark >= run) return lastPaper
            } else {
                dark = 0
                lastPaper = position
            }
            position += step
        }
        return lastPaper
    }

    /** How bright the page itself is: the brighter part of what lies between the corner squares, where it is mostly blank paper. */
    private fun paperLevel(page: GrayImage, left: Int, top: Int, right: Int, bottom: Int): Double {
        val histogram = IntArray(256)
        var count = 0
        var y = top.coerceAtLeast(0)
        while (y < bottom.coerceAtMost(page.height)) {
            var x = left.coerceAtLeast(0)
            while (x < right.coerceAtMost(page.width)) {
                histogram[page[x, y]]++
                count++
                x += 7
            }
            y += 7
        }
        if (count == 0) return 255.0
        var seen = 0
        val target = (count * 0.75).toInt()
        for (value in 0..255) {
            seen += histogram[value]
            if (seen >= target) return value.toDouble()
        }
        return 255.0
    }

    private fun rowMean(page: GrayImage, y: Int, fromX: Int, toX: Int): Double {
        var sum = 0L
        for (x in fromX until toX) sum += page[x, y]
        return sum.toDouble() / (toX - fromX)
    }

    private fun columnMean(page: GrayImage, x: Int, fromY: Int, toY: Int): Double {
        var sum = 0L
        for (y in fromY until toY) sum += page[x, y]
        return sum.toDouble() / (toY - fromY)
    }
}

/**
 * Carries a [PaperBox] inside a page JPEG, as a standard JPEG comment, so it travels with the picture from the scanner to whoever draws the marked sheet without any
 * new field in between. Every JPEG decoder ignores a comment; a picture without one (an older scan) just has no box and is drawn whole.
 */
object PaperNote {
    private const val PREFIX = "OBPAPER:"

    fun embed(jpeg: ByteArray, box: PaperBox): ByteArray {
        if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return jpeg
        val text = "$PREFIX${box.left},${box.top},${box.right},${box.bottom}".encodeToByteArray()
        val length = text.size + 2
        val segment = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), (length shr 8).toByte(), length.toByte()) + text
        // After the start marker, and after a JFIF header if there is one, which some readers expect first.
        var at = 2
        if (jpeg.size > 6 && jpeg[2] == 0xFF.toByte() && jpeg[3] == 0xE0.toByte()) at = 4 + (((jpeg[4].toInt() and 0xFF) shl 8) or (jpeg[5].toInt() and 0xFF))
        if (at > jpeg.size) return jpeg
        return jpeg.copyOfRange(0, at) + segment + jpeg.copyOfRange(at, jpeg.size)
    }

    /** The box written by [embed], or null when the picture has none. Only the header of the file is read. */
    fun read(jpeg: ByteArray): PaperBox? {
        var at = 2
        while (at + 4 <= jpeg.size && jpeg[at] == 0xFF.toByte()) {
            val marker = jpeg[at + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) return null                  // the picture itself starts: no comment came before it
            val length = ((jpeg[at + 2].toInt() and 0xFF) shl 8) or (jpeg[at + 3].toInt() and 0xFF)
            if (length < 2 || at + 2 + length > jpeg.size) return null
            if (marker == 0xFE) {
                val text = jpeg.copyOfRange(at + 4, at + 2 + length).decodeToString()
                if (text.startsWith(PREFIX)) {
                    val parts = text.removePrefix(PREFIX).split(',').map { it.trim().toIntOrNull() ?: return null }
                    return if (parts.size == 4) PaperBox(parts[0], parts[1], parts[2], parts[3]) else null
                }
            }
            at += 2 + length
        }
        return null
    }
}
