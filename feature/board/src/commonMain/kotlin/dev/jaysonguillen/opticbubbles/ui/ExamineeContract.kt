package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for one examinee's board result.

data class ExamineeState(
    /** Null until the examinee has loaded; the screen shows only its top bar until then. */
    val view: ExamineeView? = null,
    val editingNumber: Boolean = false,
    /** What-if: the rating tried for some parts, by part. Nothing is saved. */
    val tried: Map<Long, Float> = emptyMap(),
    /** The part whose slider is showing. */
    val pickedPart: Long? = null,
    val problem: String? = null,
)

sealed interface ExamineeIntent {
    data object Start : ExamineeIntent
    data object AskEditNumber : ExamineeIntent
    data object DismissEditNumber : ExamineeIntent
    data class SaveNumber(val number: String) : ExamineeIntent
    data class PickPart(val keyId: Long) : ExamineeIntent
    data class TryRating(val keyId: Long, val percent: Float) : ExamineeIntent
    data object ResetTried : ExamineeIntent
}

sealed interface ExamineeResult {
    data class Loaded(val view: ExamineeView) : ExamineeResult
    data class NumberEditing(val editing: Boolean) : ExamineeResult
    data class PartPicked(val keyId: Long) : ExamineeResult
    data class RatingTried(val keyId: Long, val percent: Float) : ExamineeResult
    data object TriedReset : ExamineeResult
    data class Failed(val message: String) : ExamineeResult
}

fun reduceExaminee(state: ExamineeState, result: ExamineeResult): ExamineeState = when (result) {
    is ExamineeResult.Loaded -> state.copy(view = result.view)
    is ExamineeResult.NumberEditing -> state.copy(editingNumber = result.editing)
    // Tapping the picked part again puts its slider away.
    is ExamineeResult.PartPicked -> state.copy(pickedPart = if (state.pickedPart == result.keyId) null else result.keyId)
    is ExamineeResult.RatingTried -> state.copy(tried = state.tried + (result.keyId to result.percent))
    ExamineeResult.TriedReset -> state.copy(tried = emptyMap(), pickedPart = null)
    is ExamineeResult.Failed -> state.copy(problem = result.message)
}

class ExamineeStore(
    private val subjectId: Long,
    private val studentId: Long,
    private val observeExaminee: ObserveExaminee,
    private val setNumber: SetExamineeNumber,
    scope: CoroutineScope,
) : MviStore<ExamineeState, ExamineeIntent, ExamineeResult, Nothing>(ExamineeState(), scope) {
    private var started = false

    override fun reduce(state: ExamineeState, result: ExamineeResult) = reduceExaminee(state, result)

    override fun onIntent(intent: ExamineeIntent) {
        when (intent) {
            ExamineeIntent.Start -> {
                if (started) return
                started = true
                scope.launch { observeExaminee(subjectId, studentId).collect { dispatch(ExamineeResult.Loaded(it)) } }
            }
            ExamineeIntent.AskEditNumber -> dispatch(ExamineeResult.NumberEditing(true))
            ExamineeIntent.DismissEditNumber -> dispatch(ExamineeResult.NumberEditing(false))
            is ExamineeIntent.SaveNumber -> {
                val student = state.value.view?.student ?: return
                dispatch(ExamineeResult.NumberEditing(false))
                scope.launch {
                    val outcome = setNumber(student.id, intent.number)
                    if (outcome is SchoolOutcome.Failure) dispatch(ExamineeResult.Failed(outcome.message))
                }
            }
            is ExamineeIntent.PickPart -> dispatch(ExamineeResult.PartPicked(intent.keyId))
            is ExamineeIntent.TryRating -> dispatch(ExamineeResult.RatingTried(intent.keyId, intent.percent))
            ExamineeIntent.ResetTried -> dispatch(ExamineeResult.TriedReset)
        }
    }
}
