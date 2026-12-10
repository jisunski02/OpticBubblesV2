package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout

/** What the camera screen draws over the picture: marks in the pixels of the picture that was read, and a running tally. */
class Overlay(
    val marks: List<LiveMark>,
    val right: Int,
    val wrong: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    /** The paper's four corners in the picture (see [OverlayBuilder.pageOutline]), for the outline drawn around the sheet. */
    val outline: FloatArray = FloatArray(0),
)

/** A sheet that was taken: what was read, and the straightened page it was read from. */
class Capture(val answers: String, val flattened: GrayImage, val doubtful: List<Int> = emptyList())

/**
 * Reads camera pictures one at a time. A sheet is accepted once [STABLE_FRAMES] consecutive pictures have matched it;
 * the ink fractions are averaged across them so one blurry picture can't flip an answer. Nothing is taken until
 * [capture] is called, so the teacher sees the live marks first.
 *
 * With [keepScanning] (a whole class in a row) the session goes on after a capture, and the sheet just taken can't be
 * taken again until it has been out of view for a moment, or a clearly different sheet is in front of the camera.
 */
class ScanSession(
    private val layout: SheetLayout,
    private val keyAnswers: String,
    private val keepScanning: Boolean,
    private val onStatus: (ScanStatus) -> Unit,
    private val onOverlay: (Overlay?) -> Unit,
    private val onCapture: (Capture) -> Unit,
    /** Milliseconds, only ever compared with itself. */
    private val clock: () -> Long,
) {
    private var paused = false
    private var captureRequested = false
    private var resetRequested = false
    private var needsNewSheet = false
    private var lastCaptured: String? = null
    private var absentSince = -1L
    private var absentFrames = 0
    private var lastSeen = 0L
    private val recent = ArrayDeque<List<FloatArray>>()
    private val stabilizer = AnswerStabilizer()
    private val page = layout.pages[0]

    /** The next steady reading is handed to [onCapture]. Ignored while the sheet isn't steadily in view. */
    fun capture() { captureRequested = true }

    /** Throws the last capture away (the teacher chose to rescan it): the sheet may be taken again straight away. */
    fun discardLast() {
        needsNewSheet = false
        lastCaptured = null
    }

    /** One grayscale picture from the camera. */
    fun process(gray: GrayImage) {
        if (paused) return
        if (resetRequested) { recent.clear(); stabilizer.reset(); resetRequested = false }
        when (val r = SheetReader.read(gray, layout, page)) {
            is SheetReading.NotFound -> { gone(); onStatus(ScanStatus.Searching); fade() }
            is SheetReading.WrongSheet -> { gone(); onStatus(ScanStatus.WrongSheet(r.found)); fade() }
            is SheetReading.Success -> {
                absentSince = -1L
                absentFrames = 0
                recent.addLast(r.fills)
                if (recent.size > STABLE_FRAMES) recent.removeFirst()
                // The live marks follow the pictures averaged so far, so they settle rather than flicker.
                val now = stabilizer.update(averagedFills(recent))
                if (needsNewSheet && recent.size == STABLE_FRAMES && clearlyDifferent(now, lastCaptured)) needsNewSheet = false
                onStatus(if (needsNewSheet) ScanStatus.NextSheet else ScanStatus.Reading(recent.size, STABLE_FRAMES))
                val (marks, counts) = OverlayBuilder.build(layout, page, keyAnswers, now, r.toFrame)
                lastSeen = clock()
                onOverlay(Overlay(marks, counts[0], counts[1], gray.width, gray.height, OverlayBuilder.pageOutline(layout, r.toFrame)))
                if (needsNewSheet) captureRequested = false
                if (captureRequested && recent.size == STABLE_FRAMES) {
                    captureRequested = false
                    lastCaptured = now
                    if (keepScanning) {
                        resetRequested = true
                        needsNewSheet = true
                    } else {
                        paused = true
                    }
                    onCapture(Capture(now, r.flattened, partlyShaded(now)))
                }
            }
        }
    }

    /** No sheet in this picture. Right after a capture, the view has to stay empty a moment before the next sheet counts as new. */
    private fun gone() {
        recent.clear()
        stabilizer.reset()
        captureRequested = false
        if (needsNewSheet) {
            val t = clock()
            if (absentSince < 0) absentSince = t
            absentFrames++
            // One or two dropped pictures (a shaky hand, a glare) don't mean the sheet was taken away.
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

    /** One missed picture shouldn't blink the marks off; only drop them once the sheet has been gone a moment. */
    private fun fade() {
        if (clock() - lastSeen > HOLD_MS) onOverlay(null)
    }

    /** 0-based items read as partly shaded, so the list can never disagree with the answers. */
    private fun partlyShaded(answers: String): List<Int> = answers.indices.filter { answers[it] == ScanResult.PARTIAL }

    /** The ink fractions of every item averaged over the recent pictures, so one blurry picture can't flip an answer. */
    private fun averagedFills(frames: List<List<FloatArray>>): List<FloatArray> = frames.first().indices.map { q ->
        FloatArray(frames.first()[q].size) { c -> frames.sumOf { it[q][c].toDouble() }.toFloat() / frames.size }
    }

    companion object {
        const val STABLE_FRAMES = 4
        private const val HOLD_MS = 350L
        private const val ABSENT_MS = 500L
        private const val ABSENT_FRAMES = 3
        private const val MIN_DIFFERENT_ITEMS = 8
    }
}
