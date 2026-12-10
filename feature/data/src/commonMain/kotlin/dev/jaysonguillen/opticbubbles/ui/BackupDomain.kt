package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CancellationException

// Domain of the Backup & restore screen: what a person can do with a backup, in plain terms, and the use cases for it.

/** What the screen shows about the backups on this device. */
data class BackupSnapshot(val available: Boolean, val lastBackupAt: Long?, val canUndoRestore: Boolean)

/** The backups this device can make and restore. Implemented over the platform's [DataTransfer] in [TransferBackupRepository]. */
interface BackupRepository {
    fun snapshot(): BackupSnapshot
    fun backUp()
    fun chooseFileAndRestore()
    fun undoLastRestore()
}

class TransferBackupRepository(private val transfer: DataTransfer) : BackupRepository {
    override fun snapshot() = BackupSnapshot(transfer.available, transfer.lastBackupAt(), transfer.canUndoRestore())
    override fun backUp() = transfer.backup()
    override fun chooseFileAndRestore() = transfer.restore()
    override fun undoLastRestore() = transfer.undoRestore()
}

/** Runs a platform call and turns a failure into a line for the person, so nothing throws for an expected outcome. Cancellation still propagates. */
internal inline fun <Value> backupOutcomeOf(call: () -> Value): SchoolOutcome<Value> = try {
    SchoolOutcome.Success(call())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    SchoolOutcome.Failure(failure.message ?: "Something went wrong. Try again.")
}

/** Reads what the screen shows about backups. */
class LoadBackupSnapshot(private val repository: BackupRepository) {
    operator fun invoke(): SchoolOutcome<BackupSnapshot> = backupOutcomeOf { repository.snapshot() }
}

/** Makes a backup and says when the last one was made (the platform shares the file itself). */
class BackUpEverything(private val repository: BackupRepository) {
    operator fun invoke(): SchoolOutcome<BackupSnapshot> = backupOutcomeOf { repository.backUp(); repository.snapshot() }
}

/** Lets the person pick a backup file and replaces everything with it. */
class RestoreFromBackup(private val repository: BackupRepository) {
    operator fun invoke(): SchoolOutcome<Unit> = backupOutcomeOf { repository.chooseFileAndRestore() }
}

/** Puts back the data from just before the last restore. */
class UndoLastRestore(private val repository: BackupRepository) {
    operator fun invoke(): SchoolOutcome<Unit> = backupOutcomeOf { repository.undoLastRestore() }
}
