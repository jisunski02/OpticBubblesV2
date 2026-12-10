package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Rechecks screen: the queue of students' requests, answering one, and (for an admin) the two rules.

/** The box that asks for the note before a request is answered. */
data class RecheckDialog(val request: RecheckItem, val answer: RecheckAnswer, val note: String = "", val fixes: Map<Int, String> = emptyMap()) {
    /** "The score changed" needs at least one item set to its right answer; the other answers need a note the student will read. */
    val canConfirm: Boolean get() = when (answer) {
        RecheckAnswer.ScoreChanged -> fixes.isNotEmpty()
        else -> note.isNotBlank()
    }
}

data class RechecksState(
    val loading: Boolean = true,
    val queue: RecheckQueue? = null,
    val filter: RecheckStatus? = RecheckStatus.Open,
    val dialog: RecheckDialog? = null,
    val rules: RecheckRules? = null,
    val working: Boolean = false,
    val message: String? = null,
    val problem: String? = null,
) {
    val requests: List<RecheckItem> get() = queue?.requests.orEmpty().filter { filter == null || it.recheckStatus == filter }
}

sealed interface RechecksIntent {
    data object Start : RechecksIntent
    data class Filter(val status: RecheckStatus?) : RechecksIntent
    data class Ask(val request: RecheckItem, val answer: RecheckAnswer) : RechecksIntent
    data class ChangeNote(val note: String) : RechecksIntent

    /** The teacher chose [letter] as the right answer for [item]; choosing what was read takes the fix back. */
    data class Fix(val item: Int, val letter: String) : RechecksIntent
    data object Confirm : RechecksIntent
    data object Cancel : RechecksIntent
    data class ChangeRules(val rules: RecheckRules) : RechecksIntent
    data object DismissMessage : RechecksIntent
}

sealed interface RechecksResult {
    data class Loaded(val queue: RecheckQueue) : RechecksResult
    data class Filtered(val status: RecheckStatus?) : RechecksResult
    data class Asked(val dialog: RecheckDialog) : RechecksResult
    data class NoteChanged(val note: String) : RechecksResult
    data class Fixed(val item: Int, val letter: String) : RechecksResult
    data object Working : RechecksResult
    data class Answered(val message: String, val queue: RecheckQueue) : RechecksResult
    data class RulesSaved(val rules: RecheckRules) : RechecksResult
    data class Failed(val message: String) : RechecksResult
    data object Cancelled : RechecksResult
    data object MessageDismissed : RechecksResult
}

fun reduceRechecks(state: RechecksState, result: RechecksResult): RechecksState = when (result) {
    is RechecksResult.Loaded -> state.copy(loading = false, queue = result.queue, rules = state.rules ?: result.queue.settings, problem = null)
    is RechecksResult.Filtered -> state.copy(filter = result.status)
    is RechecksResult.Asked -> state.copy(dialog = result.dialog, problem = null, message = null)
    is RechecksResult.NoteChanged -> state.copy(dialog = state.dialog?.copy(note = result.note))
    is RechecksResult.Fixed -> state.copy(dialog = state.dialog?.let { dialog ->
        val read = dialog.request.items.firstOrNull { it.item == result.item }?.read
        dialog.copy(fixes = if (result.letter == read) dialog.fixes - result.item else dialog.fixes + (result.item to result.letter))
    })
    RechecksResult.Working -> state.copy(working = true, problem = null)
    is RechecksResult.Answered -> state.copy(working = false, dialog = null, queue = result.queue, message = result.message, problem = null)
    is RechecksResult.RulesSaved -> state.copy(working = false, rules = result.rules, message = "The recheck rules were saved.", problem = null)
    is RechecksResult.Failed -> state.copy(loading = false, working = false, problem = result.message)
    RechecksResult.Cancelled -> state.copy(dialog = null)
    RechecksResult.MessageDismissed -> state.copy(message = null, problem = null)
}

fun recheckAnsweredLine(answer: RecheckAnswer, student: String): String = when (answer) {
    RecheckAnswer.ScoreChanged -> "$student's sheet was corrected and the score changed."
    RecheckAnswer.NoChange -> "$student was told the score stays."
    RecheckAnswer.Decline -> "$student's request was declined."
}

class RechecksStore(
    private val loadRechecks: LoadRechecks,
    private val answerRecheck: AnswerRecheck,
    private val changeRules: ChangeRecheckRules,
    scope: CoroutineScope,
) : MviStore<RechecksState, RechecksIntent, RechecksResult, Nothing>(RechecksState(), scope) {

    override fun reduce(state: RechecksState, result: RechecksResult) = reduceRechecks(state, result)

    override fun onIntent(intent: RechecksIntent) {
        when (intent) {
            RechecksIntent.Start -> scope.launch { reload { RechecksResult.Loaded(it) } }
            is RechecksIntent.Filter -> dispatch(RechecksResult.Filtered(intent.status))
            is RechecksIntent.Ask -> dispatch(RechecksResult.Asked(RecheckDialog(intent.request, intent.answer)))
            is RechecksIntent.ChangeNote -> dispatch(RechecksResult.NoteChanged(intent.note))
            is RechecksIntent.Fix -> dispatch(RechecksResult.Fixed(intent.item, intent.letter))
            RechecksIntent.Confirm -> {
                val dialog = state.value.dialog ?: return
                if (!dialog.canConfirm || state.value.working) return
                dispatch(RechecksResult.Working)
                scope.launch {
                    when (val outcome = answerRecheck(dialog.request.id, dialog.answer, dialog.note.trim().ifEmpty { null }, dialog.fixes)) {
                        is SchoolOutcome.Success -> reload { RechecksResult.Answered(recheckAnsweredLine(dialog.answer, dialog.request.student.name), it) }
                        is SchoolOutcome.Failure -> dispatch(RechecksResult.Failed(outcome.message))
                    }
                }
            }
            RechecksIntent.Cancel -> dispatch(RechecksResult.Cancelled)
            is RechecksIntent.ChangeRules -> {
                dispatch(RechecksResult.Working)
                scope.launch {
                    when (val outcome = changeRules(intent.rules)) {
                        is SchoolOutcome.Success -> dispatch(RechecksResult.RulesSaved(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(RechecksResult.Failed(outcome.message))
                    }
                }
            }
            RechecksIntent.DismissMessage -> dispatch(RechecksResult.MessageDismissed)
        }
    }

    private suspend fun reload(toResult: (RecheckQueue) -> RechecksResult) {
        when (val outcome = loadRechecks()) {
            is SchoolOutcome.Success -> dispatch(toResult(outcome.value))
            is SchoolOutcome.Failure -> dispatch(RechecksResult.Failed(outcome.message))
        }
    }
}
