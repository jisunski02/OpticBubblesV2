package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.ui.BoardFormEdit
import dev.jaysonguillen.opticbubbles.ui.BoardFormFields
import dev.jaysonguillen.opticbubbles.ui.BoardPartLine
import dev.jaysonguillen.opticbubbles.ui.applyBoardFormEdit
import dev.jaysonguillen.opticbubbles.ui.areBoardPartsValid
import dev.jaysonguillen.opticbubbles.ui.scaleBoardPartsTo100
import dev.jaysonguillen.opticbubbles.ui.splitBoardPartsEqually
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PartShareTest {
    private fun parts(vararg weights: Int) = weights.mapIndexed { index, weight -> BoardPartLine("P$index", weight.toString()) }

    @Test fun adjustingOnePartLeavesTheOthersAlone() {
        val edited = applyBoardFormEdit(BoardFormFields(parts = parts(20, 40, 40)), BoardFormEdit.SetWeight(0, "50"))
        assertEquals(listOf(50, 40, 40), edited.parts.map { it.weight.toInt() })
    }

    @Test fun splitEquallyAndFixTotal100() {
        for (partCount in 2..7) {
            val split = splitBoardPartsEqually(parts(*IntArray(partCount) { 1 }))
            assertEquals(100, split.sumOf { it.weight.toInt() })
        }
        val scaled = scaleBoardPartsTo100(parts(50, 50, 50))
        assertEquals(100, scaled.sumOf { it.weight.toInt() })
        assertTrue(areBoardPartsValid(scaled))
        assertTrue(!areBoardPartsValid(parts(60, 60)))
    }
}

class SharesTotalTest {
    @Test fun everyBuiltInPresetAndOddSplitTotals100() {
        for (preset in dev.jaysonguillen.opticbubbles.data.BoardPresets.all) assertEquals(100, dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(preset.parts.map { it.second }).sum(), preset.name)
        assertEquals(listOf(17, 17, 17, 17, 16, 16), dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(List(6) { 1 }))
        assertEquals(listOf(34, 33, 33), dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(listOf(1, 1, 1)))
    }
}
