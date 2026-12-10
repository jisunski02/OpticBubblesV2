package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardSummary
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the Board exams list.

data class BoardExamsState(
    /** Null until the list has loaded, so "no board exams yet" isn't shown while it is still coming. */
    val exams: List<SubjectSummary>? = null,
    val summaries: Map<Long, BoardSummary> = emptyMap(),
    val renaming: SubjectSummary? = null,
    val deleting: SubjectSummary? = null,
    /** What the last write that failed said; kept for the store, the screen has nowhere to show it. */
    val problem: String? = null,
)

sealed interface BoardExamsIntent {
    data object Start : BoardExamsIntent
    data class AskRename(val exam: SubjectSummary) : BoardExamsIntent
    data class AskDelete(val exam: SubjectSummary) : BoardExamsIntent
    data object Dismiss : BoardExamsIntent
    data class ConfirmRename(val name: String) : BoardExamsIntent
    data object ConfirmDelete : BoardExamsIntent
}

sealed interface BoardExamsResult {
    data class ExamsLoaded(val exams: List<SubjectSummary>) : BoardExamsResult
    data class SummaryLoaded(val subjectId: Long, val summary: BoardSummary) : BoardExamsResult
    data class RenameAsked(val exam: SubjectSummary) : BoardExamsResult
    data class DeleteAsked(val exam: SubjectSummary) : BoardExamsResult
    data object Dismissed : BoardExamsResult
    data class Failed(val message: String) : BoardExamsResult
}

fun reduceBoardExams(state: BoardExamsState, result: BoardExamsResult): BoardExamsState = when (result) {
    is BoardExamsResult.ExamsLoaded -> {
        val ids = result.exams.map { it.id }.toSet()
        state.copy(exams = result.exams, summaries = state.summaries.filterKeys { it in ids })
    }
    is BoardExamsResult.SummaryLoaded -> state.copy(summaries = state.summaries + (result.subjectId to result.summary))
    is BoardExamsResult.RenameAsked -> state.copy(renaming = result.exam)
    is BoardExamsResult.DeleteAsked -> state.copy(deleting = result.exam)
    BoardExamsResult.Dismissed -> state.copy(renaming = null, deleting = null)
    is BoardExamsResult.Failed -> state.copy(problem = result.message)
}

class BoardExamsStore(
    private val observeExams: ObserveBoardExams,
    private val observeSummary: ObserveBoardExamSummary,
    private val renameExam: RenameBoardExam,
    private val deleteExam: DeleteBoardExam,
    scope: CoroutineScope,
) : MviStore<BoardExamsState, BoardExamsIntent, BoardExamsResult, Nothing>(BoardExamsState(), scope) {
    private var started = false
    private val summaryJobs = mutableMapOf<Long, Job>()

    override fun reduce(state: BoardExamsState, result: BoardExamsResult) = reduceBoardExams(state, result)

    override fun onIntent(intent: BoardExamsIntent) {
        when (intent) {
            // The screen sends Start every time it is shown; the flows keep running with the store, so a second Start has nothing to do.
            BoardExamsIntent.Start -> start()
            is BoardExamsIntent.AskRename -> dispatch(BoardExamsResult.RenameAsked(intent.exam))
            is BoardExamsIntent.AskDelete -> dispatch(BoardExamsResult.DeleteAsked(intent.exam))
            BoardExamsIntent.Dismiss -> dispatch(BoardExamsResult.Dismissed)
            is BoardExamsIntent.ConfirmRename -> {
                val exam = state.value.renaming ?: return
                dispatch(BoardExamsResult.Dismissed)
                scope.launch { report(renameExam(exam, intent.name)) }
            }
            BoardExamsIntent.ConfirmDelete -> {
                val exam = state.value.deleting ?: return
                dispatch(BoardExamsResult.Dismissed)
                scope.launch { report(deleteExam(exam.id)) }
            }
        }
    }

    private fun start() {
        if (started) return
        started = true
        scope.launch {
            observeExams().collect { exams ->
                dispatch(BoardExamsResult.ExamsLoaded(exams))
                val ids = exams.map { it.id }.toSet()
                summaryJobs.keys.filter { it !in ids }.forEach { summaryJobs.remove(it)?.cancel() }
                for (subjectId in ids) {
                    if (subjectId in summaryJobs) continue
                    summaryJobs[subjectId] = scope.launch { observeSummary(subjectId).collect { dispatch(BoardExamsResult.SummaryLoaded(subjectId, it)) } }
                }
            }
        }
    }

    private fun report(outcome: SchoolOutcome<Unit>) {
        if (outcome is SchoolOutcome.Failure) dispatch(BoardExamsResult.Failed(outcome.message))
    }
}
