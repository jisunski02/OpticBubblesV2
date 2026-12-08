package dev.jaysonguillen.opticbubbles.sheet

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanResult

/**
 * The green and red marking drawn over a scanned sheet: green rings on correct answers, red on wrong ones with the
 * right answer ringed in green, a tick or a cross on what the student shaded, the right answer ticked (with its letter at the end of the row on wrong items), and the score at the top. The student's name is left off on purpose.
 */
object ResultMarks {
    const val GREEN: Int = 0xFF1B9E3E.toInt()
    const val RED: Int = 0xFFD62828.toInt()
    const val AMBER: Int = 0xFFE08A00.toInt()
    private const val TINT_ALPHA = 70
    private const val WHITE: Int = 0xFFFFFFFF.toInt()

    /** Ring radius in mm: 1.5 bubble radii, but never so wide that neighbouring rings touch on a dense sheet. */
    fun ringRadius(layout: SheetLayout): Float = minOf(1.5f * layout.bubbleRadius, layout.choiceSpacing / 2 - 0.35f)

    fun draw(p: Painter, layout: SheetLayout, page: PageLayout, key: AnswerKey, answers: String, doubtful: Collection<Int> = emptyList()) {
        val r = layout.bubbleRadius
        val ringR = ringRadius(layout)
        val glyph = r * 1.5f

        /** What the student shaded: covered in solid colour with a white tick (right) or cross (wrong), so it can't be missed. */
        fun shaded(b: BubblePos, right: Boolean) {
            val color = if (right) GREEN else RED
            p.fillCircle(b.cx, b.cy, minOf(r * 1.25f, ringR), color)
            p.strokeCircle(b.cx, b.cy, ringR, 0.55f, color)
            if (right) tick(p, b.cx, b.cy, glyph, WHITE) else cross(p, b.cx, b.cy, glyph, WHITE)
        }

        /** The right answer on a wrong item: a green ring and tick on the empty bubble. */
        fun answer(b: BubblePos) {
            p.fillCircle(b.cx, b.cy, minOf(r * 1.25f, ringR), (GREEN and 0x00FFFFFF) or (TINT_ALPHA shl 24))
            p.strokeCircle(b.cx, b.cy, ringR, 0.55f, GREEN)
            tick(p, b.cx, b.cy, glyph, GREEN)
        }

        val at = page.bubbles.associateBy { it.question to it.choiceIndex }
        for (q in page.firstQuestion..page.lastQuestion) {
            val accepted = key.accepted(q - 1)
            val marked = answers[q - 1]
            if (key.accepts(q - 1, marked)) {
                at[q to (marked - 'A')]?.let { shaded(it, right = true) }
                continue
            }
            // Wrong, blank or more than one shaded: a cross on what they shaded, the right answer ticked, and its letter at the end of the row.
            for (letter in accepted) at[q to (letter - 'A')]?.let { answer(it) }
            if (marked in 'A'..'Z') at[q to (marked - 'A')]?.let { shaded(it, right = false) }
            else page.labels.firstOrNull { it.question == q }?.let { flagRow(p, it, if (marked == ScanResult.PARTIAL) AMBER else RED) }
            correctAtEnd(p, layout, page, q, at, accepted)
        }
        // Read, but only lightly or partly shaded: an amber box round the item number says "look at this one".
        for (item in doubtful) {
            val label = page.labels.firstOrNull { it.question == item + 1 } ?: continue
            if (answers.getOrNull(item).let { it == ScanResult.BLANK || it == ScanResult.MULTIPLE || it == ScanResult.PARTIAL }) continue
            flagRow(p, label, AMBER)
        }
        if (page.pageIndex == 0) writeScore(p, key, answers)
    }

    /** The right letter after the last bubble of a wrong item, where the gap before the next column has room for it. */
    private fun correctAtEnd(p: Painter, layout: SheetLayout, page: PageLayout, q: Int, at: Map<Pair<Int, Int>, BubblePos>, accepted: String) {
        val last = at[q to (layout.spec.choices - 1)] ?: return
        val start = last.cx + ringRadius(layout) + 0.9f
        val nextLabel = page.labels.filter { kotlin.math.abs(it.cy - last.cy) < 0.5f && it.right - it.boxWidth > last.cx }.minByOrNull { it.right }
        val limit = nextLabel?.let { it.right - it.boxWidth + 1.2f } ?: (SheetLayout.PAGE_WIDTH - 14f)
        val text = accepted.toList().joinToString("/")
        if (accepted.isEmpty() || limit - start - 0.4f < 2.4f * text.length) return
        p.text(text, start, last.cy + 1.15f, 3.3f, bold = true, align = TextAlign.LEFT, color = GREEN)
    }

    private fun tick(p: Painter, cx: Float, cy: Float, size: Float, color: Int) {
        val w = size * 0.2f
        p.strokeLine(cx - size * 0.42f, cy + size * 0.02f, cx - size * 0.1f, cy + size * 0.36f, w, color)
        p.strokeLine(cx - size * 0.1f, cy + size * 0.36f, cx + size * 0.46f, cy - size * 0.38f, w, color)
    }

    private fun cross(p: Painter, cx: Float, cy: Float, size: Float, color: Int) {
        val w = size * 0.2f; val d = size * 0.36f
        p.strokeLine(cx - d, cy - d, cx + d, cy + d, w, color)
        p.strokeLine(cx - d, cy + d, cx + d, cy - d, w, color)
    }

    /** Blank / double-shaded rows have no single wrong bubble, so box the item number in red. */
    private fun flagRow(p: Painter, label: QuestionLabel, color: Int = RED) {
        val w = label.boxWidth; val h = 5f
        p.strokeRoundRect(label.right - w + 1.2f, label.cy - h / 2, w, h, 0.8f, 0.4f, color)
    }

    /** Writes the score at the top right of the page, clear of the title and the boxes whichever of them are printed. */
    private fun writeScore(p: Painter, key: AnswerKey, answers: String) {
        val correct = answers.indices.count { key.accepts(it, answers[it]) }
        val pct = correct * 100 / key.spec.questions
        p.text("$correct / ${key.spec.questions}", SheetLayout.HEADER_RIGHT, 22.5f, 6.5f, bold = true, align = TextAlign.RIGHT, color = if (pct >= 50) GREEN else RED)
    }
}
