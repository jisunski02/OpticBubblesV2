package dev.jaysonguillen.opticbubbles.scan

import androidx.camera.core.ImageAnalysis
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.camera.view.transform.OutputTransform
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import org.opencv.core.CvType
import org.opencv.core.Mat
import kotlin.math.min

/**
 * Reads camera frames one at a time. A page is accepted once [STABLE_FRAMES] consecutive frames
 * have matched the sheet; the ink fractions are averaged across them so one blurry frame can't flip an answer.
 */
class FrameProcessor(
    private val layout: SheetLayout,
    private val keyAnswers: String,
    /**
     * True when scanning many sheets in a row: after a capture the processor carries on by itself, and the sheet
     * just taken can't be taken again until it has been taken out of view for a moment, or a clearly different
     * sheet is in front of the camera. False stops after one.
     */
    private val keepScanning: Boolean,
    private val onStatus: (ScanStatus) -> Unit,
    private val onOverlay: (LiveOverlay?) -> Unit,
    private val onPage: (answers: String, pageJpeg: ByteArray, nameJpeg: ByteArray?, doubtful: List<Int>) -> Unit,
    /** Milliseconds, only ever compared with itself; replaced in tests. */
    private val clock: () -> Long = { SystemClock.uptimeMillis() },
) : ImageAnalysis.Analyzer {
    @Volatile private var paused = false
    @Volatile private var captureRequested = false
    @Volatile private var resetRequested = false
    /** After a capture, a capture is only possible once the sheet has been away for a moment or a clearly different one is shown. */
    @Volatile private var needsNewSheet = false
    private var lastCaptured: String? = null
    private var absentSince = -1L
    private var absentFrames = 0

    private val recent = ArrayDeque<List<FloatArray>>()
    private val stabilizer = AnswerStabilizer()
    private var latestFlat: Mat? = null
    private var lastSeen = 0L

    private val page = layout.pages[0]

    init {
        check(SheetScanner.ensureLoaded()) { "OpenCV failed to load" }
    }

    /**
     * Scanning carries on showing live marks until this is called; the next steady reading is then handed to
     * [onPage]. Ignored while the sheet isn't steadily in view.
     */
    fun capture() { captureRequested = true }

    /**
     * Throws the last capture away (the teacher chose to rescan it): the sheet in front of the camera may be taken
     * again straight away, instead of waiting for it to be lifted out of view.
     */
    fun discardLast() {
        needsNewSheet = false
        lastCaptured = null
    }


    override fun analyze(image: ImageProxy) {
        try {
            if (paused) return
            val gray = image.toGrayMat()
            try {
                process(gray) { ImageProxyTransformFactory().getOutputTransform(image) }
            } finally {
                gray.release()
            }
        } finally {
            image.close()
        }
    }

    /** One grayscale frame. [transform] is only asked for when a live overlay is being published. */
    internal fun process(gray: Mat, transform: () -> OutputTransform?) {
        if (paused) return
        if (resetRequested) { recent.clear(); stabilizer.reset(); resetRequested = false }
        when (val r = SheetScanner.scan(gray, layout, page)) {
            is SheetScanner.Result.NotFound -> { gone(); onStatus(ScanStatus.Searching); fade() }
            is SheetScanner.Result.WrongSheet -> { gone(); onStatus(ScanStatus.WrongSheet(r.found)); fade() }
            is SheetScanner.Result.Success -> {
                absentSince = -1L
                absentFrames = 0
                latestFlat?.release()
                latestFlat = r.flattened
                recent.addLast(r.fills)
                if (recent.size > STABLE_FRAMES) recent.removeFirst()
                // The live marks follow the frames averaged so far, so they settle rather than flicker.
                val now = stabilizer.update(averagedFills(recent))
                if (needsNewSheet && recent.size == STABLE_FRAMES && clearlyDifferent(now, lastCaptured)) needsNewSheet = false
                onStatus(if (needsNewSheet) ScanStatus.NextSheet else ScanStatus.Reading(recent.size, STABLE_FRAMES))
                val (marks, counts) = OverlayBuilder.build(layout, page, keyAnswers, now, r.toFrame, SheetScanner.PX_PER_MM)
                lastSeen = clock()
                onOverlay(LiveOverlay(marks, counts[0], counts[1], transform(), lastSeen, OverlayBuilder.pageOutline(layout, r.toFrame, SheetScanner.PX_PER_MM)))
                if (needsNewSheet) captureRequested = false
                if (captureRequested && recent.size == STABLE_FRAMES) {
                    captureRequested = false
                    val jpeg = SheetScanner.encodePage(latestFlat!!, layout)
                    val name = SheetScanner.encodeNameLine(latestFlat!!)
                    lastCaptured = now
                    if (keepScanning) {
                        resetRequested = true
                        needsNewSheet = true
                    } else {
                        paused = true
                    }
                    onPage(now, jpeg, name, now.indices.filter { now[it] == ScanResult.PARTIAL })
                }
            }
        }
    }

    /** No sheet in this frame. Right after a capture, the view has to stay empty for a moment before the next sheet counts as new. */
    private fun gone() {
        recent.clear()
        stabilizer.reset()
        captureRequested = false
        if (needsNewSheet) {
            val t = clock()
            if (absentSince < 0) absentSince = t
            absentFrames++
            // One or two dropped frames (a shaky hand, a glare) don't mean the sheet was taken away.
            if (absentFrames >= ABSENT_FRAMES && t - absentSince >= ABSENT_MS) needsNewSheet = false
        }
    }

    /**
     * The same sheet read twice can differ in a few borderline bubbles, so a slightly different reading proves nothing.
     * Only a reading that differs in many items is taken to be another sheet.
     */
    private fun clearlyDifferent(now: String, before: String?): Boolean {
        if (before == null || before.length != now.length) return true
        val differing = now.indices.count { now[it] != before[it] }
        return differing >= maxOf(MIN_DIFFERENT_ITEMS, now.length * 3 / 10)
    }

    /** One missed frame shouldn't blink the marks off; only drop them once the sheet has been gone a moment. */
    private fun fade() {
        if (clock() - lastSeen > HOLD_MS) onOverlay(null)
    }

    /** The ink fractions of every item averaged over the recent frames, so one blurry frame can't flip an answer. */
    private fun averagedFills(frames: List<List<FloatArray>>): List<FloatArray> = frames.first().indices.map { q ->
        FloatArray(frames.first()[q].size) { c -> frames.sumOf { it[q][c].toDouble() }.toFloat() / frames.size }
    }

    /** The Y plane of a YUV frame is already a grayscale image. */
    private fun ImageProxy.toGrayMat(): Mat {
        val plane = planes[0]
        val stride = plane.rowStride
        val bytes = ByteArray(stride * height)
        val buffer = plane.buffer
        buffer.get(bytes, 0, min(buffer.remaining(), bytes.size))
        val padded = Mat(height, stride, CvType.CV_8UC1)
        padded.put(0, 0, bytes)
        val gray = Mat()
        padded.submat(0, height, 0, width).copyTo(gray)
        padded.release()
        return gray
    }

    companion object {
        const val STABLE_FRAMES = 4
        private const val HOLD_MS = 350L
        /** How long, and over how many frames, the view must stay empty after a capture before another sheet is accepted. */
        private const val ABSENT_MS = 500L
        private const val ABSENT_FRAMES = 3
        private const val MIN_DIFFERENT_ITEMS = 8
    }
}
