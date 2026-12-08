package dev.jaysonguillen.opticbubbles.sheet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SheetCodeTest {
    /** A perfect picture of the code: dark squares read 0, paper reads 255. */
    private fun picture(cells: List<Boolean>, paper: Float = 255f, ink: Float = 0f): (Float, Float, Float) -> Float = { x, y, _ ->
        val i = (0 until SheetCode.CELLS).firstOrNull { c ->
            val cx = SheetCode.X0 + c * SheetCode.PITCH + SheetCode.CELL / 2
            kotlin.math.abs(x - cx) < 0.5f && kotlin.math.abs(y - (SheetCode.Y + SheetCode.CELL / 2)) < 0.5f
        }
        if (i != null && cells[i]) ink else paper
    }

    @Test
    fun everySheetSizeReadsBackAsItself() {
        for (q in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS) for (c in SheetSpec.MIN_CHOICES..SheetSpec.MAX_CHOICES) {
            val spec = SheetSpec(q, c)
            assertEquals(spec, SheetCode.read(picture(SheetCode.cells(spec))), "$spec")
        }
    }

    @Test
    fun differentSheetsHaveDifferentCodes() {
        val all = (SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS).flatMap { q -> (3..5).map { SheetCode.cells(SheetSpec(q, it)) } }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun aSheetWithoutACodeReadsAsNone() {
        assertNull(SheetCode.read { _, _, _ -> 255f })               // blank paper
        assertNull(SheetCode.read { _, _, _ -> 40f })                // all dark
        assertNull(SheetCode.read(picture(List(SheetCode.CELLS) { false })))
    }

    @Test
    fun anySingleMisreadSquareIsNotTrusted() {
        for (spec in listOf(SheetSpec(20, 3), SheetSpec(50, 4), SheetSpec(101, 5), SheetSpec(150, 3))) {
            for (flip in 0 until SheetCode.CELLS) {
                val cells = SheetCode.cells(spec).toMutableList().also { it[flip] = !it[flip] }
                assertNull(SheetCode.read(picture(cells)), "$spec with square $flip misread should read as no code")
            }
        }
    }

    @Test
    fun dimLightingStillReads() {
        val spec = SheetSpec(75, 5)
        assertEquals(spec, SheetCode.read(picture(SheetCode.cells(spec), paper = 170f, ink = 60f)))
    }
}
