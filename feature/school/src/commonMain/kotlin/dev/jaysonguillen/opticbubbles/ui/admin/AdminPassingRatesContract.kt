package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Passing rates screen.

/** The term whose rate is being chosen in the small dialog, and the rate shown there so far. */
data class AdminPassingRatesTermDraft(val termId: String, val mark: Int)

data class AdminPassingRatesState(
    val loading: Boolean = true,
    val data: AdminPassingRatesData? = null,
    /** Which change is on its way to the school ("default", a year id or a term id): everything waits until the answer comes. */
    val working: String? = null,
    val termDraft: AdminPassingRatesTermDraft? = null,
    val problem: String? = null,
)

sealed interface AdminPassingRatesIntent {
    data object Start : AdminPassingRatesIntent
    data class ChangeYear(val yearId: String, val mark: Int) : AdminPassingRatesIntent
    data class ChangeDefault(val mark: Int) : AdminPassingRatesIntent
    data class OpenTerm(val termId: String) : AdminPassingRatesIntent
    data class StepTermDraft(val mark: Int) : AdminPassingRatesIntent
    data object SaveTermDraft : AdminPassingRatesIntent
    data class FollowYear(val termId: String) : AdminPassingRatesIntent
    data object CloseTerm : AdminPassingRatesIntent
}

sealed interface AdminPassingRatesResult {
    data class Loaded(val data: AdminPassingRatesData) : AdminPassingRatesResult
    data class Working(val key: String) : AdminPassingRatesResult
    data class DraftOpened(val draft: AdminPassingRatesTermDraft) : AdminPassingRatesResult
    data class DraftStepped(val mark: Int) : AdminPassingRatesResult
    data object DraftClosed : AdminPassingRatesResult
    data class Failed(val message: String) : AdminPassingRatesResult
}

fun reduceAdminPassingRates(state: AdminPassingRatesState, result: AdminPassingRatesResult): AdminPassingRatesState = when (result) {
    is AdminPassingRatesResult.Loaded -> state.copy(loading = false, data = result.data, working = null, problem = null)
    is AdminPassingRatesResult.Working -> state.copy(working = result.key, problem = null)
    is AdminPassingRatesResult.DraftOpened -> state.copy(termDraft = result.draft)
    is AdminPassingRatesResult.DraftStepped -> state.copy(termDraft = state.termDraft?.copy(mark = adminPassingRateClamp(result.mark)))
    AdminPassingRatesResult.DraftClosed -> state.copy(termDraft = null)
    is AdminPassingRatesResult.Failed -> state.copy(loading = false, working = null, problem = result.message)
}

class AdminPassingRatesStore(
    private val loadRates: LoadPassingRates,
    private val changeYear: ChangeYearPassingRate,
    private val changeTerm: ChangeTermPassingRate,
    private val changeDefault: ChangeDefaultPassingRate,
    scope: CoroutineScope,
) : MviStore<AdminPassingRatesState, AdminPassingRatesIntent, AdminPassingRatesResult, Nothing>(AdminPassingRatesState(), scope) {

    override fun reduce(state: AdminPassingRatesState, result: AdminPassingRatesResult) = reduceAdminPassingRates(state, result)

    override fun onIntent(intent: AdminPassingRatesIntent) {
        when (intent) {
            AdminPassingRatesIntent.Start -> scope.launch { reload() }
            is AdminPassingRatesIntent.ChangeYear -> change(intent.yearId) { changeYear(intent.yearId, intent.mark) }
            is AdminPassingRatesIntent.ChangeDefault -> change("default") { changeDefault(intent.mark) }
            is AdminPassingRatesIntent.OpenTerm -> openTerm(intent.termId)
            is AdminPassingRatesIntent.StepTermDraft -> dispatch(AdminPassingRatesResult.DraftStepped(intent.mark))
            AdminPassingRatesIntent.SaveTermDraft -> state.value.termDraft?.let { draft ->
                dispatch(AdminPassingRatesResult.DraftClosed)
                change(draft.termId) { changeTerm(draft.termId, draft.mark) }
            }
            is AdminPassingRatesIntent.FollowYear -> {
                dispatch(AdminPassingRatesResult.DraftClosed)
                change(intent.termId) { changeTerm(intent.termId, null) }
            }
            AdminPassingRatesIntent.CloseTerm -> dispatch(AdminPassingRatesResult.DraftClosed)
        }
    }

    /** A locked term is never opened: the school would refuse it, and the screen already shows it as frozen. */
    private fun openTerm(termId: String) {
        val years = state.value.data?.years ?: return
        val term = years.flatMap { it.terms }.firstOrNull { it.id == termId } ?: return
        val year = years.first { candidate -> candidate.terms.any { it.id == termId } }
        if (term.locked || year.locked) return
        dispatch(AdminPassingRatesResult.DraftOpened(AdminPassingRatesTermDraft(termId, term.passingMark ?: term.effective)))
    }

    /** Sends one change, then reads everything again so the screen shows what the school now says (a refused change just comes back as it was). */
    private fun change(key: String, send: suspend () -> SchoolOutcome<Unit>) {
        if (state.value.working != null) return
        dispatch(AdminPassingRatesResult.Working(key))
        scope.launch {
            when (val outcome = send()) {
                is SchoolOutcome.Success -> reload()
                is SchoolOutcome.Failure -> { dispatch(AdminPassingRatesResult.Failed(outcome.message)); reload(keepProblem = true) }
            }
        }
    }

    private suspend fun reload(keepProblem: Boolean = false) {
        val problem = state.value.problem
        when (val outcome = loadRates()) {
            is SchoolOutcome.Success -> {
                dispatch(AdminPassingRatesResult.Loaded(outcome.value))
                if (keepProblem && problem != null) dispatch(AdminPassingRatesResult.Failed(problem))
            }
            is SchoolOutcome.Failure -> dispatch(AdminPassingRatesResult.Failed(outcome.message))
        }
    }
}
