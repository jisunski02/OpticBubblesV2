package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.data.BoardRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BoardSetupMviTest {
    private val nursing = BoardPreset(5, "Nursing", "From the board", BoardRule(75, 75), listOf("A" to 1, "B" to 3))

    private class FakeSetup(initial: List<BoardPreset>) : BoardSetupRepository {
        val presets = MutableStateFlow(initial)
        val calls = mutableListOf<String>()
        override fun presets(): Flow<List<BoardPreset>> = presets
        override suspend fun savePreset(name: String, rule: BoardRule, parts: List<Pair<String, Int>>): Long { calls += "preset $name $rule $parts"; return 11 }
        override suspend fun createExam(name: String, rule: BoardRule, parts: List<Pair<String, Int>>, itemsPerPart: Int): Long { calls += "exam $name $rule $parts $itemsPerPart"; return 21 }
    }

    private fun store(fake: FakeSetup, scope: kotlinx.coroutines.CoroutineScope) = BoardSetupStore(ObserveBoardSetupPresets(fake), SaveBoardSetupAsPreset(fake), CreateBoardExam(fake), scope)

    @Test fun itemsAndHintFollowTheirRules() {
        assertEquals(20, boardItemsPerPart("20"))
        assertNull(boardItemsPerPart("19"))
        assertNull(boardItemsPerPart("151"))
        assertEquals("From the board", boardPresetHint(listOf(nursing), 5))
        assertEquals("Pick a preset to fill in its rule and parts, or set your own below.", boardPresetHint(listOf(nursing), null))
        assertEquals("No presets saved. Set your own rule and parts below, then save them as a preset to reuse.", boardPresetHint(emptyList(), null))
    }

    @Test fun theReducerFillsFromAPresetWithoutEveryPartAndGoesBlank() {
        var state = reduceBoardSetup(BoardSetupState(), BoardSetupResult.PresetChosen(nursing))
        assertEquals(5L, state.chosen)
        assertFalse(state.form.everyPart)
        assertEquals(listOf("25", "75"), state.form.parts.map { it.weight })
        state = reduceBoardSetup(state, BoardSetupResult.BlankChosen)
        assertNull(state.chosen)
        assertEquals(BoardFormFields(), state.form)
        assertEquals("123", reduceBoardSetup(state, BoardSetupResult.ItemsSet("1a2b3c4")).items)
    }

    @Test fun createNeedsAFilledFormAndAnswersWithTheTrimmedName() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSetup(listOf(nursing))
        val store = store(fake, backgroundScope)
        val effects = mutableListOf<BoardSetupEffect>()
        backgroundScope.launch { store.effects.collect { effects += it } }
        store.onIntent(BoardSetupIntent.Start)
        assertEquals(1, store.state.value.presets.size)

        store.onIntent(BoardSetupIntent.Create)
        assertTrue(fake.calls.isEmpty())
        store.onIntent(BoardSetupIntent.SetName("  LET Mock "))
        store.onIntent(BoardSetupIntent.ChoosePreset(nursing))
        assertTrue(store.state.value.canCreate)
        store.onIntent(BoardSetupIntent.SetItems("30"))
        store.onIntent(BoardSetupIntent.Create)
        assertEquals(listOf("exam   LET Mock  BoardRule(generalAverage=75, partMinimum=75) [(A, 25), (B, 75)] 30"), fake.calls)
        assertEquals(listOf<BoardSetupEffect>(BoardSetupEffect.Created(21, "LET Mock")), effects)
    }

    @Test fun savingAsAPresetChoosesItAndClosesTheDialog() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSetup(emptyList())
        val store = store(fake, backgroundScope)
        store.onIntent(BoardSetupIntent.AskSavePreset)
        assertTrue(store.state.value.savingPreset)
        store.onIntent(BoardSetupIntent.SavePreset("Mine"))
        assertFalse(store.state.value.savingPreset)
        assertEquals(11L, store.state.value.chosen)
        assertEquals(listOf("preset Mine BoardRule(generalAverage=75, partMinimum=50) [(Part 1, 100)]"), fake.calls)
    }
}
