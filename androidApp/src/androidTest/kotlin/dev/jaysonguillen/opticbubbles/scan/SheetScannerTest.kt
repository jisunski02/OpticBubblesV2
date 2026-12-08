package dev.jaysonguillen.opticbubbles.scan

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Renders real PDF pages, degrades them like a phone photo, and checks the scanner reads the marks back. */
@RunWith(AndroidJUnit4::class)
class SheetScannerTest {
    private val px = 8.0

    @Before
    fun loadOpenCv() {
        assertTrue("OpenCV failed to load", SheetScanner.ensureLoaded())
    }

    private fun renderPage(layout: SheetLayout, pageIndex: Int): Mat {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, "scan-test-${layout.spec.questions}-${layout.spec.choices}.pdf")
        file.outputStream().use { AnswerSheetPdf.write(layout, it) }
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(pageIndex).use { page ->
                    val bmp = Bitmap.createBitmap((layout.pageWidth * px).toInt(), (layout.pageHeight * px).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val rgba = Mat()
                    Utils.bitmapToMat(bmp, rgba)
                    val gray = Mat()
                    Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                    rgba.release()
                    return gray
                }
            }
        }
    }

    /** Hand-shades bubbles: a little off-centre and not quite edge to edge, like a real pen or pencil. */
    private fun shade(page: Mat, p: PageLayout, marks: Map<Int, Set<Int>>, level: Double, seed: Int = 1) {
        val rnd = Random(seed)
        for (b in p.bubbles) {
            if (b.choiceIndex !in (marks[b.question] ?: continue)) continue
            val jx = (rnd.nextDouble() - 0.5) * 0.8
            val jy = (rnd.nextDouble() - 0.5) * 0.8
            Imgproc.circle(page, Point((b.cx + jx) * px, (b.cy + jy) * px), (2.0 * px).roundToInt(), Scalar(level), -1)
        }
    }

    private class Shot(
        val rotate: Double = 0.0,
        val tilt: Double = 0.0,
        val desk: Double = 70.0,
        val gradient: Double = 0.0,
        val blur: Double = 0.0,
        val noise: Double = 0.0,
        val fill: Double = 0.85,
    )

    private fun photograph(page: Mat, s: Shot, frameW: Int = 1440, frameH: Int = 1920): Mat {
        val w = page.cols().toDouble()
        val h = page.rows().toDouble()
        val rad = Math.toRadians(s.rotate)
        // Page corners about its centre, squeezed at the top for tilt, then rotated in the frame.
        val local = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (sx, sy) ->
            val squeeze = if (sy < 0) 1 - s.tilt else 1.0
            val x = sx * w / 2 * squeeze
            val y = sy * h / 2
            Point(x * cos(rad) - y * sin(rad), x * sin(rad) + y * cos(rad))
        }
        val bw = local.maxOf { it.x } - local.minOf { it.x }
        val bh = local.maxOf { it.y } - local.minOf { it.y }
        val f = s.fill * min(frameW / bw, frameH / bh)
        val dst = local.map { Point(frameW / 2 + it.x * f, frameH / 2 + it.y * f) }

        val src = MatOfPoint2f(Point(0.0, 0.0), Point(w, 0.0), Point(w, h), Point(0.0, h))
        val m = Imgproc.getPerspectiveTransform(src, MatOfPoint2f(*dst.toTypedArray()))
        val out = Mat()
        Imgproc.warpPerspective(page, out, m, Size(frameW.toDouble(), frameH.toDouble()), Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar(s.desk))

        if (s.gradient > 0) {
            val row = Mat(1, frameW, CvType.CV_32FC1)
            row.put(0, 0, FloatArray(frameW) { (1 - s.gradient * it / frameW).toFloat() })
            val grad = Mat()
            Core.repeat(row, frameH, 1, grad)
            val fl = Mat()
            out.convertTo(fl, CvType.CV_32F)
            Core.multiply(fl, grad, fl)
            fl.convertTo(out, CvType.CV_8U)
        }
        if (s.blur > 0) Imgproc.GaussianBlur(out, out, Size(0.0, 0.0), s.blur)
        if (s.noise > 0) {
            val n = Mat(frameH, frameW, CvType.CV_16SC1)
            Core.randn(n, 0.0, s.noise)
            val o16 = Mat()
            out.convertTo(o16, CvType.CV_16S)
            Core.add(o16, n, o16)
            o16.convertTo(out, CvType.CV_8U)
        }
        return out
    }

    private fun expected(p: PageLayout, marks: Map<Int, Set<Int>>) = buildString {
        for (q in p.firstQuestion..p.lastQuestion) {
            val m = marks[q].orEmpty()
            append(when (m.size) { 0 -> '_'; 1 -> 'A' + m.first(); else -> '*' })
        }
    }

    private fun randomMarks(p: PageLayout, choices: Int, seed: Int): Map<Int, Set<Int>> {
        val rnd = Random(seed)
        return (p.firstQuestion..p.lastQuestion).associateWith { setOf(rnd.nextInt(choices)) }
    }

    private fun check(spec: SheetSpec, pageIndex: Int, shot: Shot, marks: ((PageLayout) -> Map<Int, Set<Int>>)? = null, level: Double = 0.0, name: String) {
        val layout = SheetLayout.build(spec)
        val p = layout.pages[pageIndex]
        val answers = marks?.invoke(p) ?: randomMarks(p, spec.choices, seed = pageIndex + spec.questions)
        val sheet = renderPage(layout, pageIndex)
        shade(sheet, p, answers, level)
        val frame = photograph(sheet, shot)

        val result = SheetScanner.scan(frame, layout, p)
        if (result !is SheetScanner.Result.Success) fail("$name: sheet not found (${(result as SheetScanner.Result.NotFound).candidates} candidates)")
        val want = expected(p, answers)
        val got = (result as SheetScanner.Result.Success).answers
        val wrong = want.indices.filter { want[it] != got[it] }.map { "${p.firstQuestion + it}: want ${want[it]} got ${got[it]}" }
        assertTrue("$name: ${wrong.size}/${want.length} wrong -> ${wrong.take(8)}", wrong.isEmpty())
    }

    /**
     * The live overlay is drawn at positions projected from the printed page back into the camera frame.
     * On a rotated, tilted photo, a dot for a shaded bubble must sit on dark ink, and a ring for the right
     * answer the student did not shade must sit on paper.
     */
    @Test fun overlayMarksLandOnTheBubblesInTheCameraFrame() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val p = layout.pages[0]
        val sheet = renderPage(layout, 0)
        shade(sheet, p, randomMarks(p, spec.choices, seed = 9), 0.0)
        val frame = photograph(sheet, Shot(rotate = 25.0, tilt = 0.15, blur = 1.0))
        val r = SheetScanner.scan(frame, layout, p) as SheetScanner.Result.Success

        // A key that agrees with the student on even items and differs on odd ones.
        val key = String(CharArray(20) { i -> if (i % 2 == 0) r.answers[i] else 'A' + ((r.answers[i] - 'A' + 1) % spec.choices) })
        val (marks, counts) = OverlayBuilder.build(layout, p, key, r.answers, r.toFrame, SheetScanner.PX_PER_MM)
        org.junit.Assert.assertEquals(listOf(10, 10), counts.toList())
        org.junit.Assert.assertEquals(10 + 20, marks.size)   // right: 1 dot; wrong: 1 dot + 1 ring

        fun around(x: Float, y: Float): Double {
            var sum = 0.0; var n = 0
            for (dy in -2..2) for (dx in -2..2) {
                val v = frame.get((y + dy).roundToInt(), (x + dx).roundToInt()) ?: continue
                sum += v[0]; n++
            }
            return sum / n
        }
        for (m in marks) {
            val v = around(m.x, m.y)
            when (m.kind) {
                MarkKind.RightDot, MarkKind.WrongDot -> assertTrue("${m.kind} at (${m.x}, ${m.y}) should be on ink, was $v", v < 90)
                MarkKind.RightRing, MarkKind.MissedRing, MarkKind.PartialRing -> assertTrue("${m.kind} at (${m.x}, ${m.y}) should be on paper, was $v", v > 150)
            }
            assertTrue("radius ${m.radius}", m.radius in 6f..40f)
        }
    }

    /** Live marks keep showing, and the score is only taken once the teacher asks for it. */
    @Test fun theScoreIsOnlyTakenWhenTheTeacherAsksForIt() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val p = layout.pages[0]
        val marks = randomMarks(p, spec.choices, seed = 3)
        val sheet = renderPage(layout, 0)
        shade(sheet, p, marks, 0.0)
        val frame = photograph(sheet, Shot(rotate = 5.0, blur = 1.0))
        val empty = Mat(frame.rows(), frame.cols(), CvType.CV_8UC1, Scalar(70.0))

        var overlays = 0
        var pages = 0
        var read: String? = null
        fun processor() = FrameProcessor(
            layout, String(CharArray(20) { 'A' }), keepScanning = false,
            onStatus = {}, onOverlay = { if (it != null) overlays++ },
            onPage = { answers, jpeg, name, _ -> pages++; read = answers; assertTrue(jpeg.isNotEmpty()); assertTrue(name != null && name.isNotEmpty()) },
        )

        // Plenty of steady frames and no tap: marks appear, nothing is captured.
        val fp = processor()
        repeat(12) { fp.process(frame) { null } }
        org.junit.Assert.assertEquals("must not capture by itself", 0, pages)
        assertTrue("live marks should have been published ($overlays)", overlays >= 10)

        // The tap takes the next steady reading, and then the processor stops.
        fp.capture()
        fp.process(frame) { null }
        org.junit.Assert.assertEquals(1, pages)
        org.junit.Assert.assertEquals(expected(p, marks), read)
        fp.process(frame) { null }
        org.junit.Assert.assertEquals("nothing more after the capture", 1, pages)

        // A tap while the sheet is out of view is dropped rather than firing later.
        pages = 0
        val fp2 = processor()
        fp2.capture()
        fp2.process(empty) { null }
        repeat(8) { fp2.process(frame) { null } }
        org.junit.Assert.assertEquals(0, pages)
    }

    /**
     * The reported bug: one sheet saved three times. After a save, a sheet that is still in front of the camera must not
     * be saveable again, however the camera happens to read it from frame to frame.
     */
    @Test fun aSheetJustSavedCannotBeSavedAgain() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val p = layout.pages[0]
        val marks = randomMarks(p, 4, seed = 1)
        val first = photograph(renderPage(layout, 0).also { shade(it, p, marks, 0.0) }, Shot(rotate = 3.0, blur = 1.0))
        // The same sheet read a little differently: three borderline bubbles flip, as they do from frame to frame on a real camera.
        val wobble = marks.toMutableMap().also { m -> for (q in listOf(3, 9, 14)) m[q] = setOf((m.getValue(q).first() + 1) % 4) }
        val firstWobbly = photograph(renderPage(layout, 0).also { shade(it, p, wobble, 0.0) }, Shot(rotate = 3.0, blur = 1.0))
        val other = photograph(renderPage(layout, 0).also { shade(it, p, randomMarks(p, 4, seed = 2), 0.0) }, Shot(rotate = 3.0, blur = 1.0))
        val empty = Mat(first.rows(), first.cols(), CvType.CV_8UC1, Scalar(70.0))

        var clock = 0L
        val taken = ArrayList<String>()
        val fp = FrameProcessor(
            layout, String(CharArray(20) { 'A' }), keepScanning = true,
            onStatus = {}, onOverlay = {}, onPage = { a, _, _, _ -> taken += a },
            clock = { clock },
        )
        fun see(frame: Mat) { clock += 100; fp.process(frame) { null } }
        fun tapSave(times: Int = 1, frame: Mat = first) { repeat(times) { fp.capture(); see(frame) } }

        repeat(6) { see(first) }
        tapSave()
        org.junit.Assert.assertEquals(1, taken.size)

        // Still in front of the camera, and the camera's reading flickers between two versions: taps are ignored.
        repeat(5) { see(first); see(firstWobbly) }
        tapSave(times = 3)
        tapSave(times = 3, frame = firstWobbly)
        org.junit.Assert.assertEquals("one sheet, one score, however many taps", 1, taken.size)

        // A brief gap (a couple of dropped frames, under half a second) isn't the sheet being taken away.
        see(empty); see(empty)
        repeat(6) { see(first) }
        tapSave(times = 3)
        org.junit.Assert.assertEquals(1, taken.size)

        // Taking the sheet away for a moment and putting it back is a new scan, and then only one is taken per tap.
        repeat(6) { see(empty) }
        repeat(6) { see(first) }
        tapSave(times = 3)
        org.junit.Assert.assertEquals(2, taken.size)

        // A clearly different sheet can be saved straight away, without a gap.
        repeat(6) { see(other) }
        tapSave(times = 3, frame = other)
        org.junit.Assert.assertEquals(3, taken.size)
        org.junit.Assert.assertEquals(expected(p, randomMarks(p, 4, seed = 2)), taken[2])
    }

    /** "Rescan" in the naming step throws the reading away: the same sheet can be taken again at once, no lifting away. */
    @Test fun aDiscardedSheetCanBeTakenAgainStraightAway() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val p = layout.pages[0]
        val frame = photograph(renderPage(layout, 0).also { shade(it, p, randomMarks(p, 4, seed = 1), 0.0) }, Shot(rotate = 3.0, blur = 1.0))

        var taken = 0
        val fp = FrameProcessor(layout, String(CharArray(20) { 'A' }), keepScanning = true, onStatus = {}, onOverlay = {}, onPage = { _, _, _, _ -> taken++ })
        repeat(6) { fp.process(frame) { null } }
        fp.capture(); fp.process(frame) { null }
        org.junit.Assert.assertEquals(1, taken)

        fp.capture(); repeat(3) { fp.process(frame) { null } }
        org.junit.Assert.assertEquals("a sheet that was kept can't be taken twice", 1, taken)

        fp.discardLast()
        repeat(6) { fp.process(frame) { null } }
        fp.capture(); fp.process(frame) { null }
        org.junit.Assert.assertEquals("a discarded sheet can be rescanned immediately", 2, taken)
    }

    /**
     * The reported bug: after "Save sheet" in a batch the camera froze on the last marks and nothing more could be
     * scanned. Scanning must go on by itself: marks keep updating, the status says to show the next sheet, and the
     * next sheet becomes ready to save.
     */
    @Test fun afterSavingASheetInABatchTheCameraKeepsScanning() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val p = layout.pages[0]
        val first = photograph(renderPage(layout, 0).also { shade(it, p, randomMarks(p, 4, seed = 1), 0.0) }, Shot(rotate = 2.0, blur = 1.0))
        val second = photograph(renderPage(layout, 0).also { shade(it, p, randomMarks(p, 4, seed = 2), 0.0) }, Shot(rotate = 2.0, blur = 1.0))
        val empty = Mat(first.rows(), first.cols(), CvType.CV_8UC1, Scalar(70.0))

        val statuses = ArrayList<ScanStatus>()
        var overlays = 0
        var saved = 0
        val fp = FrameProcessor(
            layout, String(CharArray(20) { 'A' }), keepScanning = true,
            onStatus = { statuses += it }, onOverlay = { if (it != null) overlays++ }, onPage = { _, _, _, _ -> saved++ },
        )
        repeat(6) { fp.process(first) { null } }
        fp.capture(); fp.process(first) { null }
        org.junit.Assert.assertEquals(1, saved)

        val before = overlays
        statuses.clear()
        repeat(5) { fp.process(first) { null } }
        assertTrue("marks must keep updating after a save ($before -> $overlays)", overlays > before)
        assertTrue("the status should ask for the next sheet", statuses.all { it is ScanStatus.NextSheet })

        // The teacher takes the sheet away and shows the next one: it reads, becomes ready, and saves.
        fp.process(empty) { null }
        org.junit.Assert.assertTrue(statuses.last() is ScanStatus.Searching)
        statuses.clear()
        repeat(6) { fp.process(second) { null } }
        assertTrue("the next sheet should be ready to save", (statuses.last() as? ScanStatus.Reading)?.let { it.frames >= it.needed } == true)
        fp.capture(); fp.process(second) { null }
        org.junit.Assert.assertEquals(2, saved)
    }

    /** The photo of the Name box must be cut from where the box is, even on a rotated, tilted photo. */
    @Test fun theNamePhotoShowsTheNameBox() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val p = layout.pages[0]
        val frame = photograph(renderPage(layout, 0), Shot(rotate = 12.0, tilt = 0.1, blur = 1.0))
        val r = SheetScanner.scan(frame, layout, p) as SheetScanner.Result.Success

        val jpeg = SheetScanner.encodeNameLine(r.flattened)!!
        val crop = org.opencv.imgcodecs.Imgcodecs.imdecode(org.opencv.core.MatOfByte(*jpeg), org.opencv.imgcodecs.Imgcodecs.IMREAD_GRAYSCALE)
        org.junit.Assert.assertEquals((SheetLayout.NAME_WIDTH * px).roundToInt(), crop.cols())
        org.junit.Assert.assertEquals((SheetLayout.NAME_HEIGHT * px).roundToInt(), crop.rows())
        assertTrue("small enough to keep with every score (${jpeg.size} bytes)", jpeg.size < 60_000)

        // The crop is the inside of the printed box, so it is clear paper for the handwriting: next to no dark pixels, and in
        // particular none of the box's own outline, which is cut away just outside the crop.
        var dark = 0
        for (y in 0 until crop.rows()) for (x in 0 until crop.cols()) if (crop.get(y, x)[0] < 140.0) dark++
        assertTrue("the name box should be empty paper ($dark dark pixels of ${crop.cols() * crop.rows()})", dark < crop.cols() * crop.rows() * 0.01)
    }

    @Test fun cleanUpright() = check(SheetSpec(20, 4), 0, Shot(), name = "clean")

    @Test fun threeChoices() = check(SheetSpec(20, 3), 0, Shot(rotate = 4.0), name = "A-C")

    @Test fun fiveChoices() = check(SheetSpec(40, 5), 0, Shot(rotate = -6.0), name = "A-E")

    @Test fun slightRotationAndTilt() = check(SheetSpec(20, 4), 0, Shot(rotate = 8.0, tilt = 0.08), name = "rot8 tilt")

    @Test fun strongRotationAndTilt() = check(SheetSpec(20, 4), 0, Shot(rotate = 25.0, tilt = 0.15), name = "rot25 tilt15")

    @Test fun upsideDown() = check(SheetSpec(20, 4), 0, Shot(rotate = 180.0), name = "180")

    @Test fun sideways90() = check(SheetSpec(20, 4), 0, Shot(rotate = 90.0), name = "90")

    @Test fun sideways270() = check(SheetSpec(20, 4), 0, Shot(rotate = -90.0), name = "270")

    @Test fun unevenLightBlurAndNoise() =
        check(SheetSpec(20, 4), 0, Shot(rotate = 5.0, tilt = 0.06, gradient = 0.5, blur = 1.5, noise = 6.0), name = "light+blur+noise")

    @Test fun lightPencil() =
        check(SheetSpec(20, 4), 0, Shot(rotate = 3.0, gradient = 0.4, blur = 1.2), level = 110.0, name = "pencil")

    @Test fun brightDesk() = check(SheetSpec(20, 4), 0, Shot(desk = 235.0, rotate = 6.0), name = "bright desk")

    @Test
    fun blankAndDoubleShadedRows() = check(
        SheetSpec(20, 4), 0, Shot(rotate = 2.0),
        marks = { p -> randomMarks(p, 4, 9).toMutableMap().apply { put(5, emptySet()); put(6, setOf(0, 2)); put(13, emptySet()); put(14, setOf(1, 3)) } },
        name = "blank+multiple",
    )

    @Test fun dense150x5() = check(SheetSpec(150, 5), 0, Shot(rotate = 4.0, tilt = 0.05, blur = 1.0), name = "150x5")

    @Test fun dense150x3() = check(SheetSpec(150, 3), 0, Shot(rotate = -3.0, tilt = 0.04, blur = 1.0), name = "150x3")

    @Test fun dense101x4() = check(SheetSpec(101, 4), 0, Shot(rotate = 6.0, tilt = 0.06, blur = 1.0), name = "101x4")

    @Test
    fun dense150x5WithBadLight() =
        check(SheetSpec(150, 5), 0, Shot(rotate = 2.0, tilt = 0.05, gradient = 0.4, blur = 1.2, noise = 5.0), name = "150x5 light+noise")

    @Test
    fun dense150x5LightPencil() =
        check(SheetSpec(150, 5), 0, Shot(rotate = 3.0, gradient = 0.3, blur = 1.0), level = 110.0, name = "150x5 pencil")

    @Test
    fun noSheetInFrame() {
        val layout = SheetLayout.build(SheetSpec(20, 4))
        val frame = Mat(1920, 1440, CvType.CV_8UC1, Scalar(120.0))
        Imgproc.rectangle(frame, Point(100.0, 100.0), Point(300.0, 300.0), Scalar(0.0), -1)
        Imgproc.rectangle(frame, Point(900.0, 1500.0), Point(1100.0, 1700.0), Scalar(0.0), -1)
        assertTrue(SheetScanner.scan(frame, layout, layout.pages[0]) is SheetScanner.Result.NotFound)
    }

    @Test
    fun wrongTemplateIsRejected() {
        val real = SheetLayout.build(SheetSpec(20, 4))
        val sheet = renderPage(real, 0)
        shade(sheet, real.pages[0], randomMarks(real.pages[0], 4, 1), 0.0)
        val frame = photograph(sheet, Shot(rotate = 3.0, blur = 1.5, noise = 6.0))
        for ((q, c) in listOf(40 to 4, 30 to 5, 20 to 3, 25 to 4, 100 to 4)) {
            val layout = SheetLayout.build(SheetSpec(q, c))
            val r = SheetScanner.scan(frame, layout, layout.pages[0])
            assertTrue("a ${q}x$c template should not accept a 20x4 sheet, got $r", r is SheetScanner.Result.WrongSheet)
            // The sheet's printed code says what it is, so the teacher can be told which key to use instead.
            org.junit.Assert.assertEquals("a ${q}x$c key: the sheet should say what it is", SheetSpec(20, 4), (r as SheetScanner.Result.WrongSheet).found)
        }
        val ok = SheetScanner.scan(frame, real, real.pages[0])
        assertTrue("the right template must still be accepted", ok is SheetScanner.Result.Success)
    }

    @Test
    fun aDenseSheetIsNamedWhenScannedWithTheWrongKey() {
        // Photographed in poorer conditions too: 150 items, A-E, rotated, tilted and blurred, with a short key chosen.
        val real = SheetLayout.build(SheetSpec(150, 5))
        val sheet = renderPage(real, 0)
        shade(sheet, real.pages[0], randomMarks(real.pages[0], 5, 3), 0.0)
        val frame = photograph(sheet, Shot(rotate = 5.0, tilt = 0.06, blur = 1.0, noise = 5.0))
        val wrong = SheetLayout.build(SheetSpec(20, 3))
        val r = SheetScanner.scan(frame, wrong, wrong.pages[0])
        assertTrue("got $r", r is SheetScanner.Result.WrongSheet)
        org.junit.Assert.assertEquals(SheetSpec(150, 5), (r as SheetScanner.Result.WrongSheet).found)
    }
}
