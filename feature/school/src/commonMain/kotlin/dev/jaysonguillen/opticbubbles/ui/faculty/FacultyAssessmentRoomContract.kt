package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the teacher's virtual room of one online assessment.

data class FacultyAssessmentRoomState(
    val loading: Boolean = true,
    val room: FacultyAssessmentRoomView? = null,
    /** Which teacher action is on its way to the server: everything else waits for the answer. */
    val working: String? = null,
    /** The student whose detail sheet is open, and what is known about them so far. */
    val openSeat: String? = null,
    val session: FacultyAssessmentRoomSession? = null,
    val sessionLoading: Boolean = false,
    /** True while the teacher is being asked to confirm "Submit now" for the open student. */
    val confirmSubmit: Boolean = false,
    /** The seat plan being arranged (student ids in seat order); null when the teacher is not arranging. */
    val arrangeOrder: List<String>? = null,
    /** The first of two seats tapped while arranging. */
    val arrangePick: String? = null,
    /** A refused or failed teacher action. */
    val problem: String? = null,
    /** Why the last read of the room did not work (the room on screen stays as it was). */
    val refreshProblem: String? = null,
    val notice: String? = null,
    /** The class chip picked in a room several classes share; null is "All". */
    val classFilter: String? = null,
)

sealed interface FacultyAssessmentRoomIntent {
    /** The screen appeared: read the room (quietly, if it is already on screen). */
    data object Load : FacultyAssessmentRoomIntent
    /** The timer asks again. */
    data object Refresh : FacultyAssessmentRoomIntent
    data object StartAssessment : FacultyAssessmentRoomIntent
    data object Pause : FacultyAssessmentRoomIntent
    data object Resume : FacultyAssessmentRoomIntent
    data object Close : FacultyAssessmentRoomIntent
    data object Score : FacultyAssessmentRoomIntent
    data object CopyLink : FacultyAssessmentRoomIntent
    data object CopyMonitorLink : FacultyAssessmentRoomIntent
    data class OpenSeat(val studentId: String) : FacultyAssessmentRoomIntent
    data object CloseSeat : FacultyAssessmentRoomIntent
    /** Give the open student more time. */
    data class AddTime(val minutes: Int) : FacultyAssessmentRoomIntent
    data object PauseTimer : FacultyAssessmentRoomIntent
    data object ResumeTimer : FacultyAssessmentRoomIntent
    data object AskSubmit : FacultyAssessmentRoomIntent
    data object CancelSubmit : FacultyAssessmentRoomIntent
    data object ConfirmSubmit : FacultyAssessmentRoomIntent
    data object ArrangeSeats : FacultyAssessmentRoomIntent
    data class ArrangeTap(val studentId: String) : FacultyAssessmentRoomIntent
    data object SaveSeats : FacultyAssessmentRoomIntent
    data object CancelArrange : FacultyAssessmentRoomIntent
    /** A class chip of a shared room: only that class's seats are shown (null is "All"). */
    data class PickClass(val classId: String?) : FacultyAssessmentRoomIntent
}

sealed interface FacultyAssessmentRoomResult {
    data class Loaded(val room: FacultyAssessmentRoomView) : FacultyAssessmentRoomResult
    data class RefreshFailed(val message: String) : FacultyAssessmentRoomResult
    data class Working(val key: String) : FacultyAssessmentRoomResult
    data class Noticed(val message: String) : FacultyAssessmentRoomResult
    data class Failed(val message: String) : FacultyAssessmentRoomResult
    data class SeatOpened(val studentId: String) : FacultyAssessmentRoomResult
    data class SessionLoaded(val studentId: String, val session: FacultyAssessmentRoomSession) : FacultyAssessmentRoomResult
    data object SeatClosed : FacultyAssessmentRoomResult
    data class ConfirmAsked(val asked: Boolean) : FacultyAssessmentRoomResult
    data class ArrangeStarted(val order: List<String>) : FacultyAssessmentRoomResult
    data class ArrangeTapped(val studentId: String) : FacultyAssessmentRoomResult
    data object ArrangeEnded : FacultyAssessmentRoomResult
    data class ClassPicked(val classId: String?) : FacultyAssessmentRoomResult
}

/** One-off things that are not state. */
sealed interface FacultyAssessmentRoomEffect {
    data class CopyToClipboard(val text: String) : FacultyAssessmentRoomEffect
}

fun reduceFacultyAssessmentRoom(state: FacultyAssessmentRoomState, result: FacultyAssessmentRoomResult): FacultyAssessmentRoomState = when (result) {
    is FacultyAssessmentRoomResult.Loaded -> state.copy(
        loading = false, room = result.room, working = null, refreshProblem = null,
        // A seat plan being arranged survives a refresh: only students who came or left are reconciled.
        arrangeOrder = state.arrangeOrder?.let { facultyAssessmentRoomReconcileOrder(it, result.room.seats) },
    )
    is FacultyAssessmentRoomResult.RefreshFailed -> state.copy(loading = false, working = null, refreshProblem = result.message)
    is FacultyAssessmentRoomResult.Working -> state.copy(working = result.key, problem = null, notice = null)
    is FacultyAssessmentRoomResult.Noticed -> state.copy(notice = result.message)
    is FacultyAssessmentRoomResult.Failed -> state.copy(working = null, sessionLoading = false, problem = result.message)
    is FacultyAssessmentRoomResult.SeatOpened -> state.copy(openSeat = result.studentId, session = null, sessionLoading = true, confirmSubmit = false, problem = null)
    is FacultyAssessmentRoomResult.SessionLoaded ->
        // An answer for a seat the teacher has since closed or changed is dropped.
        if (state.openSeat == result.studentId) state.copy(session = result.session, sessionLoading = false) else state
    FacultyAssessmentRoomResult.SeatClosed -> state.copy(openSeat = null, session = null, sessionLoading = false, confirmSubmit = false)
    is FacultyAssessmentRoomResult.ConfirmAsked -> state.copy(confirmSubmit = result.asked)
    is FacultyAssessmentRoomResult.ArrangeStarted -> state.copy(arrangeOrder = result.order, arrangePick = null, openSeat = null, session = null, confirmSubmit = false)
    is FacultyAssessmentRoomResult.ArrangeTapped -> {
        val order = state.arrangeOrder
        val pick = state.arrangePick
        when {
            order == null -> state
            pick == null -> state.copy(arrangePick = result.studentId)
            pick == result.studentId -> state.copy(arrangePick = null)
            // A seat of another class cannot be swapped with: the tap only changes which seat is picked.
            !facultyAssessmentRoomCanSwap(state.room?.seats.orEmpty(), pick, result.studentId) -> state.copy(arrangePick = result.studentId)
            else -> state.copy(arrangeOrder = facultyAssessmentRoomSwap(order, pick, result.studentId), arrangePick = null)
        }
    }
    FacultyAssessmentRoomResult.ArrangeEnded -> state.copy(arrangeOrder = null, arrangePick = null)
    is FacultyAssessmentRoomResult.ClassPicked -> state.copy(classFilter = result.classId)
}

class FacultyAssessmentRoomStore(
    private val useCases: FacultyAssessmentRoomUseCases,
    scope: CoroutineScope,
) : MviStore<FacultyAssessmentRoomState, FacultyAssessmentRoomIntent, FacultyAssessmentRoomResult, FacultyAssessmentRoomEffect>(FacultyAssessmentRoomState(), scope) {

    override fun reduce(state: FacultyAssessmentRoomState, result: FacultyAssessmentRoomResult) = reduceFacultyAssessmentRoom(state, result)

    override fun onIntent(intent: FacultyAssessmentRoomIntent) {
        when (intent) {
            FacultyAssessmentRoomIntent.Load -> scope.launch { reload() }
            // The timer must not trample an action that is on its way: its own reload follows the answer.
            FacultyAssessmentRoomIntent.Refresh -> if (state.value.working == null) scope.launch { reload() }
            FacultyAssessmentRoomIntent.StartAssessment -> act("start") { useCases.start().noticing { "The room has started." } }
            FacultyAssessmentRoomIntent.Pause -> act("pause") { useCases.pause().noticing { "The room is paused." } }
            FacultyAssessmentRoomIntent.Resume -> act("resume") { useCases.resume().noticing { "The room is running again." } }
            FacultyAssessmentRoomIntent.Close -> act("close") { useCases.close().noticing { "The room is closed." } }
            FacultyAssessmentRoomIntent.Score -> act("score") { useCases.score().noticing { count -> when (count) { 0 -> "Nothing new to score: every handed-in sheet is already scored, or nobody has handed in yet."; 1 -> "Scored 1 sheet. Its score is now on the seat and in the class results."; else -> "Scored $count sheets. Their scores are now on the seats and in the class results." } } }
            FacultyAssessmentRoomIntent.CopyLink -> copyLink()
            FacultyAssessmentRoomIntent.CopyMonitorLink -> copyMonitorLink()
            is FacultyAssessmentRoomIntent.OpenSeat -> openSeat(intent.studentId)
            FacultyAssessmentRoomIntent.CloseSeat -> dispatch(FacultyAssessmentRoomResult.SeatClosed)
            is FacultyAssessmentRoomIntent.AddTime -> state.value.openSeat?.let { studentId ->
                act("add-time") { useCases.addTime(studentId, intent.minutes).noticing { "Time added." } }
            }
            FacultyAssessmentRoomIntent.PauseTimer -> state.value.openSeat?.let { studentId ->
                act("pause-timer") { useCases.pauseTimer(studentId).noticing { "This student's timer is paused." } }
            }
            FacultyAssessmentRoomIntent.ResumeTimer -> state.value.openSeat?.let { studentId ->
                act("resume-timer") { useCases.resumeTimer(studentId).noticing { "This student's timer is running again." } }
            }
            FacultyAssessmentRoomIntent.AskSubmit -> dispatch(FacultyAssessmentRoomResult.ConfirmAsked(true))
            FacultyAssessmentRoomIntent.CancelSubmit -> dispatch(FacultyAssessmentRoomResult.ConfirmAsked(false))
            FacultyAssessmentRoomIntent.ConfirmSubmit -> state.value.openSeat?.let { studentId ->
                dispatch(FacultyAssessmentRoomResult.ConfirmAsked(false))
                act("submit") { useCases.submit(studentId).noticing { "Handed in for the student." } }
            }
            FacultyAssessmentRoomIntent.ArrangeSeats -> state.value.room?.let { room ->
                // Started in group order, so a shared room's plan is class by class from the first tap.
                dispatch(FacultyAssessmentRoomResult.ArrangeStarted(facultyAssessmentRoomGroupedOrder(room, facultyAssessmentRoomOrderOf(room.seats))))
            }
            is FacultyAssessmentRoomIntent.ArrangeTap -> dispatch(FacultyAssessmentRoomResult.ArrangeTapped(intent.studentId))
            FacultyAssessmentRoomIntent.SaveSeats -> state.value.arrangeOrder?.let { plan ->
                // Students who arrived while arranging were added at the end of the plan; the order sent has every class together again.
                val order = state.value.room?.let { room -> facultyAssessmentRoomGroupedOrder(room, plan) } ?: plan
                act("seats", finishWith = FacultyAssessmentRoomResult.ArrangeEnded) { useCases.saveSeats(order).noticing { "Seats saved." } }
            }
            FacultyAssessmentRoomIntent.CancelArrange -> dispatch(FacultyAssessmentRoomResult.ArrangeEnded)
            is FacultyAssessmentRoomIntent.PickClass -> dispatch(FacultyAssessmentRoomResult.ClassPicked(intent.classId))
        }
    }

    /** Opens a seat's detail and reads that student's session. While arranging, a tap is a swap, so the screen sends [FacultyAssessmentRoomIntent.ArrangeTap] instead. */
    private fun openSeat(studentId: String) {
        if (state.value.arrangeOrder != null) return
        dispatch(FacultyAssessmentRoomResult.SeatOpened(studentId))
        scope.launch { reloadSession(studentId) }
    }

    private fun copyMonitorLink() {
        scope.launch {
            when (val outcome = useCases.loadMonitorLink()) {
                is SchoolOutcome.Success -> {
                    send(FacultyAssessmentRoomEffect.CopyToClipboard(outcome.value))
                    dispatch(FacultyAssessmentRoomResult.Noticed("Monitor link copied. Another faculty member opens it and signs in with their own email and password to watch the room (read only)."))
                }
                is SchoolOutcome.Failure -> dispatch(FacultyAssessmentRoomResult.Failed(outcome.message))
            }
        }
    }

    private fun copyLink() {
        scope.launch {
            when (val outcome = useCases.loadLink()) {
                is SchoolOutcome.Success -> {
                    send(FacultyAssessmentRoomEffect.CopyToClipboard(outcome.value))
                    dispatch(FacultyAssessmentRoomResult.Noticed("Link copied."))
                }
                is SchoolOutcome.Failure -> dispatch(FacultyAssessmentRoomResult.Failed(outcome.message))
            }
        }
    }

    /**
     * Sends one teacher action, then reads the room again so the screen shows what the server now says. A refused action says why and the room comes back as it was.
     * [finishWith] is applied once the server has accepted the action, before the room is read again (the arranging mode ends only when the plan is saved).
     */
    private fun act(key: String, finishWith: FacultyAssessmentRoomResult? = null, request: suspend () -> SchoolOutcome<String>) {
        if (state.value.working != null) return
        dispatch(FacultyAssessmentRoomResult.Working(key))
        scope.launch {
            when (val outcome = request()) {
                is SchoolOutcome.Success -> {
                    finishWith?.let { dispatch(it) }
                    reload()
                    dispatch(FacultyAssessmentRoomResult.Noticed(outcome.value))
                }
                is SchoolOutcome.Failure -> {
                    dispatch(FacultyAssessmentRoomResult.Failed(outcome.message))
                    reload()
                }
            }
        }
    }

    /** Reads the room, and the open student's session with it, so the sheet stays as fresh as the grid behind it. */
    private suspend fun reload() {
        when (val outcome = useCases.load()) {
            is SchoolOutcome.Success -> dispatch(FacultyAssessmentRoomResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(FacultyAssessmentRoomResult.RefreshFailed(outcome.message))
        }
        state.value.openSeat?.let { reloadSession(it) }
    }

    private suspend fun reloadSession(studentId: String) {
        when (val outcome = useCases.loadSession(studentId)) {
            is SchoolOutcome.Success -> dispatch(FacultyAssessmentRoomResult.SessionLoaded(studentId, outcome.value))
            is SchoolOutcome.Failure -> dispatch(FacultyAssessmentRoomResult.Failed(outcome.message))
        }
    }

    private fun <Value> SchoolOutcome<Value>.noticing(message: (Value) -> String): SchoolOutcome<String> = when (this) {
        is SchoolOutcome.Success -> SchoolOutcome.Success(message(value))
        is SchoolOutcome.Failure -> this
    }
}
