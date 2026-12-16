package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Rechecks screen: the queue of students' requests, answering one, and (for an admin) the two rules.

/** The box that asks for the note before a request is answered. */
data class FacultyRecheckDialog(val request: RecheckItem, val answer: RecheckAnswer, val note: String = "", val fixes: Map<Int, String> = emptyMap()) {
    /** "The score changed" needs at least one item set to its right answer; the other answers need a note the student will read. */
    val canConfirm: Boolean get() = when (answer) {
        RecheckAnswer.ScoreChanged -> fixes.isNotEmpty()
        else -> note.isNotBlank()
    }
}

data class FacultyRecheckState(
    val loading: Boolean = true,
    val queue: RecheckQueue? = null,
    val filter: RecheckStatus? = RecheckStatus.Open,
    val dialog: FacultyRecheckDialog? = null,
    val rules: RecheckRules? = null,
    val working: Boolean = false,
    val message: String? = null,
    val problem: String? = null,
) {
    val requests: List<RecheckItem> get() = queue?.requests.orEmpty().filter { filter == null || it.recheckStatus == filter }
}

sealed interface FacultyRecheckIntent {
    data object Start : FacultyRecheckIntent
    data class Filter(val status: RecheckStatus?) : FacultyRecheckIntent
    data class Ask(val request: RecheckItem, val answer: RecheckAnswer) : FacultyRecheckIntent
    data class ChangeNote(val note: String) : FacultyRecheckIntent

    /** The teacher chose [letter] as the right answer for [item]; choosing what was read takes the fix back. */
    data class Fix(val item: Int, val letter: String) : FacultyRecheckIntent
    data object Confirm : FacultyRecheckIntent
    data object Cancel : FacultyRecheckIntent
    data class ChangeRules(val rules: RecheckRules) : FacultyRecheckIntent
    data object DismissMessage : FacultyRecheckIntent
}

sealed interface FacultyRecheckResult {
    data class Loaded(val queue: RecheckQueue) : FacultyRecheckResult
    data class Filtered(val status: RecheckStatus?) : FacultyRecheckResult
    data class Asked(val dialog: FacultyRecheckDialog) : FacultyRecheckResult
    data class NoteChanged(val note: String) : FacultyRecheckResult
    data class Fixed(val item: Int, val letter: String) : FacultyRecheckResult
    data object Working : FacultyRecheckResult
    data class Answered(val message: String, val queue: RecheckQueue) : FacultyRecheckResult
    data class RulesSaved(val rules: RecheckRules) : FacultyRecheckResult
    data class Failed(val message: String) : FacultyRecheckResult
    data object Cancelled : FacultyRecheckResult
    data object MessageDismissed : FacultyRecheckResult
}

fun reduceFacultyRecheck(state: FacultyRecheckState, result: FacultyRecheckResult): FacultyRecheckState = when (result) {
    is FacultyRecheckResult.Loaded -> state.copy(loading = false, queue = result.queue, rules = state.rules ?: result.queue.settings, problem = null)
    is FacultyRecheckResult.Filtered -> state.copy(filter = result.status)
    is FacultyRecheckResult.Asked -> state.copy(dialog = result.dialog, problem = null, message = null)
    is FacultyRecheckResult.NoteChanged -> state.copy(dialog = state.dialog?.copy(note = result.note))
    is FacultyRecheckResult.Fixed -> state.copy(dialog = state.dialog?.let { dialog ->
        val read = dialog.request.items.firstOrNull { it.item == result.item }?.read
        dialog.copy(fixes = if (result.letter == read) dialog.fixes - result.item else dialog.fixes + (result.item to result.letter))
    })
    FacultyRecheckResult.Working -> state.copy(working = true, problem = null)
    is FacultyRecheckResult.Answered -> state.copy(working = false, dialog = null, queue = result.queue, message = result.message, problem = null)
    is FacultyRecheckResult.RulesSaved -> state.copy(working = false, rules = result.rules, message = "The recheck rules were saved.", problem = null)
    is FacultyRecheckResult.Failed -> state.copy(loading = false, working = false, problem = result.message)
    FacultyRecheckResult.Cancelled -> state.copy(dialog = null)
    FacultyRecheckResult.MessageDismissed -> state.copy(message = null, problem = null)
}

fun recheckAnsweredLine(answer: RecheckAnswer, student: String): String = when (answer) {
    RecheckAnswer.ScoreChanged -> "$student's sheet was corrected and the score changed."
    RecheckAnswer.NoChange -> "$student was told the score stays."
    RecheckAnswer.Decline -> "$student's request was declined."
}

class FacultyRecheckStore(
    private val loadRechecks: LoadRechecks,
    private val answerRecheck: AnswerRecheck,
    private val changeRules: ChangeRecheckRules,
    scope: CoroutineScope,
) : MviStore<FacultyRecheckState, FacultyRecheckIntent, FacultyRecheckResult, Nothing>(FacultyRecheckState(), scope) {

    override fun reduce(state: FacultyRecheckState, result: FacultyRecheckResult) = reduceFacultyRecheck(state, result)

    override fun onIntent(intent: FacultyRecheckIntent) {
        when (intent) {
            FacultyRecheckIntent.Start -> scope.launch { reload { FacultyRecheckResult.Loaded(it) } }
            is FacultyRecheckIntent.Filter -> dispatch(FacultyRecheckResult.Filtered(intent.status))
            is FacultyRecheckIntent.Ask -> dispatch(FacultyRecheckResult.Asked(FacultyRecheckDialog(intent.request, intent.answer)))
            is FacultyRecheckIntent.ChangeNote -> dispatch(FacultyRecheckResult.NoteChanged(intent.note))
            is FacultyRecheckIntent.Fix -> dispatch(FacultyRecheckResult.Fixed(intent.item, intent.letter))
            FacultyRecheckIntent.Confirm -> {
                val dialog = state.value.dialog ?: return
                if (!dialog.canConfirm || state.value.working) return
                dispatch(FacultyRecheckResult.Working)
                scope.launch {
                    when (val outcome = answerRecheck(dialog.request.id, dialog.answer, dialog.note.trim().ifEmpty { null }, dialog.fixes)) {
                        is SchoolOutcome.Success -> reload { FacultyRecheckResult.Answered(recheckAnsweredLine(dialog.answer, dialog.request.student.name), it) }
                        is SchoolOutcome.Failure -> dispatch(FacultyRecheckResult.Failed(outcome.message))
                    }
                }
            }
            FacultyRecheckIntent.Cancel -> dispatch(FacultyRecheckResult.Cancelled)
            is FacultyRecheckIntent.ChangeRules -> {
                dispatch(FacultyRecheckResult.Working)
                scope.launch {
                    when (val outcome = changeRules(intent.rules)) {
                        is SchoolOutcome.Success -> dispatch(FacultyRecheckResult.RulesSaved(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(FacultyRecheckResult.Failed(outcome.message))
                    }
                }
            }
            FacultyRecheckIntent.DismissMessage -> dispatch(FacultyRecheckResult.MessageDismissed)
        }
    }

    private suspend fun reload(toResult: (RecheckQueue) -> FacultyRecheckResult) {
        when (val outcome = loadRechecks()) {
            is SchoolOutcome.Success -> dispatch(toResult(outcome.value))
            is SchoolOutcome.Failure -> dispatch(FacultyRecheckResult.Failed(outcome.message))
        }
    }
}
