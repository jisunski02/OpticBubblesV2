package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertEquals

/** The outline the camera draws around the sheet: the page's four corners where they land in the picture. */
class SheetOutlineTest {
    private val layout = SheetLayout.build(SheetSpec(20, 4))

    @Test
    fun theOutlineIsThePagesFourCornersClockwiseFromTheTopLeftWhereTheMapPutsThem() {
        // A map that scales the straightened page (5 px per mm) by 2 and moves it 100 right and 50 down in the camera picture.
        val toFrame = doubleArrayOf(2.0, 0.0, 100.0, 0.0, 2.0, 50.0, 0.0, 0.0, 1.0)

        val outline = OverlayBuilder.pageOutline(layout, toFrame)

        val right = 100f + 210f * 5 * 2
        val bottom = 50f + 297f * 5 * 2
        assertEquals(listOf(100f, 50f, right, 50f, right, bottom, 100f, bottom), outline.toList())
    }

    @Test
    fun aTiltedSheetGivesATiltedOutline() {
        // Rotated a little: the top edge is no longer level, so the corners are not at the same height.
        val toFrame = doubleArrayOf(1.0, -0.1, 300.0, 0.1, 1.0, 200.0, 0.0, 0.0, 1.0)

        val outline = OverlayBuilder.pageOutline(layout, toFrame)

        assertEquals(300f, outline[0]); assertEquals(200f, outline[1])
        assert(outline[3] > outline[1]) { "the top-right corner sits lower than the top-left: ${outline.toList()}" }
    }
}
