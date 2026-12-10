package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the subjects list.

sealed interface SubjectsDialog {
    data object Adding : SubjectsDialog
    data class Renaming(val subject: SubjectSummary) : SubjectsDialog
    data class Deleting(val subject: SubjectSummary) : SubjectsDialog
}

data class SubjectsState(
    /** Null until the subjects have been read. */
    val overview: SubjectsOverview? = null,
    val reminderDismissed: Boolean = false,
    val dialog: SubjectsDialog? = null,
    /** A line to show once in the snackbar, set when a write was refused. */
    val notice: String? = null,
) {
    val subjects: List<SubjectSummary>? get() = overview?.subjects
}

sealed interface SubjectsIntent {
    data object Start : SubjectsIntent
    data object AskAdd : SubjectsIntent
    data class AskRename(val subject: SubjectSummary) : SubjectsIntent
    data class AskDelete(val subject: SubjectSummary) : SubjectsIntent
    data object Dismiss : SubjectsIntent
    data object DismissReminder : SubjectsIntent
    data class Add(val name: String) : SubjectsIntent
    data class Rename(val subject: SubjectSummary, val name: String) : SubjectsIntent
    data class Delete(val subject: SubjectSummary) : SubjectsIntent
    data object NoticeShown : SubjectsIntent
}

sealed interface SubjectsResult {
    data class Loaded(val overview: SubjectsOverview) : SubjectsResult
    data class Asked(val dialog: SubjectsDialog) : SubjectsResult
    data object Dismissed : SubjectsResult
    data object ReminderDismissed : SubjectsResult
    data class Failed(val message: String) : SubjectsResult
    data object NoticeCleared : SubjectsResult
}

fun reduceSubjects(state: SubjectsState, result: SubjectsResult): SubjectsState = when (result) {
    is SubjectsResult.Loaded -> state.copy(overview = result.overview)
    is SubjectsResult.Asked -> state.copy(dialog = result.dialog)
    SubjectsResult.Dismissed -> state.copy(dialog = null)
    SubjectsResult.ReminderDismissed -> state.copy(reminderDismissed = true)
    is SubjectsResult.Failed -> state.copy(notice = result.message)
    SubjectsResult.NoticeCleared -> state.copy(notice = null)
}

class SubjectsStore(
    private val observeOverview: ObserveSubjectsOverview,
    private val addSubject: AddSubject,
    private val renameSubject: RenameSubject,
    private val deleteSubject: DeleteSubject,
    scope: CoroutineScope,
) : MviStore<SubjectsState, SubjectsIntent, SubjectsResult, Nothing>(SubjectsState(), scope) {
    private var observing: Job? = null

    override fun reduce(state: SubjectsState, result: SubjectsResult) = reduceSubjects(state, result)

    override fun onIntent(intent: SubjectsIntent) {
        when (intent) {
            // Shown again after another screen was on top: the list is already being watched, so nothing is blanked or reloaded.
            SubjectsIntent.Start -> if (observing == null) observing = scope.launch { observeOverview().collect { overview -> dispatch(SubjectsResult.Loaded(overview)) } }
            SubjectsIntent.AskAdd -> dispatch(SubjectsResult.Asked(SubjectsDialog.Adding))
            is SubjectsIntent.AskRename -> dispatch(SubjectsResult.Asked(SubjectsDialog.Renaming(intent.subject)))
            is SubjectsIntent.AskDelete -> dispatch(SubjectsResult.Asked(SubjectsDialog.Deleting(intent.subject)))
            SubjectsIntent.Dismiss -> dispatch(SubjectsResult.Dismissed)
            SubjectsIntent.DismissReminder -> dispatch(SubjectsResult.ReminderDismissed)
            is SubjectsIntent.Add -> { dispatch(SubjectsResult.Dismissed); scope.launch { report(addSubject(intent.name)) } }
            is SubjectsIntent.Rename -> { dispatch(SubjectsResult.Dismissed); scope.launch { report(renameSubject(intent.subject, intent.name)) } }
            is SubjectsIntent.Delete -> { dispatch(SubjectsResult.Dismissed); scope.launch { report(deleteSubject(intent.subject.id)) } }
            SubjectsIntent.NoticeShown -> dispatch(SubjectsResult.NoticeCleared)
        }
    }

    private fun report(outcome: SchoolOutcome<Unit>) {
        if (outcome is SchoolOutcome.Failure) dispatch(SubjectsResult.Failed(outcome.message))
    }
}
