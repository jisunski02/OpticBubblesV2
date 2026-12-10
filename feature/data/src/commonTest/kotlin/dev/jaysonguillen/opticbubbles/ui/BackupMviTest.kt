package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Backup & restore screen: the reducer, and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupMviTest {
    private class FakeBackupRepository : BackupRepository {
        val calls = mutableListOf<String>()
        var lastBackupAt: Long? = null
        var canUndo = false
        var failBackup = false
        override fun snapshot() = BackupSnapshot(true, lastBackupAt, canUndo)
        override fun backUp() {
            calls += "backup"
            if (failBackup) error("No space left")
            lastBackupAt = 1_000L
        }
        override fun chooseFileAndRestore() { calls += "restore"; canUndo = true }
        override fun undoLastRestore() { calls += "undo"; canUndo = false }
    }

    private fun storeOver(fake: FakeBackupRepository, scope: kotlinx.coroutines.CoroutineScope) =
        BackupStore(fake.snapshot(), LoadBackupSnapshot(fake), BackUpEverything(fake), RestoreFromBackup(fake), UndoLastRestore(fake), scope)

    @Test
    fun theReducerOpensAndClosesTheConfirmations() {
        var state = reduceBackup(BackupState(available = true), BackupResult.AskedRestore)
        assertTrue(state.confirmingRestore)
        state = reduceBackup(state, BackupResult.AskedUndo)
        assertTrue(state.confirmingUndo)
        state = reduceBackup(state, BackupResult.Dismissed)
        assertFalse(state.confirmingRestore || state.confirmingUndo)
        state = reduceBackup(state, BackupResult.Refreshed(BackupSnapshot(true, 5L, true)))
        assertEquals(5L, state.lastBackupAt)
        assertTrue(state.canUndoRestore)
        assertEquals("boom", reduceBackup(state, BackupResult.Failed("boom")).problem)
    }

    @Test
    fun backingUpUpdatesTheLastBackupTime() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBackupRepository()
        val store = storeOver(fake, backgroundScope)
        assertNull(store.state.value.lastBackupAt)
        store.onIntent(BackupIntent.BackUp)
        assertEquals(1_000L, store.state.value.lastBackupAt)
        assertEquals(listOf("backup"), fake.calls)
    }

    @Test
    fun restoreAndUndoNeedConfirmingFirst() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBackupRepository()
        val store = storeOver(fake, backgroundScope)
        store.onIntent(BackupIntent.AskRestore)
        assertTrue(store.state.value.confirmingRestore)
        assertEquals(emptyList(), fake.calls)
        store.onIntent(BackupIntent.Dismiss)
        assertEquals(emptyList(), fake.calls)

        store.onIntent(BackupIntent.AskRestore)
        store.onIntent(BackupIntent.ConfirmRestore)
        assertFalse(store.state.value.confirmingRestore)
        assertEquals(listOf("restore"), fake.calls)

        store.onIntent(BackupIntent.Start)
        assertTrue(store.state.value.canUndoRestore)
        store.onIntent(BackupIntent.AskUndo)
        store.onIntent(BackupIntent.ConfirmUndo)
        assertEquals(listOf("restore", "undo"), fake.calls)
    }

    @Test
    fun aFailingBackupShowsTheReasonInsteadOfCrashing() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBackupRepository().apply { failBackup = true }
        val store = storeOver(fake, backgroundScope)
        store.onIntent(BackupIntent.BackUp)
        assertEquals("No space left", store.state.value.problem)
    }
}
