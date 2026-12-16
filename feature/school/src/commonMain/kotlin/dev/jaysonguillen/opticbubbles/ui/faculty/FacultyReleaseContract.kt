package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Release center: one State, the Intents a person gives, the Results the use cases lead to, the pure reducer and the Store.

/** The history dialog: which exam, and what the server said (the events, or why it could not be read). */
data class FacultyReleaseHistoryView(val item: ExamInClass, val title: String, val events: List<ReleaseEvent>? = null, val problem: String? = null)

data class FacultyReleaseState(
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
    val history: FacultyReleaseHistoryView? = null,
) {
    /** The classes under the chosen filter and subject. */
    val blocks: List<ReleaseClassBlock> get() = overview?.filtered(filter, subjectId).orEmpty()
}

sealed interface FacultyReleaseIntent {
    data object Start : FacultyReleaseIntent
    data class PickFilter(val filter: ReleaseFilter) : FacultyReleaseIntent
    data class PickSubject(val subjectId: String?) : FacultyReleaseIntent
    /** Release these exams right now. */
    data class Release(val items: List<ExamInClass>) : FacultyReleaseIntent
    /** Open the box that asks when. */
    data class AskSchedule(val items: List<ExamInClass>, val title: String) : FacultyReleaseIntent
    /** The time was chosen in that box. */
    data class ScheduleAt(val iso: String) : FacultyReleaseIntent
    /** Open the box that asks for a reason. */
    data class AskWithdraw(val items: List<ExamInClass>, val title: String) : FacultyReleaseIntent
    data class TakeBack(val note: String?) : FacultyReleaseIntent
    /** Release (or schedule) what the school held back, over its warnings. */
    data object ConfirmHeld : FacultyReleaseIntent
    data object CancelHeld : FacultyReleaseIntent
    data object CancelDialog : FacultyReleaseIntent
    data class ToggleOption(val exam: ReleaseExam, val classId: String, val option: PageOption) : FacultyReleaseIntent
    data class ShowHistory(val item: ExamInClass, val title: String) : FacultyReleaseIntent
    data object CloseHistory : FacultyReleaseIntent
}

sealed interface FacultyReleaseUpdate {
    data class Loaded(val overview: ReleaseOverview) : FacultyReleaseUpdate
    data class Failed(val message: String) : FacultyReleaseUpdate
    data class Filtered(val filter: ReleaseFilter) : FacultyReleaseUpdate
    data class SubjectPicked(val subjectId: String?) : FacultyReleaseUpdate
    data class SchedulingAsked(val pick: ExamPick) : FacultyReleaseUpdate
    data class WithdrawAsked(val pick: ExamPick) : FacultyReleaseUpdate
    data object DialogCancelled : FacultyReleaseUpdate
    data object Working : FacultyReleaseUpdate
    /** An action was answered by the school: what it did, and what it held back. */
    data class Acted(val result: ReleaseResult, val releaseAt: String?) : FacultyReleaseUpdate
    data object HeldCancelled : FacultyReleaseUpdate
    data object OptionSaved : FacultyReleaseUpdate
    data class HistoryOpened(val view: FacultyReleaseHistoryView) : FacultyReleaseUpdate
    data class HistoryLoaded(val events: List<ReleaseEvent>) : FacultyReleaseUpdate
    data class HistoryFailed(val message: String) : FacultyReleaseUpdate
    data object HistoryClosed : FacultyReleaseUpdate
}

fun reduceFacultyRelease(state: FacultyReleaseState, result: FacultyReleaseUpdate): FacultyReleaseState = when (result) {
    is FacultyReleaseUpdate.Loaded -> state.copy(loading = false, overview = result.overview, problem = null)
    is FacultyReleaseUpdate.Failed -> state.copy(loading = false, working = false, problem = result.message)
    is FacultyReleaseUpdate.Filtered -> state.copy(filter = result.filter)
    is FacultyReleaseUpdate.SubjectPicked -> state.copy(subjectId = result.subjectId)
    is FacultyReleaseUpdate.SchedulingAsked -> state.copy(scheduling = result.pick)
    is FacultyReleaseUpdate.WithdrawAsked -> state.copy(withdrawing = result.pick)
    FacultyReleaseUpdate.DialogCancelled -> state.copy(scheduling = null, withdrawing = null)
    FacultyReleaseUpdate.Working -> state.copy(working = true, message = null, refused = null, scheduling = null, withdrawing = null)
    is FacultyReleaseUpdate.Acted -> state.copy(
        working = false, problem = null, message = result.result.summaryLine(), refused = result.result.notAllowedLine(), held = result.result.heldFor(result.releaseAt),
    )
    FacultyReleaseUpdate.HeldCancelled -> state.copy(held = null, message = null)
    FacultyReleaseUpdate.OptionSaved -> state.copy(working = false, problem = null)
    is FacultyReleaseUpdate.HistoryOpened -> state.copy(history = result.view)
    is FacultyReleaseUpdate.HistoryLoaded -> state.copy(history = state.history?.copy(events = result.events, problem = null))
    is FacultyReleaseUpdate.HistoryFailed -> state.copy(history = state.history?.copy(problem = result.message))
    FacultyReleaseUpdate.HistoryClosed -> state.copy(history = null)
}

class FacultyReleaseStore(
    private val loadOverview: LoadReleaseOverview,
    private val releaseExams: ReleaseExams,
    private val withdrawRelease: WithdrawRelease,
    private val loadHistory: LoadReleaseHistory,
    private val chooseOptions: ChooseExamOptions,
    scope: CoroutineScope,
) : MviStore<FacultyReleaseState, FacultyReleaseIntent, FacultyReleaseUpdate, Nothing>(FacultyReleaseState(), scope) {

    override fun reduce(state: FacultyReleaseState, result: FacultyReleaseUpdate) = reduceFacultyRelease(state, result)

    override fun onIntent(intent: FacultyReleaseIntent) {
        when (intent) {
            FacultyReleaseIntent.Start -> scope.launch { reload() }
            is FacultyReleaseIntent.PickFilter -> dispatch(FacultyReleaseUpdate.Filtered(intent.filter))
            is FacultyReleaseIntent.PickSubject -> dispatch(FacultyReleaseUpdate.SubjectPicked(intent.subjectId))
            is FacultyReleaseIntent.Release -> release(intent.items, releaseAt = null, confirm = false)
            is FacultyReleaseIntent.AskSchedule -> dispatch(FacultyReleaseUpdate.SchedulingAsked(ExamPick(intent.items, intent.title)))
            is FacultyReleaseIntent.ScheduleAt -> {
                val pick = state.value.scheduling ?: return
                release(pick.items, releaseAt = intent.iso, confirm = false)
            }
            is FacultyReleaseIntent.AskWithdraw -> dispatch(FacultyReleaseUpdate.WithdrawAsked(ExamPick(intent.items, intent.title)))
            is FacultyReleaseIntent.TakeBack -> {
                val pick = state.value.withdrawing ?: return
                dispatch(FacultyReleaseUpdate.Working)
                scope.launch { answer(withdrawRelease(pick.items, intent.note), releaseAt = null) }
            }
            FacultyReleaseIntent.ConfirmHeld -> {
                val held = state.value.held ?: return
                dispatch(FacultyReleaseUpdate.HeldCancelled)
                release(held.items, held.releaseAt, confirm = true)
            }
            FacultyReleaseIntent.CancelHeld -> dispatch(FacultyReleaseUpdate.HeldCancelled)
            FacultyReleaseIntent.CancelDialog -> dispatch(FacultyReleaseUpdate.DialogCancelled)
            is FacultyReleaseIntent.ToggleOption -> {
                dispatch(FacultyReleaseUpdate.Working)
                scope.launch {
                    when (val outcome = chooseOptions(intent.exam, intent.classId, intent.option)) {
                        is SchoolOutcome.Success -> { dispatch(FacultyReleaseUpdate.OptionSaved); reload() }
                        is SchoolOutcome.Failure -> dispatch(FacultyReleaseUpdate.Failed(outcome.message))
                    }
                }
            }
            is FacultyReleaseIntent.ShowHistory -> {
                dispatch(FacultyReleaseUpdate.HistoryOpened(FacultyReleaseHistoryView(intent.item, intent.title)))
                scope.launch {
                    when (val outcome = loadHistory(intent.item)) {
                        is SchoolOutcome.Success -> dispatch(FacultyReleaseUpdate.HistoryLoaded(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(FacultyReleaseUpdate.HistoryFailed(outcome.message))
                    }
                }
            }
            FacultyReleaseIntent.CloseHistory -> dispatch(FacultyReleaseUpdate.HistoryClosed)
        }
    }

    private fun release(items: List<ExamInClass>, releaseAt: String?, confirm: Boolean) {
        dispatch(FacultyReleaseUpdate.Working)
        scope.launch { answer(releaseExams(items, releaseAt, confirm), releaseAt) }
    }

    /** Says what the school answered, then reads the overview again, because the states of the exams changed. */
    private suspend fun answer(outcome: SchoolOutcome<ReleaseResult>, releaseAt: String?) {
        when (outcome) {
            is SchoolOutcome.Success -> { dispatch(FacultyReleaseUpdate.Acted(outcome.value, releaseAt)); reload() }
            is SchoolOutcome.Failure -> dispatch(FacultyReleaseUpdate.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadOverview()) {
            is SchoolOutcome.Success -> dispatch(FacultyReleaseUpdate.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(FacultyReleaseUpdate.Failed(outcome.message))
        }
    }
}
