package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SheetGeneratorMviTest {
    @Test
    fun theSheetNeedsAWholeNumberOfQuestionsInsideTheSupportedRange() {
        assertEquals(SheetSpec(20, 4), SheetGeneratorState().spec)
        assertEquals("answer-sheet-20-4", SheetGeneratorState().fileName)
        assertNull(sheetSpecOrNull("", 4))
        assertNull(sheetSpecOrNull("abc", 4))
        assertNull(sheetSpecOrNull((SheetSpec.MIN_QUESTIONS - 1).toString(), 4))
        assertNull(sheetSpecOrNull((SheetSpec.MAX_QUESTIONS + 1).toString(), 4))
        assertEquals(SheetSpec(SheetSpec.MAX_QUESTIONS, 5), sheetSpecOrNull(SheetSpec.MAX_QUESTIONS.toString(), 5))
    }

    @Test
    fun theReducerKeepsWhatWasTypedAndPicked() {
        var state = reduceSheetGenerator(SheetGeneratorState(), SheetGeneratorResult.QuestionsChanged("50"))
        state = reduceSheetGenerator(state, SheetGeneratorResult.ChoicesChanged(5))
        assertEquals(SheetSpec(50, 5), state.spec)
    }

    @Test
    fun theStoreTurnsIntentsIntoState() = runTest(UnconfinedTestDispatcher()) {
        val store = SheetGeneratorStore(backgroundScope)
        store.onIntent(SheetGeneratorIntent.ChangeQuestions("1"))
        assertNull(store.state.value.spec)
        store.onIntent(SheetGeneratorIntent.ChangeQuestions("40"))
        store.onIntent(SheetGeneratorIntent.ChangeChoices(3))
        assertEquals("answer-sheet-40-3", store.state.value.fileName)
    }
}
