package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SheetSettingsMviTest {
    private class FakeSheetSettings(var stored: SheetSettingsValues = SheetSettingsValues(SheetHeader(), 75), var failOnSave: Boolean = false) : SheetSettingsRepository {
        var reads = 0
        override suspend fun values(): SheetSettingsValues { reads++; return stored }
        override suspend fun save(values: SheetSettingsValues) { if (failOnSave) error("Disk full"); stored = values }
    }

    private fun store(fake: FakeSheetSettings, scope: kotlinx.coroutines.CoroutineScope) = SheetSettingsStore(LoadSheetSettings(fake), SaveSheetSettings(fake), scope)

    @Test
    fun theReducerLoadsEditsAndResets() {
        var state = reduceSheetSettings(SheetSettingsState(), SheetSettingsResult.Loaded(SheetSettingsValues(SheetHeader(), 60)))
        assertTrue(state.loaded)
        assertEquals(60, state.appMark)
        assertFalse(state.changed)
        state = reduceSheetSettings(state, SheetSettingsResult.HeaderChanged(state.header.copy(title = "Midterm")))
        assertTrue(state.changed)
        state = reduceSheetSettings(state, SheetSettingsResult.HeaderReset)
        assertFalse(state.changed)
        assertEquals(80, reduceSheetSettings(state, SheetSettingsResult.MarkChanged(80)).appMark)
    }

    @Test
    fun resetIsNotOfferedBeforeTheSettingsHaveLoaded() {
        assertFalse(SheetSettingsState(header = SheetHeader(title = "x")).changed)
    }

    @Test
    fun startLoadsOnceAndAQuietSecondStartKeepsTheEdits() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSheetSettings()
        val store = store(fake, backgroundScope)
        store.onIntent(SheetSettingsIntent.Start)
        assertEquals(75, store.state.value.appMark)
        store.onIntent(SheetSettingsIntent.ChangeMark(90))
        store.onIntent(SheetSettingsIntent.Start)
        assertEquals(90, store.state.value.appMark)
        assertEquals(1, fake.reads)
    }

    @Test
    fun saveWritesTheEditsAndAsksTheScreenToClose() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSheetSettings()
        val store = store(fake, backgroundScope)
        val effects = mutableListOf<SheetSettingsEffect>()
        backgroundScope.launch { store.effects.collect { effects += it } }
        store.onIntent(SheetSettingsIntent.Start)
        store.onIntent(SheetSettingsIntent.ChangeHeader(store.state.value.header.copy(title = "Quiz")))
        store.onIntent(SheetSettingsIntent.ChangeMark(60))
        store.onIntent(SheetSettingsIntent.Save)
        assertEquals("Quiz", fake.stored.header.title)
        assertEquals(60, fake.stored.passingMark)
        assertEquals(listOf<SheetSettingsEffect>(SheetSettingsEffect.Close), effects)
    }

    @Test
    fun saveDoesNothingBeforeLoadingAndAFailureStaysOnTheScreen() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSheetSettings(failOnSave = true)
        val store = store(fake, backgroundScope)
        store.onIntent(SheetSettingsIntent.Save)
        assertNull(store.state.value.problem)
        store.onIntent(SheetSettingsIntent.Start)
        store.onIntent(SheetSettingsIntent.Save)
        assertEquals("Disk full", store.state.value.problem)
    }
}
