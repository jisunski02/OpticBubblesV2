package dev.jaysonguillen.opticbubbles.sheet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SheetHeaderTest {

    /** Remembers where everything was drawn, in mm. */
    private class Recorder : Painter {
        class Box(val kind: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val text: String = "")
        val boxes = ArrayList<Box>()
        override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) { boxes += Box("rect", x, y, x + w, y + h) }
        override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) { boxes += Box("circle", cx - r, cy - r, cx + r, cy + r) }
        override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) { boxes += Box("circle", cx - r, cy - r, cx + r, cy + r) }
        override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {}
        override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) { boxes += Box("box", x, y, x + w, y + h) }
        override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) {
            val width = text.length * size * 0.55f
            val left = when (align) { TextAlign.LEFT -> x; TextAlign.CENTER -> x - width / 2; TextAlign.RIGHT -> x - width }
            boxes += Box("text", left, y - size, left + width, y + size * 0.25f, text)
        }
    }

    private val layout = SheetLayout.build(SheetSpec(20, 4))
    private val headers = listOf(
        SheetHeader(),
        SheetHeader(title = "A very long sheet title that goes on and on", subtitle = "Springfield National High School · Mrs. Rivera", instructions = "x ".repeat(95)),
        SheetHeader(title = "", subtitle = "", instructions = "", showDate = false, showSubject = false, showScore = false),
        SheetHeader(instructions = "Use a black or blue pen only. Do not fold or staple this sheet. Shade one circle per item and erase any mistakes cleanly."),
    )

    @Test
    fun theDefaultTitleIsOpticBubblesSheet() {
        assertEquals("OpticBubbles Sheet", SheetHeader().title)
    }

    @Test
    fun textIsCutToWhatTheLayoutHasRoomFor() {
        val h = SheetHeader(title = "t".repeat(100), subtitle = " s ".repeat(60), instructions = "i".repeat(500)).fitted()
        assertEquals(SheetHeader.MAX_TITLE, h.title.length)
        assertTrue(h.subtitle.length <= SheetHeader.MAX_SUBTITLE && !h.subtitle.startsWith(" "))
        assertEquals(SheetHeader.MAX_INSTRUCTIONS, h.instructions.length)
    }

    @Test
    fun theHeaderStaysBetweenTheCornerSquaresAndTheBubbleHeadings() {
        for (header in headers) {
            val rec = Recorder()
            SheetDrawing.draw(rec, layout, layout.pages[0], header)
            val headerParts = rec.boxes.filter { it.y0 < 70f && it.kind != "circle" && !(it.kind == "rect" && it.x1 - it.x0 >= SheetLayout.MARKER_SIZE - 0.01f && it.y1 - it.y0 >= SheetLayout.MARKER_SIZE - 0.01f) }
            for (b in headerParts) {
                val what = "${b.kind} '${b.text}' in $header"
                assertTrue(b.x0 >= SheetLayout.HEADER_LEFT - 1f, "$what runs past the left edge (${b.x0})")
                assertTrue(b.x1 <= SheetLayout.HEADER_RIGHT + 1f, "$what runs past the right edge (${b.x1})")
                assertTrue(b.y1 <= 71f, "$what runs into the choice letters (${b.y1})")
            }
        }
    }

    @Test
    fun theNameBoxIsAlwaysPrintedWhereTheScannerCropsIt() {
        for (header in headers) {
            val rec = Recorder()
            SheetDrawing.draw(rec, layout, layout.pages[0], header)
            val box = rec.boxes.single { it.kind == "box" && it.x0 == SheetLayout.HEADER_LEFT && it.y0 == SheetLayout.NAME_BOX_Y }
            assertTrue(SheetLayout.NAME_X > box.x0 && SheetLayout.NAME_Y > box.y0, "the crop starts inside the box")
            assertTrue(SheetLayout.NAME_X + SheetLayout.NAME_WIDTH < box.x1 && SheetLayout.NAME_Y + SheetLayout.NAME_HEIGHT < box.y1, "the crop ends inside the box")
        }
    }

    @Test
    fun switchedOffBoxesAreNotDrawn() {
        val rec = Recorder()
        SheetDrawing.draw(rec, layout, layout.pages[0], SheetHeader(showDate = false, showSubject = false, showScore = false))
        assertEquals(listOf("NAME"), rec.boxes.filter { it.kind == "text" && it.text.all { c -> c.isUpperCase() } && it.y0 < 40f && it.text.length > 2 && it.text != "OpticBubbles Sheet" }.map { it.text })
        assertTrue(rec.boxes.none { it.kind == "text" && it.text.startsWith("/ ") })
    }

    @Test
    fun theShadingGuideShowsWrongWaysFirstAndTheRightWayLastAndCanBeSwitchedOff() {
        val on = Recorder().also { SheetDrawing.draw(it, layout, layout.pages[0], SheetHeader()) }
        val labels = on.boxes.filter { it.kind == "text" && (it.text == "WRONG" || it.text == "RIGHT") }
        assertEquals(listOf("WRONG", "RIGHT"), labels.sortedBy { it.x0 }.map { it.text })
        val off = Recorder().also { SheetDrawing.draw(it, layout, layout.pages[0], SheetHeader(showGuide = false)) }
        assertTrue(off.boxes.none { it.kind == "text" && (it.text == "WRONG" || it.text == "RIGHT") })
    }
}
