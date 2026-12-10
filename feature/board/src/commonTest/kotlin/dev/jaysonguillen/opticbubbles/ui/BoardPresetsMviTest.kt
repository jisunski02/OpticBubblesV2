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
class BoardPresetsMviTest {
    private fun preset(id: Long) = BoardPreset(id, "Preset $id", "note", BoardRule(75, 50), listOf("A" to 1, "B" to 1))

    private class FakePresets(initial: List<BoardPreset>) : BoardPresetsRepository {
        val presets = MutableStateFlow(initial)
        val calls = mutableListOf<String>()
        var restored = 0
        override fun presets(): Flow<List<BoardPreset>> = presets
        override suspend fun savePreset(id: Long?, name: String, note: String, rule: BoardRule, parts: List<Pair<String, Int>>): Long { calls += "save $id $name $note $rule $parts"; return 9 }
        override suspend fun deletePreset(id: Long) { calls += "delete $id" }
        override suspend fun restoreBuiltIn(): Int = restored
    }

    @Test fun restoreMessagesKeepTheirWording() {
        assertEquals("All the built-in presets are already here", boardRestoreMessage(0))
        assertEquals("Brought back 1 built-in preset", boardRestoreMessage(1))
        assertEquals("Brought back 3 built-in presets", boardRestoreMessage(3))
    }

    @Test fun theListStoreLoadsDeletesAndSaysWhatWasRestored() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePresets(listOf(preset(1)))
        val store = BoardPresetsStore(ObserveBoardPresets(fake), DeleteBoardPreset(fake), RestoreBuiltInBoardPresets(fake), backgroundScope)
        val messages = mutableListOf<BoardPresetsEffect>()
        backgroundScope.launch { store.effects.collect { messages += it } }
        store.onIntent(BoardPresetsIntent.Start)
        assertEquals(1, store.state.value.presets.size)

        store.onIntent(BoardPresetsIntent.AskDelete(preset(1)))
        assertEquals(preset(1), store.state.value.deleting)
        store.onIntent(BoardPresetsIntent.ConfirmDelete)
        assertNull(store.state.value.deleting)
        assertEquals(listOf("delete 1"), fake.calls)

        fake.restored = 2
        store.onIntent(BoardPresetsIntent.RestoreBuiltIn)
        assertEquals(listOf<BoardPresetsEffect>(BoardPresetsEffect.Message("Brought back 2 built-in presets")), messages)
    }

    @Test fun theEditorFillsFromThePresetThenSavesAndSaysSo() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePresets(listOf(preset(4).copy(rule = BoardRule(60, 60))))
        val store = BoardPresetEditorStore(4, LoadBoardPreset(fake), SaveBoardPreset(fake), backgroundScope)
        val effects = mutableListOf<BoardPresetEditorEffect>()
        backgroundScope.launch { store.effects.collect { effects += it } }
        assertFalse(store.state.value.loaded)
        store.onIntent(BoardPresetEditorIntent.Start)
        val state = store.state.value
        assertTrue(state.loaded)
        assertEquals("Preset 4", state.name)
        assertTrue(state.form.everyPart)
        assertTrue(state.canSave)

        store.onIntent(BoardPresetEditorIntent.SetName("Renamed"))
        // Coming back must not overwrite what was typed.
        store.onIntent(BoardPresetEditorIntent.Start)
        assertEquals("Renamed", store.state.value.name)
        store.onIntent(BoardPresetEditorIntent.Save)
        assertEquals(listOf("save 4 Renamed note BoardRule(generalAverage=60, partMinimum=60) [(A, 50), (B, 50)]"), fake.calls)
        assertEquals(listOf<BoardPresetEditorEffect>(BoardPresetEditorEffect.Saved), effects)
    }

    @Test fun aNewPresetCannotBeSavedUntilItHasAName() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakePresets(emptyList())
        val store = BoardPresetEditorStore(null, LoadBoardPreset(fake), SaveBoardPreset(fake), backgroundScope)
        assertFalse(store.state.value.canSave)
        store.onIntent(BoardPresetEditorIntent.Save)
        assertTrue(fake.calls.isEmpty())
        store.onIntent(BoardPresetEditorIntent.SetName("Mine"))
        assertTrue(store.state.value.canSave)
    }
}
