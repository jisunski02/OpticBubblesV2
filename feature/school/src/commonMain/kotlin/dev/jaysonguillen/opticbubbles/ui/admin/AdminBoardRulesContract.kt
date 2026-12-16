package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Board exam rules screen.

data class AdminBoardRulesState(
    val loading: Boolean = true,
    val config: AdminBoardRulesConfig? = null,
    /** The presets whose cards are open. */
    val expanded: Set<String> = emptySet(),
    /** The preset dialog while it is open. */
    val draft: AdminBoardRulesDraft? = null,
    /** What the server said about the draft (a name already used, say); it shows inside the dialog. */
    val draftProblem: String? = null,
    val deleting: AdminBoardRulesPreset? = null,
    /** True while a change is on its way to the school: buttons wait for the answer. */
    val working: Boolean = false,
    val notice: String? = null,
    val problem: String? = null,
)

sealed interface AdminBoardRulesIntent {
    data object Start : AdminBoardRulesIntent
    data class Step(val rate: AdminBoardRulesRate, val delta: Int) : AdminBoardRulesIntent
    data class ToggleCard(val presetId: String) : AdminBoardRulesIntent
    data object OpenNew : AdminBoardRulesIntent
    data class OpenEdit(val preset: AdminBoardRulesPreset) : AdminBoardRulesIntent
    data class ChangeDraft(val draft: AdminBoardRulesDraft) : AdminBoardRulesIntent
    data object SaveDraft : AdminBoardRulesIntent
    data object CancelDraft : AdminBoardRulesIntent
    data class AskDelete(val preset: AdminBoardRulesPreset) : AdminBoardRulesIntent
    data object ConfirmDelete : AdminBoardRulesIntent
    data object CancelDelete : AdminBoardRulesIntent
    data object RestoreStandard : AdminBoardRulesIntent
}

sealed interface AdminBoardRulesResult {
    data class Loaded(val config: AdminBoardRulesConfig) : AdminBoardRulesResult
    data object Working : AdminBoardRulesResult
    data class Failed(val message: String) : AdminBoardRulesResult
    data class Told(val message: String) : AdminBoardRulesResult
    data class Toggled(val presetId: String) : AdminBoardRulesResult
    data class DraftOpened(val draft: AdminBoardRulesDraft) : AdminBoardRulesResult
    data class DraftChanged(val draft: AdminBoardRulesDraft) : AdminBoardRulesResult
    data class DraftRefused(val message: String) : AdminBoardRulesResult
    data object DraftClosed : AdminBoardRulesResult
    data class DeleteAsked(val preset: AdminBoardRulesPreset) : AdminBoardRulesResult
    data object DeleteClosed : AdminBoardRulesResult
}

fun reduceAdminBoardRules(state: AdminBoardRulesState, result: AdminBoardRulesResult): AdminBoardRulesState = when (result) {
    is AdminBoardRulesResult.Loaded -> state.copy(loading = false, config = result.config, working = false, problem = null)
    AdminBoardRulesResult.Working -> state.copy(working = true, problem = null, notice = null, draftProblem = null)
    is AdminBoardRulesResult.Failed -> state.copy(loading = false, working = false, problem = result.message, notice = null)
    is AdminBoardRulesResult.Told -> state.copy(notice = result.message, problem = null)
    is AdminBoardRulesResult.Toggled -> state.copy(expanded = if (result.presetId in state.expanded) state.expanded - result.presetId else state.expanded + result.presetId)
    is AdminBoardRulesResult.DraftOpened -> state.copy(draft = result.draft, draftProblem = null, problem = null, notice = null)
    is AdminBoardRulesResult.DraftChanged -> state.copy(draft = result.draft, draftProblem = null)
    is AdminBoardRulesResult.DraftRefused -> state.copy(working = false, draftProblem = result.message)
    AdminBoardRulesResult.DraftClosed -> state.copy(draft = null, draftProblem = null)
    is AdminBoardRulesResult.DeleteAsked -> state.copy(deleting = result.preset)
    AdminBoardRulesResult.DeleteClosed -> state.copy(deleting = null)
}

class AdminBoardRulesStore(
    private val loadRules: AdminBoardRulesLoad,
    private val changeRate: AdminBoardRulesChangeRate,
    private val savePreset: AdminBoardRulesSavePreset,
    private val deletePreset: AdminBoardRulesDeletePreset,
    private val restorePresets: AdminBoardRulesRestorePresets,
    scope: CoroutineScope,
) : MviStore<AdminBoardRulesState, AdminBoardRulesIntent, AdminBoardRulesResult, Nothing>(AdminBoardRulesState(), scope) {

    override fun reduce(state: AdminBoardRulesState, result: AdminBoardRulesResult) = reduceAdminBoardRules(state, result)

    override fun onIntent(intent: AdminBoardRulesIntent) {
        when (intent) {
            AdminBoardRulesIntent.Start -> scope.launch { reload() }
            is AdminBoardRulesIntent.Step -> step(intent)
            is AdminBoardRulesIntent.ToggleCard -> dispatch(AdminBoardRulesResult.Toggled(intent.presetId))
            AdminBoardRulesIntent.OpenNew -> dispatch(AdminBoardRulesResult.DraftOpened(AdminBoardRulesDraft()))
            is AdminBoardRulesIntent.OpenEdit -> dispatch(AdminBoardRulesResult.DraftOpened(adminBoardRulesDraftOf(intent.preset)))
            is AdminBoardRulesIntent.ChangeDraft -> dispatch(AdminBoardRulesResult.DraftChanged(intent.draft))
            AdminBoardRulesIntent.SaveDraft -> save()
            AdminBoardRulesIntent.CancelDraft -> dispatch(AdminBoardRulesResult.DraftClosed)
            is AdminBoardRulesIntent.AskDelete -> dispatch(AdminBoardRulesResult.DeleteAsked(intent.preset))
            AdminBoardRulesIntent.ConfirmDelete -> delete()
            AdminBoardRulesIntent.CancelDelete -> dispatch(AdminBoardRulesResult.DeleteClosed)
            AdminBoardRulesIntent.RestoreStandard -> restore()
        }
    }

    /** A step that breaks the rule is not sent: the line says why. Otherwise it is sent and the screen reads what the school now says. */
    private fun step(intent: AdminBoardRulesIntent.Step) {
        val settings = state.value.config?.settings ?: return
        if (state.value.working) return
        when (val step = adminBoardRulesStep(settings.generalAverage, settings.partMinimum, intent.rate, intent.delta)) {
            is AdminBoardRulesStep.Refused -> dispatch(AdminBoardRulesResult.Failed(step.line))
            is AdminBoardRulesStep.Change -> sendThenReload { changeRate(step.average, step.minimum) }
        }
    }

    private fun save() {
        val draft = state.value.draft ?: return
        if (state.value.working) return
        dispatch(AdminBoardRulesResult.Working)
        scope.launch {
            when (val outcome = savePreset(draft)) {
                is SchoolOutcome.Success -> { dispatch(AdminBoardRulesResult.DraftClosed); dispatch(AdminBoardRulesResult.Told("Saved \"${draft.name.trim()}\".")); reload(keepNotice = true) }
                is SchoolOutcome.Failure -> dispatch(AdminBoardRulesResult.DraftRefused(outcome.message))
            }
        }
    }

    private fun delete() {
        val preset = state.value.deleting ?: return
        if (state.value.working) return
        dispatch(AdminBoardRulesResult.DeleteClosed)
        sendThenReload(notice = "Deleted \"${preset.name}\".") { deletePreset(preset.id) }
    }

    private fun restore() {
        if (state.value.working) return
        dispatch(AdminBoardRulesResult.Working)
        scope.launch {
            when (val outcome = restorePresets()) {
                is SchoolOutcome.Success -> { dispatch(AdminBoardRulesResult.Told(adminBoardRulesRestoreLine(outcome.value))); reload(keepNotice = true) }
                is SchoolOutcome.Failure -> { dispatch(AdminBoardRulesResult.Failed(outcome.message)); reload(keepProblem = true) }
            }
        }
    }

    /** Sends one change, then reads everything again so the screen shows what the school now says (a refused change just comes back as it was). */
    private fun sendThenReload(notice: String? = null, send: suspend () -> SchoolOutcome<Unit>) {
        dispatch(AdminBoardRulesResult.Working)
        scope.launch {
            when (val outcome = send()) {
                is SchoolOutcome.Success -> { notice?.let { dispatch(AdminBoardRulesResult.Told(it)) }; reload(keepNotice = true) }
                is SchoolOutcome.Failure -> { dispatch(AdminBoardRulesResult.Failed(outcome.message)); reload(keepProblem = true) }
            }
        }
    }

    private suspend fun reload(keepProblem: Boolean = false, keepNotice: Boolean = false) {
        val problem = state.value.problem
        val notice = state.value.notice
        when (val outcome = loadRules()) {
            is SchoolOutcome.Success -> {
                dispatch(AdminBoardRulesResult.Loaded(outcome.value))
                if (keepProblem && problem != null) dispatch(AdminBoardRulesResult.Failed(problem))
                if (keepNotice && notice != null) dispatch(AdminBoardRulesResult.Told(notice))
            }
            is SchoolOutcome.Failure -> dispatch(AdminBoardRulesResult.Failed(outcome.message))
        }
    }
}
