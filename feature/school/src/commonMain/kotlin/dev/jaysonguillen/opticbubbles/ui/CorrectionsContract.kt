package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Corrections screen: the queue of corrections to approve or turn down.

/** The box that asks why a correction is turned down; the faculty member reads the reason, so it cannot be blank. */
data class CorrectionTurnDown(val correction: WaitingCorrection, val reason: String = "") {
    val canConfirm: Boolean get() = reason.isNotBlank()
}

data class CorrectionsState(
    val loading: Boolean = true,
    val waiting: List<WaitingCorrection>? = null,
    val turningDown: CorrectionTurnDown? = null,
    val problem: String? = null,
)

sealed interface CorrectionsIntent {
    data object Start : CorrectionsIntent
    data class Approve(val correction: WaitingCorrection) : CorrectionsIntent
    data class AskTurnDown(val correction: WaitingCorrection) : CorrectionsIntent
    data class ChangeReason(val reason: String) : CorrectionsIntent
    data object ConfirmTurnDown : CorrectionsIntent
    data object Cancel : CorrectionsIntent
}

sealed interface CorrectionsResult {
    data class Loaded(val waiting: List<WaitingCorrection>) : CorrectionsResult
    data class Asked(val correction: WaitingCorrection) : CorrectionsResult
    data class ReasonChanged(val reason: String) : CorrectionsResult
    data object Cancelled : CorrectionsResult
    data class Failed(val message: String) : CorrectionsResult
}

fun reduceCorrections(state: CorrectionsState, result: CorrectionsResult): CorrectionsState = when (result) {
    is CorrectionsResult.Loaded -> state.copy(loading = false, waiting = result.waiting, problem = null)
    is CorrectionsResult.Asked -> state.copy(turningDown = CorrectionTurnDown(result.correction))
    is CorrectionsResult.ReasonChanged -> state.copy(turningDown = state.turningDown?.copy(reason = result.reason))
    CorrectionsResult.Cancelled -> state.copy(turningDown = null)
    is CorrectionsResult.Failed -> state.copy(loading = false, problem = result.message)
}

class CorrectionsStore(
    private val loadWaiting: LoadWaitingCorrections,
    private val approveCorrection: ApproveWaitingCorrection,
    private val turnDownCorrection: TurnDownWaitingCorrection,
    scope: CoroutineScope,
) : MviStore<CorrectionsState, CorrectionsIntent, CorrectionsResult, Nothing>(CorrectionsState(), scope) {

    override fun reduce(state: CorrectionsState, result: CorrectionsResult) = reduceCorrections(state, result)

    override fun onIntent(intent: CorrectionsIntent) {
        when (intent) {
            CorrectionsIntent.Start -> scope.launch { reload() }
            is CorrectionsIntent.Approve -> scope.launch { thenReload(approveCorrection(intent.correction.id)) }
            is CorrectionsIntent.AskTurnDown -> dispatch(CorrectionsResult.Asked(intent.correction))
            is CorrectionsIntent.ChangeReason -> dispatch(CorrectionsResult.ReasonChanged(intent.reason))
            CorrectionsIntent.ConfirmTurnDown -> {
                val turnDown = state.value.turningDown?.takeIf { it.canConfirm } ?: return
                dispatch(CorrectionsResult.Cancelled)
                scope.launch { thenReload(turnDownCorrection(turnDown.correction.id, turnDown.reason)) }
            }
            CorrectionsIntent.Cancel -> dispatch(CorrectionsResult.Cancelled)
        }
    }

    private suspend fun thenReload(outcome: SchoolOutcome<Unit>) {
        when (outcome) {
            is SchoolOutcome.Success -> reload()
            is SchoolOutcome.Failure -> dispatch(CorrectionsResult.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadWaiting()) {
            is SchoolOutcome.Success -> dispatch(CorrectionsResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(CorrectionsResult.Failed(outcome.message))
        }
    }
}
