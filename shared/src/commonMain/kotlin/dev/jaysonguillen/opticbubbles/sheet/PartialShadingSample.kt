package dev.jaysonguillen.opticbubbles.sheet

import kotlin.math.sqrt

/**
 * A 20-item sheet filled in with every awkward kind of mark a student makes, for testing how the scanner copes: a clean
 * bubble, light pencil, half and quarter shaded bubbles, ticks, crosses, specks, hatching, an off-centre blob, and rows
 * with two marks. It is drawn with the same code that prints sheets, so it can be printed or shown on another screen.
 */
object PartialShadingSample {
    enum class Style(val label: String) {
        FULL("fully shaded, dark pen"),
        PENCIL("fully shaded, light pencil"),
        HALF_BOTTOM("bottom half shaded"),
        HALF_TOP("top half shaded"),
        QUARTER("one quarter shaded"),
        TICK("a tick over the bubble"),
        CROSS("a cross over the bubble"),
        DOT("a small dot"),
        SLASH("one diagonal stroke"),
        HATCH("diagonal hatching"),
        SMALL("small solid dot, a third of the bubble"),
        OFFSET("solid blob drifting off the bubble"),
        FAINT("fully shaded, but very faint pencil"),
    }

    class Mark(val choice: Int, val style: Style)

    /** [intended] is the letter the "student" was going for, so the sheet can be marked against a key made from them. */
    class Item(val question: Int, val intended: Char?, val marks: List<Mark>)

    val spec = SheetSpec(20, 4)

    val items: List<Item> = listOf(
        Item(1, 'B', listOf(Mark(1, Style.FULL))),
        Item(2, 'C', listOf(Mark(2, Style.PENCIL))),
        Item(3, 'A', listOf(Mark(0, Style.HALF_BOTTOM))),
        Item(4, 'D', listOf(Mark(3, Style.HALF_TOP))),
        Item(5, 'B', listOf(Mark(1, Style.QUARTER))),
        Item(6, 'C', listOf(Mark(2, Style.TICK))),
        Item(7, 'A', listOf(Mark(0, Style.CROSS))),
        Item(8, 'D', listOf(Mark(3, Style.DOT))),
        Item(9, 'B', listOf(Mark(1, Style.SLASH))),
        Item(10, 'C', listOf(Mark(2, Style.HATCH))),
        Item(11, 'A', listOf(Mark(0, Style.SMALL))),
        Item(12, 'B', listOf(Mark(1, Style.OFFSET))),
        Item(13, 'A', listOf(Mark(0, Style.FULL), Mark(1, Style.HALF_BOTTOM))),
        Item(14, null, listOf(Mark(2, Style.FULL), Mark(3, Style.FULL))),
        Item(15, 'D', listOf(Mark(3, Style.FULL), Mark(0, Style.DOT))),
        Item(16, null, listOf(Mark(1, Style.HALF_BOTTOM), Mark(2, Style.HALF_BOTTOM))),
        Item(17, null, emptyList()),
        Item(18, null, emptyList()),
        Item(19, null, emptyList()),
        Item(20, 'B', listOf(Mark(1, Style.FAINT))),
    )

    /** A key that matches what each item's "student" intended; items 14, 16, 17, 18 and 19 have no single intended answer and are keyed A. */
    val key: String = items.joinToString("") { (it.intended ?: 'A').toString() }

    private const val PEN = 0xFF14141C.toInt()
    private const val PENCIL = 0xFF6A6A72.toInt()
    private const val FAINT = 0xFFB4B4BC.toInt()
    private const val LINE = 0xFF2A2A32.toInt()

    /** Draws every mark onto a sheet already drawn by [SheetDrawing]. */
    fun draw(p: Painter, layout: SheetLayout, page: PageLayout) {
        val at = page.bubbles.associateBy { it.question to it.choiceIndex }
        for (item in items) for (mark in item.marks) {
            val b = at[item.question to mark.choice] ?: continue
            drawMark(p, b.cx, b.cy, layout.bubbleRadius, mark.style)
        }
    }

    private fun drawMark(p: Painter, cx: Float, cy: Float, r: Float, style: Style) {
        when (style) {
            Style.FULL -> p.fillCircle(cx, cy, r * 0.92f, PEN)
            Style.PENCIL -> p.fillCircle(cx, cy, r * 0.92f, PENCIL)
            Style.HALF_BOTTOM -> slices(p, cx, cy, r * 0.92f, PEN) { dy, _ -> dy >= 0f }
            Style.HALF_TOP -> slices(p, cx, cy, r * 0.92f, PEN) { dy, _ -> dy < 0f }
            Style.QUARTER -> slices(p, cx, cy, r * 0.92f, PEN, rightOnly = true) { dy, _ -> dy >= 0f }
            Style.TICK -> { p.strokeLine(cx - r * 0.7f, cy + r * 0.05f, cx - r * 0.15f, cy + r * 0.75f, 0.5f, LINE); p.strokeLine(cx - r * 0.15f, cy + r * 0.75f, cx + r * 0.9f, cy - r * 0.8f, 0.5f, LINE) }
            Style.CROSS -> { p.strokeLine(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f, 0.5f, LINE); p.strokeLine(cx - r * 0.7f, cy + r * 0.7f, cx + r * 0.7f, cy - r * 0.7f, 0.5f, LINE) }
            Style.DOT -> p.fillCircle(cx, cy, r * 0.25f, PEN)
            Style.SLASH -> p.strokeLine(cx - r * 0.8f, cy + r * 0.8f, cx + r * 0.8f, cy - r * 0.8f, 0.6f, LINE)
            Style.HATCH -> for (i in -2..2) p.strokeLine(cx - r * 0.9f + i * r * 0.45f, cy + r * 0.9f, cx + r * 0.2f + i * r * 0.45f, cy - r * 0.9f, 0.4f, LINE)
            Style.SMALL -> p.fillCircle(cx, cy, r * 0.42f, PEN)
            Style.OFFSET -> p.fillCircle(cx + r * 0.6f, cy + r * 0.5f, r * 0.9f, PEN)
            Style.FAINT -> p.fillCircle(cx, cy, r * 0.92f, FAINT)
        }
    }

    /** A disc built from thin horizontal bars (there is no pie primitive), keeping the bars [keep] accepts. */
    private fun slices(p: Painter, cx: Float, cy: Float, r: Float, color: Int, rightOnly: Boolean = false, keep: (dy: Float, dx: Float) -> Boolean) {
        val n = 14
        for (i in 0 until n) {
            val y0 = cy - r + 2 * r * i / n
            val y1 = cy - r + 2 * r * (i + 1) / n
            val mid = (y0 + y1) / 2 - cy
            if (!keep(mid, 0f)) continue
            val w = sqrt((r * r - mid * mid).coerceAtLeast(0f))
            p.fillRect(if (rightOnly) cx else cx - w, y0, if (rightOnly) w else 2 * w, y1 - y0, color)
        }
    }
}
