package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Release center: one State, the Intents a person gives, the Results the use cases lead to, the pure reducer and the Store.

/** The history dialog: which exam, and what the server said (the events, or why it could not be read). */
data class ReleaseHistoryView(val item: ExamInClass, val title: String, val events: List<ReleaseEvent>? = null, val problem: String? = null)

data class ReleaseState(
    val loading: Boolean = true,
    val overview: ReleaseOverview? = null,
    val filter: ReleaseFilter = ReleaseFilter.All,
    val subjectId: String? = null,
    /** An action is on its way to the school: its buttons wait. */
    val working: Boolean = false,
    val message: String? = null,
    /** What a switch refused, in the superadmin's words. */
    val refused: String? = null,
    val problem: String? = null,
    val held: HeldRelease? = null,
    val scheduling: ExamPick? = null,
    val withdrawing: ExamPick? = null,
    val history: ReleaseHistoryView? = null,
) {
    /** The classes under the chosen filter and subject. */
    val blocks: List<ReleaseClassBlock> get() = overview?.filtered(filter, subjectId).orEmpty()
}

sealed interface ReleaseIntent {
    data object Start : ReleaseIntent
    data class PickFilter(val filter: ReleaseFilter) : ReleaseIntent
    data class PickSubject(val subjectId: String?) : ReleaseIntent
    /** Release these exams right now. */
    data class Release(val items: List<ExamInClass>) : ReleaseIntent
    /** Open the box that asks when. */
    data class AskSchedule(val items: List<ExamInClass>, val title: String) : ReleaseIntent
    /** The time was chosen in that box. */
    data class ScheduleAt(val iso: String) : ReleaseIntent
    /** Open the box that asks for a reason. */
    data class AskWithdraw(val items: List<ExamInClass>, val title: String) : ReleaseIntent
    data class TakeBack(val note: String?) : ReleaseIntent
    /** Release (or schedule) what the school held back, over its warnings. */
    data object ConfirmHeld : ReleaseIntent
    data object CancelHeld : ReleaseIntent
    data object CancelDialog : ReleaseIntent
    data class ToggleOption(val exam: ReleaseExam, val classId: String, val option: PageOption) : ReleaseIntent
    data class ShowHistory(val item: ExamInClass, val title: String) : ReleaseIntent
    data object CloseHistory : ReleaseIntent
}

sealed interface ReleaseUpdate {
    data class Loaded(val overview: ReleaseOverview) : ReleaseUpdate
    data class Failed(val message: String) : ReleaseUpdate
    data class Filtered(val filter: ReleaseFilter) : ReleaseUpdate
    data class SubjectPicked(val subjectId: String?) : ReleaseUpdate
    data class SchedulingAsked(val pick: ExamPick) : ReleaseUpdate
    data class WithdrawAsked(val pick: ExamPick) : ReleaseUpdate
    data object DialogCancelled : ReleaseUpdate
    data object Working : ReleaseUpdate
    /** An action was answered by the school: what it did, and what it held back. */
    data class Acted(val result: ReleaseResult, val releaseAt: String?) : ReleaseUpdate
    data object HeldCancelled : ReleaseUpdate
    data object OptionSaved : ReleaseUpdate
    data class HistoryOpened(val view: ReleaseHistoryView) : ReleaseUpdate
    data class HistoryLoaded(val events: List<ReleaseEvent>) : ReleaseUpdate
    data class HistoryFailed(val message: String) : ReleaseUpdate
    data object HistoryClosed : ReleaseUpdate
}

fun reduceRelease(state: ReleaseState, result: ReleaseUpdate): ReleaseState = when (result) {
    is ReleaseUpdate.Loaded -> state.copy(loading = false, overview = result.overview, problem = null)
    is ReleaseUpdate.Failed -> state.copy(loading = false, working = false, problem = result.message)
    is ReleaseUpdate.Filtered -> state.copy(filter = result.filter)
    is ReleaseUpdate.SubjectPicked -> state.copy(subjectId = result.subjectId)
    is ReleaseUpdate.SchedulingAsked -> state.copy(scheduling = result.pick)
    is ReleaseUpdate.WithdrawAsked -> state.copy(withdrawing = result.pick)
    ReleaseUpdate.DialogCancelled -> state.copy(scheduling = null, withdrawing = null)
    ReleaseUpdate.Working -> state.copy(working = true, message = null, refused = null, scheduling = null, withdrawing = null)
    is ReleaseUpdate.Acted -> state.copy(
        working = false, problem = null, message = result.result.summaryLine(), refused = result.result.notAllowedLine(), held = result.result.heldFor(result.releaseAt),
    )
    ReleaseUpdate.HeldCancelled -> state.copy(held = null, message = null)
    ReleaseUpdate.OptionSaved -> state.copy(working = false, problem = null)
    is ReleaseUpdate.HistoryOpened -> state.copy(history = result.view)
    is ReleaseUpdate.HistoryLoaded -> state.copy(history = state.history?.copy(events = result.events, problem = null))
    is ReleaseUpdate.HistoryFailed -> state.copy(history = state.history?.copy(problem = result.message))
    ReleaseUpdate.HistoryClosed -> state.copy(history = null)
}

class ReleaseStore(
    private val loadOverview: LoadReleaseOverview,
    private val releaseExams: ReleaseExams,
    private val withdrawRelease: WithdrawRelease,
    private val loadHistory: LoadReleaseHistory,
    private val chooseOptions: ChooseExamOptions,
    scope: CoroutineScope,
) : MviStore<ReleaseState, ReleaseIntent, ReleaseUpdate, Nothing>(ReleaseState(), scope) {

    override fun reduce(state: ReleaseState, result: ReleaseUpdate) = reduceRelease(state, result)

    override fun onIntent(intent: ReleaseIntent) {
        when (intent) {
            ReleaseIntent.Start -> scope.launch { reload() }
            is ReleaseIntent.PickFilter -> dispatch(ReleaseUpdate.Filtered(intent.filter))
            is ReleaseIntent.PickSubject -> dispatch(ReleaseUpdate.SubjectPicked(intent.subjectId))
            is ReleaseIntent.Release -> release(intent.items, releaseAt = null, confirm = false)
            is ReleaseIntent.AskSchedule -> dispatch(ReleaseUpdate.SchedulingAsked(ExamPick(intent.items, intent.title)))
            is ReleaseIntent.ScheduleAt -> {
                val pick = state.value.scheduling ?: return
                release(pick.items, releaseAt = intent.iso, confirm = false)
            }
            is ReleaseIntent.AskWithdraw -> dispatch(ReleaseUpdate.WithdrawAsked(ExamPick(intent.items, intent.title)))
            is ReleaseIntent.TakeBack -> {
                val pick = state.value.withdrawing ?: return
                dispatch(ReleaseUpdate.Working)
                scope.launch { answer(withdrawRelease(pick.items, intent.note), releaseAt = null) }
            }
            ReleaseIntent.ConfirmHeld -> {
                val held = state.value.held ?: return
                dispatch(ReleaseUpdate.HeldCancelled)
                release(held.items, held.releaseAt, confirm = true)
            }
            ReleaseIntent.CancelHeld -> dispatch(ReleaseUpdate.HeldCancelled)
            ReleaseIntent.CancelDialog -> dispatch(ReleaseUpdate.DialogCancelled)
            is ReleaseIntent.ToggleOption -> {
                dispatch(ReleaseUpdate.Working)
                scope.launch {
                    when (val outcome = chooseOptions(intent.exam, intent.classId, intent.option)) {
                        is SchoolOutcome.Success -> { dispatch(ReleaseUpdate.OptionSaved); reload() }
                        is SchoolOutcome.Failure -> dispatch(ReleaseUpdate.Failed(outcome.message))
                    }
                }
            }
            is ReleaseIntent.ShowHistory -> {
                dispatch(ReleaseUpdate.HistoryOpened(ReleaseHistoryView(intent.item, intent.title)))
                scope.launch {
                    when (val outcome = loadHistory(intent.item)) {
                        is SchoolOutcome.Success -> dispatch(ReleaseUpdate.HistoryLoaded(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(ReleaseUpdate.HistoryFailed(outcome.message))
                    }
                }
            }
            ReleaseIntent.CloseHistory -> dispatch(ReleaseUpdate.HistoryClosed)
        }
    }

    private fun release(items: List<ExamInClass>, releaseAt: String?, confirm: Boolean) {
        dispatch(ReleaseUpdate.Working)
        scope.launch { answer(releaseExams(items, releaseAt, confirm), releaseAt) }
    }

    /** Says what the school answered, then reads the overview again, because the states of the exams changed. */
    private suspend fun answer(outcome: SchoolOutcome<ReleaseResult>, releaseAt: String?) {
        when (outcome) {
            is SchoolOutcome.Success -> { dispatch(ReleaseUpdate.Acted(outcome.value, releaseAt)); reload() }
            is SchoolOutcome.Failure -> dispatch(ReleaseUpdate.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadOverview()) {
            is SchoolOutcome.Success -> dispatch(ReleaseUpdate.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(ReleaseUpdate.Failed(outcome.message))
        }
    }
}
