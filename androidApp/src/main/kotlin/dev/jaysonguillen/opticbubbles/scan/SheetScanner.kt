package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetCode
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reads one printed answer-sheet page from a grayscale camera frame:
 * find the four corner markers, flatten the page, then measure the ink in each bubble.
 */
object SheetScanner {
    const val PX_PER_MM = 8.0
    /** Resolution of the page image kept with a saved score. */
    const val STORED_PX_PER_MM = 5
    private const val MAX_SEARCH_DIM = 1280.0
    private const val INK_LEVEL = 150.0
    /** Bubble interior sampled, as a fraction of the printed radius, so the outline ring is left out. */
    private const val SAMPLE_RADIUS = 0.65
    /** Outline contrast below this means the frame doesn't match the template (good sheets measure 60+, wrong ones under 10). */
    private const val MIN_MATCH = 30f

    sealed interface Result {
        /** [fills] is indexed by question number - [PageLayout.firstQuestion]; [answers] has one char per question. */
        class Success(
            val answers: String,
            val fills: List<FloatArray>,
            val match: Float,
            val flattened: Mat,
            /** 3x3 row-major homography taking a point on the flattened page (pixels at 8/mm) back to the camera frame. */
            val toFrame: DoubleArray,
        ) : Result
        class NotFound(val candidates: Int) : Result

        /** Four corners were found but the bubbles aren't where this template says: wrong key or wrong sheet. */
        class WrongSheet(val match: Float, val found: SheetSpec? = null) : Result
    }

    fun ensureLoaded(): Boolean = OpenCVLoader.initLocal()

    /** Where a point on the printed page ([mmX], [mmY] from its top-left corner) lands in the camera frame, in pixels. */
    fun toFrame(h: DoubleArray, mmX: Float, mmY: Float): FloatArray {
        val x = mmX * PX_PER_MM
        val y = mmY * PX_PER_MM
        val w = h[6] * x + h[7] * y + h[8]
        return floatArrayOf(((h[0] * x + h[1] * y + h[2]) / w).toFloat(), ((h[3] * x + h[4] * y + h[5]) / w).toFloat())
    }

    fun scan(gray: Mat, layout: SheetLayout, page: PageLayout): Result {
        require(gray.type() == CvType.CV_8UC1) { "expected a single-channel 8-bit frame" }
        val search = findMarkers(gray, layout)
        val corners = search.corners ?: return Result.NotFound(search.candidates)

        val byPosition = page.markers
        val dst = MatOfPoint2f(
            *listOf(byPosition[0], byPosition[1], byPosition[3], byPosition[2])
                .map { Point(it.centerX * PX_PER_MM, it.centerY * PX_PER_MM) }.toTypedArray(),
        )
        val src = MatOfPoint2f(*corners.toTypedArray())
        val homography = Imgproc.getPerspectiveTransform(src, dst)
        val back = Imgproc.getPerspectiveTransform(dst, src)
        val toFrame = DoubleArray(9).also { back.get(0, 0, it) }
        back.release()
        val flat = Mat()
        Imgproc.warpPerspective(
            gray, flat, homography,
            Size(layout.pageWidth * PX_PER_MM, layout.pageHeight * PX_PER_MM), Imgproc.INTER_LINEAR,
        )
        src.release(); dst.release(); homography.release()

        val normalised = normalise(flat, kernelPx = (15 * PX_PER_MM).roundToInt())
        val ink = Mat()
        Imgproc.threshold(normalised, ink, INK_LEVEL, 255.0, Imgproc.THRESH_BINARY_INV)
        val fills = measure(ink, layout, page)
        val match = outlineContrast(normalised, layout, page)
        // Only when the bubbles don't line up is the sheet's printed format code read, to say what the sheet really is.
        val found = if (match < MIN_MATCH) readFormat(normalised) else null
        ink.release(); normalised.release()
        if (match < MIN_MATCH) { flat.release(); return Result.WrongSheet(match, found) }

        val answers = String(CharArray(fills.size) { AnswerReader.read(fills[it]) })
        return Result.Success(answers, fills, match, flat, toFrame)
    }

    /** The sheet's printed format code (items and choices) from the straightened, lighting-evened page, or null if there is none to read. */
    private fun readFormat(page: Mat): SheetSpec? = SheetCode.read { xMm, yMm, halfMm ->
        val cx = (xMm * PX_PER_MM).roundToInt(); val cy = (yMm * PX_PER_MM).roundToInt(); val r = max(1, (halfMm * PX_PER_MM).roundToInt())
        if (cx - r < 0 || cy - r < 0 || cx + r >= page.cols() || cy + r >= page.rows()) return@read 255f
        val region = page.submat(Rect(cx - r, cy - r, 2 * r + 1, 2 * r + 1))
        Core.mean(region).`val`[0].toFloat().also { region.release() }
    }

    /** Flattened page -> JPEG at [STORED_PX_PER_MM], the form [dev.jaysonguillen.opticbubbles.sheet.ResultImage] draws on. */
    fun encodePage(flattened: Mat, layout: SheetLayout): ByteArray {
        val small = Mat()
        Imgproc.resize(
            flattened, small, Size((layout.pageWidth * STORED_PX_PER_MM).toDouble(), (layout.pageHeight * STORED_PX_PER_MM).toDouble()), 0.0, 0.0, Imgproc.INTER_AREA,
        )
        val out = MatOfByte()
        Imgcodecs.imencode(".jpg", small, out, MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 85))
        val jpeg = out.toArray().also { out.release() }
        // Note where the paper really ends, so the marked sheet is cut to it (CamScanner style) and keeps nothing around the paper.
        val box = if (small.channels() == 1) {
            val pixels = ByteArray(small.width() * small.height())
            small.get(0, 0, pixels)
            PaperTrim.bounds(GrayImage(small.width(), small.height(), pixels), layout)
        } else null
        small.release()
        return if (box == null) jpeg else PaperNote.embed(jpeg, box)
    }

    /**
     * The sheet's Name line, cut from the flattened page with the lighting evened out, as a JPEG. The teacher reads the
     * handwriting from it later to say whose sheet this is. Null if the page image doesn't reach that far.
     */
    fun encodeNameLine(flattened: Mat): ByteArray? {
        val x = (SheetLayout.NAME_X * PX_PER_MM).roundToInt()
        val y = (SheetLayout.NAME_Y * PX_PER_MM).roundToInt()
        val w = (SheetLayout.NAME_WIDTH * PX_PER_MM).roundToInt()
        val h = (SheetLayout.NAME_HEIGHT * PX_PER_MM).roundToInt()
        if (x < 0 || y < 0 || x + w > flattened.cols() || y + h > flattened.rows()) return null
        val crop = flattened.submat(Rect(x, y, w, h))
        val even = normalise(crop, kernelPx = 60)
        val out = MatOfByte()
        Imgcodecs.imencode(".jpg", even, out, MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 80))
        crop.release(); even.release()
        return out.toArray().also { out.release() }
    }

    private fun measure(ink: Mat, layout: SheetLayout, page: PageLayout): List<FloatArray> {
        val r = (SAMPLE_RADIUS * layout.bubbleRadius * PX_PER_MM).roundToInt()
        val side = 2 * r + 1
        val disk = Mat.zeros(side, side, CvType.CV_8UC1)
        Imgproc.circle(disk, Point(r.toDouble(), r.toDouble()), r, Scalar(255.0), -1)
        val diskArea = Core.countNonZero(disk).toFloat()
        val scratch = Mat()

        val count = page.lastQuestion - page.firstQuestion + 1
        val fills = List(count) { FloatArray(layout.spec.choices) }
        for (b in page.bubbles) {
            val x = (b.cx * PX_PER_MM).roundToInt() - r
            val y = (b.cy * PX_PER_MM).roundToInt() - r
            if (x < 0 || y < 0 || x + side > ink.cols() || y + side > ink.rows()) continue
            val roi = ink.submat(Rect(x, y, side, side))
            Core.bitwise_and(roi, disk, scratch)
            fills[b.question - page.firstQuestion][b.choiceIndex] = Core.countNonZero(scratch) / diskArea
            roi.release()
        }
        disk.release(); scratch.release()
        return fills
    }

    /**
     * How much darker the printed bubble outlines are than the paper just outside them, averaged over
     * every bubble. High when the layout matches the sheet; near zero when it is the wrong template.
     */
    private fun outlineContrast(normalised: Mat, layout: SheetLayout, page: PageLayout): Float {
        val rPx = layout.bubbleRadius * PX_PER_MM
        val half = (1.65 * rPx).roundToInt()
        val side = 2 * half + 1
        fun annulus(inner: Double, outer: Double): Mat {
            val m = Mat.zeros(side, side, CvType.CV_8UC1)
            Imgproc.circle(m, Point(half.toDouble(), half.toDouble()), (outer * rPx).roundToInt(), Scalar(255.0), -1)
            Imgproc.circle(m, Point(half.toDouble(), half.toDouble()), (inner * rPx).roundToInt(), Scalar(0.0), -1)
            return m
        }
        val ring = annulus(0.85, 1.15)
        val surround = annulus(1.35, 1.65)
        var total = 0.0
        var n = 0
        for (b in page.bubbles) {
            val x = (b.cx * PX_PER_MM).roundToInt() - half
            val y = (b.cy * PX_PER_MM).roundToInt() - half
            if (x < 0 || y < 0 || x + side > normalised.cols() || y + side > normalised.rows()) continue
            val roi = normalised.submat(Rect(x, y, side, side))
            total += Core.mean(roi, surround).`val`[0] - Core.mean(roi, ring).`val`[0]
            n++
            roi.release()
        }
        ring.release(); surround.release()
        return if (n == 0) 0f else (total / n).toFloat()
    }

    /**
     * Divides out uneven lighting (paper brightness estimated with a wide max-filter) and keeps
     * pixels well below paper level as ink (255).
     */
    private fun inkMask(gray: Mat, kernelPx: Int): Mat {
        val normalised = normalise(gray, kernelPx)
        val ink = Mat()
        Imgproc.threshold(normalised, ink, INK_LEVEL, 255.0, Imgproc.THRESH_BINARY_INV)
        normalised.release()
        return ink
    }

    /** Paper level maps to 255, darker marks to proportionally less. */
    private fun normalise(gray: Mat, kernelPx: Int): Mat {
        val f = 4
        val small = Mat()
        Imgproc.resize(gray, small, Size(), 1.0 / f, 1.0 / f, Imgproc.INTER_AREA)
        val k = max(3, kernelPx / f) or 1
        val element = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(k.toDouble(), k.toDouble()))
        Imgproc.dilate(small, small, element)
        Imgproc.GaussianBlur(small, small, Size(k.toDouble(), k.toDouble()), 0.0)
        val background = Mat()
        Imgproc.resize(small, background, gray.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)

        val normalised = Mat()
        Core.divide(gray, background, normalised, 255.0, CvType.CV_8U)
        Imgproc.GaussianBlur(normalised, normalised, Size(3.0, 3.0), 0.0)
        small.release(); element.release(); background.release()
        return normalised
    }

    private class Candidate(val center: Point, val area: Double, val hollow: Boolean)

    private class MarkerSearch(val corners: List<Point>?, val candidates: Int)

    /** Corners in full-frame pixels, ordered top-left, top-right, bottom-right (hollow), bottom-left. */
    private fun findMarkers(gray: Mat, layout: SheetLayout): MarkerSearch {
        val scale = min(1.0, MAX_SEARCH_DIM / max(gray.cols(), gray.rows()))
        val small = Mat()
        Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
        val ink = inkMask(small, kernelPx = (0.15 * min(small.rows(), small.cols())).roundToInt())

        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        // RETR_LIST, not EXTERNAL: against a dark desk the page edge joins the frame border into one outer
        // contour, and the markers sit inside its hole.
        Imgproc.findContours(ink.clone(), contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()

        val frameArea = small.rows().toDouble() * small.cols()
        val candidates = ArrayList<Candidate>()
        for (c in contours) {
            val area = Imgproc.contourArea(c)
            if (area < frameArea * 0.0002 || area > frameArea * 0.05) continue
            val box = Imgproc.minAreaRect(MatOfPoint2f(*c.toArray()))
            val w = box.size.width
            val h = box.size.height
            if (min(w, h) <= 0 || max(w, h) / min(w, h) > 1.35 || area / (w * h) < 0.85) continue
            candidates += Candidate(box.center, area, isHollow(ink, box.center, (w + h) / 2))
        }
        contours.forEach { it.release() }
        small.release(); ink.release()

        val corners = pickMarkers(withoutInnerDuplicates(candidates).sortedByDescending { it.area }.take(8), layout)
            ?.map { Point(it.x / scale, it.y / scale) }
        return MarkerSearch(corners, candidates.size)
    }

    /** The hole of the hollow marker is itself a square contour at the same centre; keep only the outer one. */
    private fun withoutInnerDuplicates(all: List<Candidate>): List<Candidate> = all.filter { c ->
        all.none { other -> other.area > c.area * 1.5 && hypot(other.center.x - c.center.x, other.center.y - c.center.y) < 0.25 * kotlin.math.sqrt(other.area) }
    }

    /** The hollow marker has a paper-white centre; solid ones are ink all through. */
    private fun isHollow(ink: Mat, centre: Point, side: Double): Boolean {
        val half = max(1, (0.15 * side).roundToInt())
        val x = (centre.x.roundToInt() - half).coerceIn(0, ink.cols() - 1)
        val y = (centre.y.roundToInt() - half).coerceIn(0, ink.rows() - 1)
        val w = min(2 * half, ink.cols() - x)
        val h = min(2 * half, ink.rows() - y)
        val roi = ink.submat(Rect(x, y, w, h))
        val mean = Core.mean(roi).`val`[0] / 255.0
        roi.release()
        return mean < 0.5
    }

    /** Best group of four similar squares, exactly one hollow, forming a plausible convex page outline. */
    private fun pickMarkers(c: List<Candidate>, layout: SheetLayout): List<Point>? {
        val m = layout.pages.first().markers
        val expectedAspect = (m[1].centerX - m[0].centerX) / (m[2].centerY - m[0].centerY)
        var best: List<Point>? = null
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
    private fun order(group: List<Candidate>): List<Point> {
        val cx = group.sumOf { it.center.x } / 4
        val cy = group.sumOf { it.center.y } / 4
        fun angle(p: Point) = atan2(p.y - cy, p.x - cx)
        val hollow = group.first { it.hollow }.center
        val others = group.filter { !it.hollow }.map { it.center }.sortedBy {
            ((angle(it) - angle(hollow)) % (2 * PI) + 2 * PI) % (2 * PI)
        }
        return listOf(others[1], others[2], hollow, others[0])
    }

    private fun isConvex(p: List<Point>): Boolean {
        var sign = 0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    private fun dist(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)
}
