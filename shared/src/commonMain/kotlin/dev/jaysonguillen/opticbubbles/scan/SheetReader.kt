package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetCode
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What reading one picture of an answer sheet gave. */
sealed interface SheetReading {
    /** [fills] is indexed by question number - the page's first question; [answers] has one char per question. */
    class Success(
        val answers: String,
        val fills: List<FloatArray>,
        val match: Float,
        /** 3x3 row-major map from a pixel of the straightened page back to a pixel of the picture that was read. */
        val toFrame: DoubleArray,
        private val frame: GrayImage,
        private val flatWidth: Int,
        private val flatHeight: Int,
    ) : SheetReading {
        /**
         * The sheet straightened to a top-down view, [SheetReader.PX_PER_MM] pixels per millimetre. Built on first use,
         * because only a sheet that is actually taken needs it, not every picture of the live camera.
         */
        val flattened: GrayImage by lazy { ImageOps.warp(frame, toFrame, flatWidth, flatHeight) }
    }

    class NotFound(val candidates: Int) : SheetReading

    /** The four corners were found but the bubbles aren't where this template says: wrong key or wrong sheet. */
    class WrongSheet(val match: Float, val found: SheetSpec? = null) : SheetReading
}

/**
 * Reads a printed answer-sheet page from a grayscale picture: find the four corner squares, straighten the page,
 * then measure the ink in every bubble. Plain Kotlin, so it runs the same on every platform.
 */
object SheetReader {
    /** Resolution of the straightened page, and of the picture kept with a saved score. */
    const val PX_PER_MM = 5.0
    private const val MAX_SEARCH_DIM = 960.0
    private const val INK_LEVEL = 150
    private const val SAMPLE_RADIUS = 0.65
    private const val MIN_MATCH = 30f

    fun read(gray: GrayImage, layout: SheetLayout, page: PageLayout): SheetReading {
        val search = findMarkers(gray, layout)
        val corners = search.corners ?: return SheetReading.NotFound(search.candidates)

        // Page corners in flat pixels: top-left, top-right, bottom-right (hollow), bottom-left.
        val m = page.markers
        val flatCorners = listOf(m[0], m[1], m[3], m[2]).map { Pt(it.centerX * PX_PER_MM, it.centerY * PX_PER_MM) }
        val toFrame = Homography.fromPoints(flatCorners, corners) ?: return SheetReading.NotFound(search.candidates)

        // Bubbles are measured straight from the camera picture through the map, so the whole page is never rebuilt per picture.
        val flatW = (layout.pageWidth * PX_PER_MM).roundToInt()
        val flatH = (layout.pageHeight * PX_PER_MM).roundToInt()
        val view = FlatView(gray, toFrame, flatW, flatH)
        val background = view.background(kernelPx = (15 * PX_PER_MM).roundToInt())
        val fills = measure(view, background, layout, page)
        val match = outlineContrast(view, background, layout, page)
        // Only when the bubbles don't line up is the sheet's printed format code read, to say what the sheet really is.
        if (match < MIN_MATCH) return SheetReading.WrongSheet(match, readFormat(view, background))

        val answers = CharArray(fills.size) { AnswerReader.read(fills[it]) }.concatToString()
        return SheetReading.Success(answers, fills, match, toFrame, gray, flatW, flatH)
    }

    /**
     * Where a point on the printed page ([mmX], [mmY] from its top-left corner) lands in the picture that was read,
     * for a map [h] built at [pxPerMm] pixels per millimetre.
     */
    fun toFrame(h: DoubleArray, mmX: Float, mmY: Float, pxPerMm: Double = PX_PER_MM): FloatArray {
        val p = Homography.map(h, mmX * pxPerMm, mmY * pxPerMm)
        return floatArrayOf(p.x.toFloat(), p.y.toFloat())
    }

    /** The sheet's printed format code (items and choices), or null if there is none to read. */
    private fun readFormat(view: FlatView, bg: Background): SheetSpec? = SheetCode.read { xMm, yMm, halfMm ->
        val cx = (xMm * PX_PER_MM).roundToInt(); val cy = (yMm * PX_PER_MM).roundToInt(); val r = maxOf(1, (halfMm * PX_PER_MM).roundToInt())
        if (cx - r < 0 || cy - r < 0 || cx + r >= view.width || cy + r >= view.height) return@read 255f
        var sum = 0L; var n = 0
        for (y in cy - r..cy + r) for (x in cx - r..cx + r) { sum += Background.normalised(view.at(x, y), bg.at(x, y)); n++ }
        sum.toFloat() / n
    }

    /** Share of each bubble's inside that is ink; the printed outline ring is left out. */
    private fun measure(view: FlatView, bg: Background, layout: SheetLayout, page: PageLayout): List<FloatArray> {
        val r = (SAMPLE_RADIUS * layout.bubbleRadius * PX_PER_MM).roundToInt()
        val disc = discOffsets(r)
        val count = page.lastQuestion - page.firstQuestion + 1
        val fills = List(count) { FloatArray(layout.spec.choices) }
        for (b in page.bubbles) {
            val cx = (b.cx * PX_PER_MM).roundToInt()
            val cy = (b.cy * PX_PER_MM).roundToInt()
            if (cx - r < 0 || cy - r < 0 || cx + r >= view.width || cy + r >= view.height) continue
            var ink = 0
            for (i in disc.dx.indices) {
                val x = cx + disc.dx[i]; val y = cy + disc.dy[i]
                if (Background.normalised(view.at(x, y), bg.at(x, y)) <= INK_LEVEL) ink++
            }
            fills[b.question - page.firstQuestion][b.choiceIndex] = ink.toFloat() / disc.dx.size
        }
        return fills
    }

    /**
     * How much darker the printed bubble outlines are than the paper just outside them, averaged over every bubble.
     * High when the layout matches the sheet; near zero when it is the wrong template.
     */
    private fun outlineContrast(view: FlatView, bg: Background, layout: SheetLayout, page: PageLayout): Float {
        val rPx = layout.bubbleRadius * PX_PER_MM
        val half = (1.65 * rPx).roundToInt()
        // Every other pixel is plenty for an average.
        val ring = annulusOffsets((0.85 * rPx).roundToInt(), (1.15 * rPx).roundToInt(), step = 2)
        val surround = annulusOffsets((1.35 * rPx).roundToInt(), (1.65 * rPx).roundToInt(), step = 2)
        var total = 0.0
        var n = 0
        for (b in page.bubbles) {
            val cx = (b.cx * PX_PER_MM).roundToInt()
            val cy = (b.cy * PX_PER_MM).roundToInt()
            if (cx - half < 0 || cy - half < 0 || cx + half >= view.width || cy + half >= view.height) continue
            total += mean(view, bg, cx, cy, surround) - mean(view, bg, cx, cy, ring)
            n++
        }
        return if (n == 0) 0f else (total / n).toFloat()
    }

    private fun mean(view: FlatView, bg: Background, cx: Int, cy: Int, o: Offsets): Double {
        var sum = 0L
        for (i in o.dx.indices) { val x = cx + o.dx[i]; val y = cy + o.dy[i]; sum += Background.normalised(view.at(x, y), bg.at(x, y)) }
        return sum.toDouble() / o.dx.size
    }

    private class Offsets(val dx: IntArray, val dy: IntArray)

    /** Offsets of every pixel within [r] of a centre. */
    private fun discOffsets(r: Int): Offsets {
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        for (dy in -r..r) for (dx in -r..r) if (dx * dx + dy * dy <= r * r) { xs += dx; ys += dy }
        return Offsets(xs.toIntArray(), ys.toIntArray())
    }

    /** Offsets of the pixels between [inner] and [outer] from a centre, every [step]th one. */
    private fun annulusOffsets(inner: Int, outer: Int, step: Int): Offsets {
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        var k = 0
        for (dy in -outer..outer) for (dx in -outer..outer) {
            val d = dx * dx + dy * dy
            if (d <= outer * outer && d > inner * inner && (k++ % step == 0)) { xs += dx; ys += dy }
        }
        return Offsets(xs.toIntArray(), ys.toIntArray())
    }

    // ---- finding the four corner squares ----

    private class Candidate(val cx: Double, val cy: Double, val area: Double, val hollow: Boolean)

    private class MarkerSearch(val corners: List<Pt>?, val candidates: Int)

    /** Corners in full-picture pixels, ordered top-left, top-right, bottom-right (hollow), bottom-left. */
    private fun findMarkers(gray: GrayImage, layout: SheetLayout): MarkerSearch {
        val scale = min(1.0, MAX_SEARCH_DIM / max(gray.width, gray.height))
        val small = if (scale < 1.0) ImageOps.resizeDown(gray, max(1, (gray.width * scale).roundToInt()), max(1, (gray.height * scale).roundToInt())) else gray
        val normalised = ImageOps.normalise(small, kernelPx = (0.15 * min(small.height, small.width)).roundToInt(), factor = 8)
        val w = small.width; val h = small.height
        // 1 = ink, 0 = paper; each blob found is marked 2 so it is only visited once.
        val ink = ByteArray(w * h) { if ((normalised.pixels[it].toInt() and 0xFF) <= INK_LEVEL) 1 else 0 }

        val frameArea = h.toDouble() * w
        val lo = (frameArea * 0.0002).toInt()
        val hi = (frameArea * 0.05).toInt()
        val queue = IntArray(w * h)
        val candidates = ArrayList<Candidate>()
        for (start in ink.indices) {
            if (ink[start] != 1.toByte()) continue
            // Flood fill (8-connected); the queue ends up holding every pixel of the blob.
            var head = 0; var tail = 0
            queue[tail++] = start; ink[start] = 2
            while (head < tail) {
                val p = queue[head++]
                val px = p % w; val py = p / w
                for (dy in -1..1) {
                    val ny = py + dy
                    if (ny < 0 || ny >= h) continue
                    for (dx in -1..1) {
                        val nx = px + dx
                        if (nx < 0 || nx >= w) continue
                        val q = ny * w + nx
                        if (ink[q] == 1.toByte()) { ink[q] = 2; queue[tail++] = q }
                    }
                }
            }
            if (tail < lo || tail > hi) continue
            squareCandidate(queue, tail, w, ink)?.let { candidates += it }
        }

        val best = candidates.sortedByDescending { it.area }.take(8)
        val corners = pickMarkers(best, layout)?.map { Pt(it.x / scale, it.y / scale) }
        return MarkerSearch(corners, candidates.size)
    }

    /** A blob that is square enough, and either solid or a ring with a clear centre, as a candidate corner marker. */
    private fun squareCandidate(queue: IntArray, count: Int, w: Int, ink: ByteArray): Candidate? {
        var sx = 0.0; var sy = 0.0
        for (i in 0 until count) { sx += queue[i] % w; sy += queue[i] / w }
        val cx = sx / count; val cy = sy / count

        // Smallest rectangle around the blob, found by trying turns in 3 degree steps.
        var bestArea = Double.MAX_VALUE; var bw = 0.0; var bh = 0.0
        var deg = 0
        while (deg < 90) {
            val rad = deg * PI / 180
            val c = cos(rad); val s = sin(rad)
            var minU = Double.MAX_VALUE; var maxU = -Double.MAX_VALUE
            var minV = Double.MAX_VALUE; var maxV = -Double.MAX_VALUE
            for (i in 0 until count) {
                val x = (queue[i] % w) - cx; val y = (queue[i] / w) - cy
                val u = x * c + y * s; val v = -x * s + y * c
                if (u < minU) minU = u; if (u > maxU) maxU = u
                if (v < minV) minV = v; if (v > maxV) maxV = v
            }
            val rw = maxU - minU + 1; val rh = maxV - minV + 1
            if (rw * rh < bestArea) { bestArea = rw * rh; bw = rw; bh = rh }
            deg += 3
        }
        if (min(bw, bh) <= 0 || max(bw, bh) / min(bw, bh) > 1.35) return null
        val fill = count / bestArea
        if (fill < 0.55) return null
        val hollow = isHollow(ink, w, cx, cy, (bw + bh) / 2, queue, count)
        // A solid square fills its rectangle; the hollow marker fills about three quarters of it.
        if (fill < 0.85 && !hollow) return null
        return Candidate(cx, cy, bestArea, hollow)
    }

    /** The hollow marker has a paper-white centre; solid ones are ink all through. */
    private fun isHollow(ink: ByteArray, w: Int, cx: Double, cy: Double, side: Double, queue: IntArray, count: Int): Boolean {
        val half = max(1, (0.15 * side).roundToInt())
        val h = ink.size / w
        val x0 = (cx.roundToInt() - half).coerceIn(0, w - 1)
        val y0 = (cy.roundToInt() - half).coerceIn(0, h - 1)
        val x1 = min(w, x0 + 2 * half); val y1 = min(h, y0 + 2 * half)
        var inked = 0; var total = 0
        for (y in y0 until y1) for (x in x0 until x1) { total++; if (ink[y * w + x] != 0.toByte()) inked++ }
        return total > 0 && inked.toDouble() / total < 0.5
    }

    /** Best group of four similar squares, exactly one hollow, forming a plausible convex page outline. */
    private fun pickMarkers(c: List<Candidate>, layout: SheetLayout): List<Pt>? {
        val m = layout.pages.first().markers
        val expectedAspect = (m[1].centerX - m[0].centerX) / (m[2].centerY - m[0].centerY)
        var best: List<Pt>? = null
        var bestScore = Double.MAX_VALUE
        for (i in c.indices) for (j in i + 1 until c.size) for (k in j + 1 until c.size) for (l in k + 1 until c.size) {
            val group = listOf(c[i], c[j], c[k], c[l])
            if (group.count { it.hollow } != 1) continue
            val spread = group.maxOf { it.area } / group.minOf { it.area }
            if (spread > 2.0) continue
            val ordered = order(group)
            if (!isConvex(ordered)) continue
            val aspect = dist(ordered[0], ordered[1]) / dist(ordered[0], ordered[3])
            if (aspect < expectedAspect / 1.6 || aspect > expectedAspect * 1.6) continue
            if (spread < bestScore) { bestScore = spread; best = ordered }
        }
        return best
    }

    /** Clockwise from the hollow marker (bottom-right) is bottom-left, top-left, top-right. */
    private fun order(group: List<Candidate>): List<Pt> {
        val cx = group.sumOf { it.cx } / 4
        val cy = group.sumOf { it.cy } / 4
        fun angle(x: Double, y: Double) = atan2(y - cy, x - cx)
        val hollow = group.first { it.hollow }
        val others = group.filter { !it.hollow }.sortedBy {
            ((angle(it.cx, it.cy) - angle(hollow.cx, hollow.cy)) % (2 * PI) + 2 * PI) % (2 * PI)
        }
        return listOf(Pt(others[1].cx, others[1].cy), Pt(others[2].cx, others[2].cy), Pt(hollow.cx, hollow.cy), Pt(others[0].cx, others[0].cy))
    }

    private fun isConvex(p: List<Pt>): Boolean {
        var sign = 0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    private fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)
}
