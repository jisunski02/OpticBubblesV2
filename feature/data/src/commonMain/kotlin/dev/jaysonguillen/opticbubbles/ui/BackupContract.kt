package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope

// MVI for the Backup & restore screen.

data class BackupState(
    val available: Boolean,
    val lastBackupAt: Long? = null,
    val canUndoRestore: Boolean = false,
    val confirmingRestore: Boolean = false,
    val confirmingUndo: Boolean = false,
    /** Only set if the platform fails; the old screen had no place for it, so it shows as one error line. */
    val problem: String? = null,
)

sealed interface BackupIntent {
    data object Start : BackupIntent
    data object BackUp : BackupIntent
    data object AskRestore : BackupIntent
    data object AskUndo : BackupIntent
    data object Dismiss : BackupIntent
    data object ConfirmRestore : BackupIntent
    data object ConfirmUndo : BackupIntent
}

sealed interface BackupResult {
    data class Refreshed(val snapshot: BackupSnapshot) : BackupResult
    data object AskedRestore : BackupResult
    data object AskedUndo : BackupResult
    data object Dismissed : BackupResult
    data class Failed(val message: String) : BackupResult
}

fun reduceBackup(state: BackupState, result: BackupResult): BackupState = when (result) {
    is BackupResult.Refreshed -> state.copy(
        available = result.snapshot.available, lastBackupAt = result.snapshot.lastBackupAt, canUndoRestore = result.snapshot.canUndoRestore, problem = null,
    )
    BackupResult.AskedRestore -> state.copy(confirmingRestore = true)
    BackupResult.AskedUndo -> state.copy(confirmingUndo = true)
    BackupResult.Dismissed -> state.copy(confirmingRestore = false, confirmingUndo = false)
    is BackupResult.Failed -> state.copy(confirmingRestore = false, confirmingUndo = false, problem = result.message)
}

class BackupStore(
    initial: BackupSnapshot,
    private val loadSnapshot: LoadBackupSnapshot,
    private val backUpEverything: BackUpEverything,
    private val restoreFromBackup: RestoreFromBackup,
    private val undoLastRestore: UndoLastRestore,
    scope: CoroutineScope,
) : MviStore<BackupState, BackupIntent, BackupResult, Nothing>(
    BackupState(initial.available, initial.lastBackupAt, initial.canUndoRestore), scope,
) {
    override fun reduce(state: BackupState, result: BackupResult) = reduceBackup(state, result)

    override fun onIntent(intent: BackupIntent) {
        when (intent) {
            BackupIntent.Start -> refresh(loadSnapshot())
            BackupIntent.BackUp -> refresh(backUpEverything())
            BackupIntent.AskRestore -> dispatch(BackupResult.AskedRestore)
            BackupIntent.AskUndo -> dispatch(BackupResult.AskedUndo)
            BackupIntent.Dismiss -> dispatch(BackupResult.Dismissed)
            BackupIntent.ConfirmRestore -> { dispatch(BackupResult.Dismissed); finish(restoreFromBackup()) }
            BackupIntent.ConfirmUndo -> { dispatch(BackupResult.Dismissed); finish(undoLastRestore()) }
        }
    }

    private fun refresh(outcome: SchoolOutcome<BackupSnapshot>) = when (outcome) {
        is SchoolOutcome.Success -> dispatch(BackupResult.Refreshed(outcome.value))
        is SchoolOutcome.Failure -> dispatch(BackupResult.Failed(outcome.message))
    }

    private fun finish(outcome: SchoolOutcome<Unit>) {
        if (outcome is SchoolOutcome.Failure) dispatch(BackupResult.Failed(outcome.message))
    }
}
