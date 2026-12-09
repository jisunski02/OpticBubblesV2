package dev.jaysonguillen.opticbubbles.sheet

enum class TextAlign { LEFT, CENTER, RIGHT }

/** A drawing surface measured in millimetres from its top-left corner. Colours are 0xAARRGGBB. */
interface Painter {
    fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int)
    fun fillCircle(cx: Float, cy: Float, r: Float, color: Int)
    fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int)
    fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int)
    fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int)

    /** [y] is the text baseline and [size] the font size, both in millimetres. */
    fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int)
}

/** One typographic point in millimetres, since fonts are specified in points. */
const val MM_PER_PT = 25.4f / 72f

private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

/** The printed answer sheet: corner squares, the header, choice letters, item numbers and bubbles. */
object SheetDrawing {
    private const val INK = 0xFF1B1B24.toInt()
    private const val MUTED = 0xFF5C5C6B.toInt()
    private const val RULE = 0xFFB9B9C4.toInt()
    private const val TINT = 0xFFEFEFF4.toInt()
    /** Room the shading guide takes at the right end of the instructions strip. */
    private const val GUIDE_WIDTH = 56f

    /** [shaded] fills in bubbles (answer-key previews and scanner tests): question number -> the choice indexes to fill in (an item can have several). */
    fun draw(p: Painter, layout: SheetLayout, page: PageLayout, header: SheetHeader = SheetHeader(), shaded: Map<Int, Set<Int>> = emptyMap()) {
        for (m in page.markers) {
            p.fillRect(m.x, m.y, m.size, m.size, BLACK)
            if (m.hollow) {
                val half = SheetLayout.HOLLOW_INNER / 2
                p.fillRect(m.centerX - half, m.centerY - half, 2 * half, 2 * half, WHITE)
            }
        }

        drawHeader(p, layout, header.fitted())
        SheetCode.draw(p, layout.spec)

        if (header.showLetters) for (h in page.headers) p.text(h.letter.toString(), h.cx, h.cy, 9f * MM_PER_PT, true, TextAlign.CENTER, BLACK)
        for (l in page.labels) {
            p.text("${l.question}.", l.right, l.cy + 0.35f * layout.labelFontSize * MM_PER_PT, layout.labelFontSize * MM_PER_PT, true, TextAlign.RIGHT, BLACK)
        }

        val outline = 0.6f * MM_PER_PT
        for (b in page.bubbles) {
            if (b.choiceIndex in shaded[b.question].orEmpty()) p.fillCircle(b.cx, b.cy, layout.bubbleRadius, BLACK)
            p.strokeCircle(b.cx, b.cy, layout.bubbleRadius, outline, BLACK)
        }
    }

    /** Title with an accent rule, labelled boxes to write in, and the instructions on a tinted strip. */
    private fun drawHeader(p: Painter, layout: SheetLayout, h: SheetHeader) {
        val left = SheetLayout.HEADER_LEFT
        val right = SheetLayout.HEADER_RIGHT

        if (h.title.isNotEmpty()) {
            // Long titles shrink to stay clear of the corner square instead of running into it.
            val pt = (18f * minOf(1f, 24f / h.title.length)).coerceAtLeast(11f)
            p.text(h.title, left, 20.5f, pt * MM_PER_PT, true, TextAlign.LEFT, INK)
        }
        if (h.subtitle.isNotEmpty()) p.text(h.subtitle, left, 26f, 9f * MM_PER_PT, false, TextAlign.LEFT, MUTED)
        p.fillRect(left, 28.5f, right - left, 0.25f, RULE)
        p.fillRect(left, 28.1f, 22f, 1f, BLACK)

        val leftW = SheetLayout.NAME_BOX_WIDTH
        val rightX = left + leftW + 4f
        val rightW = right - rightX
        field(p, "NAME", left, SheetLayout.NAME_BOX_Y, leftW, SheetLayout.NAME_BOX_HEIGHT)
        if (h.showDate) field(p, "DATE", rightX, SheetLayout.NAME_BOX_Y, rightW, SheetLayout.NAME_BOX_HEIGHT)
        if (h.showSubject) field(p, "SUBJECT", left, 49.5f, leftW, 9f)
        if (h.showScore) {
            field(p, "SCORE", rightX, 49.5f, rightW, 9f)
            p.text("/ ${layout.spec.questions}", rightX + rightW - 3f, 49.5f + 5.9f, 11f * MM_PER_PT, true, TextAlign.RIGHT, INK)
        }

        if (h.instructions.isNotEmpty() || h.showGuide) {
            val guideW = if (h.showGuide) GUIDE_WIDTH else 0f
            val lines = if (h.instructions.isEmpty()) emptyList() else wrap(h.instructions, right - left - 8f - guideW - 3f, 8f * MM_PER_PT)
            val boxH = if (lines.size > 1) 9f else 7f
            val top = 69.2f - boxH
            p.fillRect(left, top, right - left, boxH, TINT)
            p.fillRect(left, top, 1f, boxH, BLACK)
            val lineGap = 3.4f
            val first = top + boxH / 2 - (lines.size - 1) * lineGap / 2 + 1f
            lines.forEachIndexed { i, line -> p.text(line, left + 4.2f, first + i * lineGap, 8f * MM_PER_PT, false, TextAlign.LEFT, INK) }
            if (h.showGuide) shadingGuide(p, right - 2.5f - guideW + 2f, top + boxH / 2)
        }
    }

    /**
     * How to shade, as printed exam sheets show it: the ways that are wrong (a tick, a cross, a speck, a half-filled bubble) and then the right one,
     * a fully filled bubble. The samples sit in the header, well away from the answer bubbles the scanner reads.
     */
    private fun shadingGuide(p: Painter, x: Float, cy: Float) {
        val r = 1.7f
        val label = 6f * MM_PER_PT
        var cx = x
        p.text("WRONG", cx, cy + label * 0.36f, label, true, TextAlign.LEFT, MUTED)
        cx += 8.2f + r
        for (kind in 0..3) {
            p.strokeCircle(cx, cy, r, 0.3f, INK)
            when (kind) {
                0 -> { p.strokeLine(cx - 1.2f, cy + 0.1f, cx - 0.3f, cy + 1.1f, 0.4f, INK); p.strokeLine(cx - 0.3f, cy + 1.1f, cx + 1.5f, cy - 1.2f, 0.4f, INK) }
                1 -> { p.strokeLine(cx - 1.2f, cy - 1.2f, cx + 1.2f, cy + 1.2f, 0.4f, INK); p.strokeLine(cx - 1.2f, cy + 1.2f, cx + 1.2f, cy - 1.2f, 0.4f, INK) }
                2 -> p.fillCircle(cx, cy, 0.55f, INK)
                else -> {
                    // Half shaded: the lower half of the bubble as thin horizontal bars, since there is no pie primitive.
                    val slices = 8
                    for (i in 0 until slices) {
                        val y0 = cy + r * i / slices; val y1 = cy + r * (i + 1) / slices
                        val half = kotlin.math.sqrt((r * r - ((y0 + y1) / 2 - cy) * ((y0 + y1) / 2 - cy)).coerceAtLeast(0f))
                        p.fillRect(cx - half, y0, 2 * half, y1 - y0, INK)
                    }
                }
            }
            cx += 2 * r + 1.8f
        }
        cx += 0.8f
        p.text("RIGHT", cx, cy + label * 0.36f, label, true, TextAlign.LEFT, MUTED)
        cx += 7.4f + r
        p.fillCircle(cx, cy, r, INK)
        p.strokeCircle(cx, cy, r, 0.3f, INK)
    }

    /** A small caps label above a rounded box the student writes in. */
    private fun field(p: Painter, label: String, x: Float, y: Float, w: Float, h: Float) {
        p.text(label, x + 0.6f, y - 1.3f, 6.5f * MM_PER_PT, true, TextAlign.LEFT, MUTED)
        p.strokeRoundRect(x, y, w, h, 1.6f, 0.35f, INK)
    }

    /** At most two lines, broken at spaces; there is no text measuring here, so a character is taken to be 0.55 of the font size wide. */
    private fun wrap(text: String, width: Float, size: Float): List<String> {
        val perLine = (width / (size * 0.55f)).toInt().coerceAtLeast(8)
        val lines = ArrayList<String>()
        var line = ""
        for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (next.length <= perLine || line.isEmpty()) line = next else { lines += line; line = word }
        }
        if (line.isNotEmpty()) lines += line
        if (lines.size > 2) { val kept = lines.take(2).toMutableList(); kept[1] = kept[1].take(perLine - 1).trimEnd() + "…"; return kept }
        return lines
    }
}
