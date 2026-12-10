package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.data.BoardRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rules the setup and preset forms share: digits only, valid parts, moving and splitting. */
class BoardFormMviTest {
    @Test fun percentFieldsKeepOnlyThreeDigits() {
        var form = applyBoardFormEdit(BoardFormFields(), BoardFormEdit.Average("8a5x99"))
        assertEquals("859", form.average)
        form = applyBoardFormEdit(form, BoardFormEdit.Minimum("12"))
        assertEquals("12", form.minimum)
        assertNull(form.averageValue)
    }

    @Test fun everyPartUsesTheAverageAsTheMinimum() {
        val form = BoardFormFields(average = "80", minimum = "x", everyPart = true)
        assertEquals(BoardRule(80, 80), form.rule)
        assertNull(form.copy(everyPart = false).rule)
    }

    @Test fun partsNeedDistinctNamesAndAddUpTo100() {
        assertTrue(areBoardPartsValid(listOf(BoardPartLine("A", "40"), BoardPartLine("B", "60"))))
        assertFalse(areBoardPartsValid(listOf(BoardPartLine("A", "40"), BoardPartLine(" a ", "60"))))
        assertFalse(areBoardPartsValid(listOf(BoardPartLine("A", "40"), BoardPartLine("B", "50"))))
        assertFalse(areBoardPartsValid(emptyList()))
    }

    @Test fun addMoveRemoveAndSplit() {
        var form = BoardFormFields()
        form = applyBoardFormEdit(form, BoardFormEdit.AddPart)
        assertEquals(listOf("100", "1"), form.parts.map { it.weight })
        form = applyBoardFormEdit(form, BoardFormEdit.RenamePart(1, "Second\n"))
        form = applyBoardFormEdit(form, BoardFormEdit.MovePart(1, -1))
        assertEquals(listOf("Second", "Part 1"), form.parts.map { it.name })
        assertEquals(form, applyBoardFormEdit(form, BoardFormEdit.MovePart(0, -1)))
        form = applyBoardFormEdit(form, BoardFormEdit.SplitEqually)
        assertEquals(listOf("50", "50"), form.parts.map { it.weight })
        form = applyBoardFormEdit(form, BoardFormEdit.RemovePart(0))
        assertEquals(1, form.parts.size)
        assertEquals(form, applyBoardFormEdit(form, BoardFormEdit.RemovePart(0)))
    }

    @Test fun aPresetFillsTheFormAndOnlyTheEditorSwitchesEveryPartOn() {
        val preset = BoardPreset(3, "Nursing", "note", BoardRule(75, 75), listOf("A" to 1, "B" to 1))
        assertTrue(boardFormOf(preset, everyPartFromRule = true).everyPart)
        assertFalse(boardFormOf(preset, everyPartFromRule = false).everyPart)
        assertEquals(listOf("50", "50"), boardFormOf(preset, true).parts.map { it.weight })
        assertEquals(listOf(BoardPartLine("Part 1", "100")), boardFormOf(preset.copy(parts = emptyList()), true).parts)
    }
}
