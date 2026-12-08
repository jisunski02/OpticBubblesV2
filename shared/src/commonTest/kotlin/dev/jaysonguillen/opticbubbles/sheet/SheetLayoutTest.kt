package dev.jaysonguillen.opticbubbles.sheet

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SheetLayoutTest {

    private val allSpecs = (listOf(20, 21, 50, 51, 75, 76, 100, 101, 149, 150))
        .flatMap { q -> (3..5).map { SheetSpec(q, it) } }

    @Test
    fun specValidation() {
        assertFailsWith<IllegalArgumentException> { SheetSpec(19, 4) }
        assertFailsWith<IllegalArgumentException> { SheetSpec(151, 4) }
        assertFailsWith<IllegalArgumentException> { SheetSpec(20, 2) }
        assertFailsWith<IllegalArgumentException> { SheetSpec(20, 6) }
        assertEquals("20 items · A–D", SheetSpec(20, 4).summary)
    }

    @Test
    fun everySheetFitsOnOnePage() {
        for (spec in allSpecs) assertEquals(1, SheetLayout.build(spec).pages.size, "$spec")
    }

    @Test
    fun everyQuestionHasEveryChoiceExactlyOnce() {
        for (spec in allSpecs) {
            val bubbles = SheetLayout.build(spec).pages.flatMap { it.bubbles }
            assertEquals(spec.questions * spec.choices, bubbles.size, "$spec")
            val keys = bubbles.map { it.question to it.choiceIndex }.toSet()
            assertEquals(bubbles.size, keys.size, "duplicate bubble in $spec")
            for (q in 1..spec.questions) for (c in 0 until spec.choices) {
                assertTrue((q to c) in keys, "missing $q/$c in $spec")
            }
        }
    }

    @Test
    fun bubblesNeverOverlapEachOtherOrMarkers() {
        for (spec in allSpecs) {
            val layout = SheetLayout.build(spec)
            val minGap = layout.bubbleRadius * 2 + 1f
            for (page in layout.pages) {
                val b = page.bubbles
                for (i in b.indices) {
                    val a = b[i]
                    assertTrue(a.cx - layout.bubbleRadius >= 0 && a.cx + layout.bubbleRadius <= layout.pageWidth, "x out of page $spec")
                    for (m in page.markers) {
                        val inX = a.cx + layout.bubbleRadius > m.x - 3 && a.cx - layout.bubbleRadius < m.x + m.size + 3
                        val inY = a.cy + layout.bubbleRadius > m.y - 3 && a.cy - layout.bubbleRadius < m.y + m.size + 3
                        assertTrue(!(inX && inY), "bubble touches marker in $spec")
                    }
                    // Only nearby bubbles can collide; compare within the same page.
                    for (j in i + 1 until b.size) {
                        val d = hypot(a.cx - b[j].cx, a.cy - b[j].cy)
                        assertTrue(d >= minGap, "bubbles too close ($d) in $spec")
                    }
                }
            }
        }
    }

    @Test
    fun theOnePageCoversEveryItem() {
        val page = SheetLayout.build(SheetSpec(150, 4)).pages.single()
        assertEquals(1, page.firstQuestion)
        assertEquals(150, page.lastQuestion)
        assertEquals(1, page.pageCount)
    }

    @Test
    fun sheetsOfUpToAHundredKeepTheirOriginalGeometry() {
        // These may already be printed, so their bubble size and spacing must not move.
        for (q in listOf(20, 50, 75, 100)) for (c in 3..5) {
            val layout = SheetLayout.build(SheetSpec(q, c))
            assertEquals(2.4f, layout.bubbleRadius, "radius for $q x $c")
            assertEquals(10f, layout.labelFontSize)
        }
    }

    @Test
    fun denseSheetsStayLargeEnoughToShadeAndScan() {
        for (q in 101..150) for (c in 3..5) {
            val layout = SheetLayout.build(SheetSpec(q, c))
            assertTrue(layout.bubbleRadius >= 1.8f, "bubbles too small (${layout.bubbleRadius}) for $q x $c")
            assertTrue(layout.choiceSpacing - 2 * layout.bubbleRadius >= 1.7f, "bubbles too close for $q x $c")
        }
    }

    @Test
    fun itemNumbersNeverRunIntoABubble() {
        for (spec in allSpecs) {
            val layout = SheetLayout.build(spec)
            for (page in layout.pages) for (l in page.labels) {
                val left = l.right - l.boxWidth + 1.2f
                val right = l.right + 1.2f
                for (b in page.bubbles) {
                    val overlapsX = b.cx + layout.bubbleRadius > left && b.cx - layout.bubbleRadius < right
                    val overlapsY = kotlin.math.abs(b.cy - l.cy) < 2.5f + layout.bubbleRadius
                    assertTrue(!(overlapsX && overlapsY), "number ${l.question} overlaps bubble ${b.question}/${b.choiceIndex} in $spec")
                }
            }
        }
    }

    @Test
    fun onlyTheBottomRightMarkerIsHollow() {
        for (page in SheetLayout.build(SheetSpec(150, 4)).pages) {
            assertEquals(4, page.markers.size)
            assertEquals(listOf(false, false, false, true), page.markers.map { it.hollow })
            val (tl, tr, bl, br) = page.markers
            assertTrue(tl.x < tr.x && tl.y == tr.y && tl.x == bl.x && bl.y > tl.y && br.x == tr.x && br.y == bl.y)
        }
    }
}
