package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Corrections screen: the queue of corrections to approve or turn down.

/** The box that asks why a correction is turned down; the faculty member reads the reason, so it cannot be blank. */
data class AdminCorrectionTurnDown(val correction: WaitingCorrection, val reason: String = "") {
    val canConfirm: Boolean get() = reason.isNotBlank()
}

data class AdminCorrectionsState(
    val loading: Boolean = true,
    val waiting: List<WaitingCorrection>? = null,
    val turningDown: AdminCorrectionTurnDown? = null,
    val problem: String? = null,
)

sealed interface AdminCorrectionsIntent {
    data object Start : AdminCorrectionsIntent
    data class Approve(val correction: WaitingCorrection) : AdminCorrectionsIntent
    data class AskTurnDown(val correction: WaitingCorrection) : AdminCorrectionsIntent
    data class ChangeReason(val reason: String) : AdminCorrectionsIntent
    data object ConfirmTurnDown : AdminCorrectionsIntent
    data object Cancel : AdminCorrectionsIntent
}

sealed interface AdminCorrectionsResult {
    data class Loaded(val waiting: List<WaitingCorrection>) : AdminCorrectionsResult
    data class Asked(val correction: WaitingCorrection) : AdminCorrectionsResult
    data class ReasonChanged(val reason: String) : AdminCorrectionsResult
    data object Cancelled : AdminCorrectionsResult
    data class Failed(val message: String) : AdminCorrectionsResult
}

fun reduceAdminCorrections(state: AdminCorrectionsState, result: AdminCorrectionsResult): AdminCorrectionsState = when (result) {
    is AdminCorrectionsResult.Loaded -> state.copy(loading = false, waiting = result.waiting, problem = null)
    is AdminCorrectionsResult.Asked -> state.copy(turningDown = AdminCorrectionTurnDown(result.correction))
    is AdminCorrectionsResult.ReasonChanged -> state.copy(turningDown = state.turningDown?.copy(reason = result.reason))
    AdminCorrectionsResult.Cancelled -> state.copy(turningDown = null)
    is AdminCorrectionsResult.Failed -> state.copy(loading = false, problem = result.message)
}

class AdminCorrectionsStore(
    private val loadWaiting: LoadWaitingCorrections,
    private val approveCorrection: ApproveWaitingCorrection,
    private val turnDownCorrection: TurnDownWaitingCorrection,
    scope: CoroutineScope,
) : MviStore<AdminCorrectionsState, AdminCorrectionsIntent, AdminCorrectionsResult, Nothing>(AdminCorrectionsState(), scope) {

    override fun reduce(state: AdminCorrectionsState, result: AdminCorrectionsResult) = reduceAdminCorrections(state, result)

    override fun onIntent(intent: AdminCorrectionsIntent) {
        when (intent) {
            AdminCorrectionsIntent.Start -> scope.launch { reload() }
            is AdminCorrectionsIntent.Approve -> scope.launch { thenReload(approveCorrection(intent.correction.id)) }
            is AdminCorrectionsIntent.AskTurnDown -> dispatch(AdminCorrectionsResult.Asked(intent.correction))
            is AdminCorrectionsIntent.ChangeReason -> dispatch(AdminCorrectionsResult.ReasonChanged(intent.reason))
            AdminCorrectionsIntent.ConfirmTurnDown -> {
                val turnDown = state.value.turningDown?.takeIf { it.canConfirm } ?: return
                dispatch(AdminCorrectionsResult.Cancelled)
                scope.launch { thenReload(turnDownCorrection(turnDown.correction.id, turnDown.reason)) }
            }
            AdminCorrectionsIntent.Cancel -> dispatch(AdminCorrectionsResult.Cancelled)
        }
    }

    private suspend fun thenReload(outcome: SchoolOutcome<Unit>) {
        when (outcome) {
            is SchoolOutcome.Success -> reload()
            is SchoolOutcome.Failure -> dispatch(AdminCorrectionsResult.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadWaiting()) {
            is SchoolOutcome.Success -> dispatch(AdminCorrectionsResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(AdminCorrectionsResult.Failed(outcome.message))
        }
    }
}
