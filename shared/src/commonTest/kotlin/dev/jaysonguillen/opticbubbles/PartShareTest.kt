package dev.jaysonguillen.opticbubbles

import androidx.compose.runtime.mutableStateListOf
import dev.jaysonguillen.opticbubbles.ui.PartDraft
import dev.jaysonguillen.opticbubbles.ui.isValid
import dev.jaysonguillen.opticbubbles.ui.scaleTo100
import dev.jaysonguillen.opticbubbles.ui.splitEqually
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PartShareTest {
    private fun parts(vararg w: Int) = mutableStateListOf(*w.mapIndexed { i, x -> PartDraft("P$i", x.toString()) }.toTypedArray())

    @Test fun adjustingOnePartLeavesTheOthersAlone() {
        val p = parts(20, 40, 40)
        p[0].weight = "50"
        assertEquals(listOf(50, 40, 40), p.map { it.weight.toInt() })
    }

    @Test fun splitEquallyAndFixTotal100() {
        for (n in 2..7) {
            val p = parts(*IntArray(n) { 1 })
            p.splitEqually()
            assertEquals(100, p.sumOf { it.weight.toInt() })
        }
        val q = parts(50, 50, 50)
        q.scaleTo100()
        assertEquals(100, q.sumOf { it.weight.toInt() })
        assertTrue(q.isValid)
        assertTrue(!parts(60, 60).isValid)
    }
}

class SharesTotalTest {
    @Test fun everyBuiltInPresetAndOddSplitTotals100() {
        for (preset in dev.jaysonguillen.opticbubbles.data.BoardPresets.all) assertEquals(100, dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(preset.parts.map { it.second }).sum(), preset.name)
        assertEquals(listOf(17, 17, 17, 17, 16, 16), dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(List(6) { 1 }))
        assertEquals(listOf(34, 33, 33), dev.jaysonguillen.opticbubbles.data.BoardGrading.shares(listOf(1, 1, 1)))
    }
}
