package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetCode
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Draws a blank or shaded sheet and then "photographs" it, so the reader can be tested without a camera. */
object SyntheticSheets {
    /** Pages are drawn finer than the reader looks at them, like a real print seen by a camera. */
    const val PX = 8.0

    /** One page at [PX] pixels per millimetre: corner squares, bubble outlines, and the bubbles listed in [marks] shaded. */
    fun render(layout: SheetLayout, page: PageLayout, marks: Map<Int, Set<Int>> = emptyMap(), level: Int = 0, seed: Int = 1, withCode: Boolean = true): GrayImage {
        val w = (layout.pageWidth * PX).roundToInt(); val h = (layout.pageHeight * PX).roundToInt()
        val img = GrayImage(w, h, ByteArray(w * h) { 255.toByte() })
        for (m in page.markers) {
            fillRect(img, m.x * PX, m.y * PX, (m.x + m.size) * PX, (m.y + m.size) * PX, 0)
            if (m.hollow) {
                val half = SheetLayout.HOLLOW_INNER / 2
                fillRect(img, (m.centerX - half) * PX, (m.centerY - half) * PX, (m.centerX + half) * PX, (m.centerY + half) * PX, 255)
            }
        }
        if (withCode) SheetCode.cells(layout.spec).forEachIndexed { i, dark ->
            val x = SheetCode.X0 + i * SheetCode.PITCH
            if (dark) fillRect(img, x * PX, SheetCode.Y * PX, (x + SheetCode.CELL) * PX, (SheetCode.Y + SheetCode.CELL) * PX, 0)
        }
        val rnd = Random(seed)
        val r = layout.bubbleRadius * PX
        for (b in page.bubbles) {
            ring(img, b.cx * PX, b.cy * PX, r, 0.21 * PX)
            if (b.choiceIndex in (marks[b.question] ?: continue)) {
                // A little off-centre and not quite edge to edge, like a real pen or pencil.
                val jx = (rnd.nextDouble() - 0.5) * 0.8; val jy = (rnd.nextDouble() - 0.5) * 0.8
                disc(img, (b.cx + jx) * PX, (b.cy + jy) * PX, minOf(2.0, layout.bubbleRadius * 0.85) * PX, level)
            }
        }
        return img
    }

    private fun fillRect(img: GrayImage, x0: Double, y0: Double, x1: Double, y1: Double, value: Int) {
        for (y in max(0, y0.roundToInt())until min(img.height, y1.roundToInt())) for (x in max(0, x0.roundToInt()) until min(img.width, x1.roundToInt())) img[x, y] = value
    }

    private fun disc(img: GrayImage, cx: Double, cy: Double, r: Double, value: Int) {
        for (y in max(0, (cy - r).toInt() - 1)..min(img.height - 1, (cy + r).toInt() + 1)) for (x in max(0, (cx - r).toInt() - 1)..min(img.width - 1, (cx + r).toInt() + 1)) {
            val d = sqrt((x + 0.5 - cx) * (x + 0.5 - cx) + (y + 0.5 - cy) * (y + 0.5 - cy))
            if (d <= r) img[x, y] = value
        }
    }

    private fun ring(img: GrayImage, cx: Double, cy: Double, r: Double, stroke: Double) {
        val outer = r + stroke / 2
        for (y in max(0, (cy - outer).toInt() - 1)..min(img.height - 1, (cy + outer).toInt() + 1)) for (x in max(0, (cx - outer).toInt() - 1)..min(img.width - 1, (cx + outer).toInt() + 1)) {
            // 3 x 3 samples per pixel, so a thin line is a soft grey like a printed one.
            var hits = 0
            for (sy in 0 until 3) for (sx in 0 until 3) {
                val px = x + (sx + 0.5) / 3; val py = y + (sy + 0.5) / 3
                val d = sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
                if (kotlin.math.abs(d - r) <= stroke / 2) hits++
            }
            if (hits > 0) img[x, y] = min(img[x, y], 255 - 255 * hits / 9)
        }
    }

    class Shot(
        val rotate: Double = 0.0,
        val tilt: Double = 0.0,
        val desk: Int = 70,
        val gradient: Double = 0.0,
        val blur: Int = 0,          // 0 none, otherwise the blur window (5 is about sigma 1, 7 about 1.5)
        val noise: Double = 0.0,
        val fill: Double = 0.85,
        val frameW: Int = 1440,
        val frameH: Int = 1920,
        val seed: Int = 5,
    )

    /** The page as a phone would see it: turned, tilted, on a desk, unevenly lit, a little blurred and noisy. */
    fun photograph(page: GrayImage, s: Shot): GrayImage {
        val w = page.width.toDouble(); val h = page.height.toDouble()
        val rad = s.rotate * kotlin.math.PI / 180
        val corners = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (sx, sy) ->
            val squeeze = if (sy < 0) 1 - s.tilt else 1.0
            val x = sx * w / 2 * squeeze; val y = sy * h / 2
            Pt(x * cos(rad) - y * sin(rad), x * sin(rad) + y * cos(rad))
        }
        val bw = corners.maxOf { it.x } - corners.minOf { it.x }
        val bh = corners.maxOf { it.y } - corners.minOf { it.y }
        val f = s.fill * min(s.frameW / bw, s.frameH / bh)
        val dst = corners.map { Pt(s.frameW / 2 + it.x * f, s.frameH / 2 + it.y * f) }
        val src = listOf(Pt(0.0, 0.0), Pt(w, 0.0), Pt(w, h), Pt(0.0, h))
        val frameToPage = Homography.fromPoints(dst, src)!!

        val out = GrayImage(s.frameW, s.frameH)
        for (y in 0 until s.frameH) for (x in 0 until s.frameW) {
            val p = Homography.map(frameToPage, x.toDouble(), y.toDouble())
            val inside = p.x >= 0 && p.y >= 0 && p.x < w - 1 && p.y < h - 1
            var v = if (inside) sample(page, p.x, p.y) else s.desk.toDouble()
            if (s.gradient > 0) v *= 1 - s.gradient * x / s.frameW
            out[x, y] = v.roundToInt()
        }
        var result = if (s.blur > 0) ImageOps.gaussianBlur(out, s.blur) else out
        if (s.noise > 0) {
            val rnd = Random(s.seed)
            for (i in result.pixels.indices) {
                val g = sqrt(-2 * ln(rnd.nextDouble().coerceAtLeast(1e-9))) * cos(2 * kotlin.math.PI * rnd.nextDouble()) * s.noise
                result.pixels[i] = ((result.pixels[i].toInt() and 0xFF) + g).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return result
    }

    private fun sample(img: GrayImage, x: Double, y: Double): Double {
        val x0 = x.toInt(); val y0 = y.toInt(); val fx = x - x0; val fy = y - y0
        val top = img[x0, y0] * (1 - fx) + img[x0 + 1, y0] * fx
        val bottom = img[x0, y0 + 1] * (1 - fx) + img[x0 + 1, y0 + 1] * fx
        return top * (1 - fy) + bottom * fy
    }

    fun randomMarks(page: PageLayout, choices: Int, seed: Int): Map<Int, Set<Int>> {
        val rnd = Random(seed)
        return (page.firstQuestion..page.lastQuestion).associateWith { setOf(rnd.nextInt(choices)) }
    }

    /** What the reader should say for [marks]: a letter, '_' for blank, '*' for more than one. */
    fun expected(page: PageLayout, marks: Map<Int, Set<Int>>) = buildString {
        for (q in page.firstQuestion..page.lastQuestion) {
            val m = marks[q].orEmpty()
            append(when (m.size) { 0 -> '_'; 1 -> 'A' + m.first(); else -> '*' })
        }
    }
}
