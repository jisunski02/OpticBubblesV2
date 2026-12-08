package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout

/** What to draw over one bubble while the camera is still looking at the sheet. */
enum class MarkKind {
    /** Shaded, and it is the key's answer: a solid green dot. */
    RightDot,
    /** Shaded, and it is not the key's answer: a solid red dot. */
    WrongDot,
    /** Where the right answer was, when the student got it wrong: a dotted green ring. */
    RightRing,
    /** Where the right answer is, when nothing (or two things) was shaded: a dotted red ring. */
    MissedRing,
    /** Where the right answer is, when the item was only partly shaded: a dotted amber ring, "look at this one". */
    PartialRing,
}

/** A mark in camera-frame pixels; [radius] is the bubble's radius in the same pixels. */
class LiveMark(val x: Float, val y: Float, val radius: Float, val kind: MarkKind)

object OverlayBuilder {
    /**
     * Compares what was read ([answers], one char per question on [page]) with the key and places a mark
     * on the matching bubble in the camera frame.
     */
    fun build(layout: SheetLayout, page: PageLayout, keyAnswers: String, answers: String, toFrame: DoubleArray, pxPerMm: Double = SheetReader.PX_PER_MM): Pair<List<LiveMark>, IntArray> {
        val at = HashMap<Int, dev.jaysonguillen.opticbubbles.sheet.BubblePos>(page.bubbles.size * 2)
        for (b in page.bubbles) at[b.question * 8 + b.choiceIndex] = b

        val marks = ArrayList<LiveMark>(answers.length * 2)
        var right = 0
        var wrong = 0
        fun mark(q: Int, choice: Int, kind: MarkKind) {
            val b = at[q * 8 + choice] ?: return
            val c = SheetReader.toFrame(toFrame, b.cx, b.cy, pxPerMm)
            val edge = SheetReader.toFrame(toFrame, b.cx + layout.bubbleRadius, b.cy, pxPerMm)
            marks += LiveMark(c[0], c[1], kotlin.math.hypot(edge[0] - c[0], edge[1] - c[1]), kind)
        }
        for ((i, read) in answers.withIndex()) {
            val q = page.firstQuestion + i
            val key = keyAnswers.getOrNull(q - 1)?.takeIf { it in 'A'..'Z' } ?: continue
            val keyChoice = key - 'A'
            when {
                read == key -> { mark(q, keyChoice, MarkKind.RightDot); right++ }
                read == ScanResult.PARTIAL -> { mark(q, keyChoice, MarkKind.PartialRing); wrong++ }
                read == ScanResult.BLANK || read == ScanResult.MULTIPLE -> { mark(q, keyChoice, MarkKind.MissedRing); wrong++ }
                else -> { mark(q, read - 'A', MarkKind.WrongDot); mark(q, keyChoice, MarkKind.RightRing); wrong++ }
            }
        }
        return marks to intArrayOf(right, wrong)
    }
}
