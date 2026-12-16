package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Exceptions screen (the superadmin's switches for one subject, class or teacher).

data class SuperadminOverridesState(
    val loading: Boolean = true,
    /** Null until the first read succeeds. */
    val entries: List<SuperadminOverridesEntry>? = null,
    val filter: SuperadminOverridesFilter = SuperadminOverridesFilter.All,
    /** The add dialog while it is open. */
    val draft: SuperadminOverridesDraft? = null,
    /** Null until the lists the dialog picks from have been read. */
    val choices: SuperadminOverridesChoices? = null,
    val choicesLoading: Boolean = false,
    /** What the server (or the check) said about the draft; it shows inside the dialog. */
    val draftProblem: String? = null,
    /** True while a change is on its way: buttons wait for the answer. */
    val working: Boolean = false,
    val notice: String? = null,
    val problem: String? = null,
) {
    /** What the list shows: the chosen filter, newest change first. */
    val visible: List<SuperadminOverridesEntry> get() = superadminOverridesInOrder(superadminOverridesFiltered(entries.orEmpty(), filter))
}

sealed interface SuperadminOverridesIntent {
    data object Start : SuperadminOverridesIntent
    data class PickFilter(val filter: SuperadminOverridesFilter) : SuperadminOverridesIntent
    data object OpenAdd : SuperadminOverridesIntent
    data class ChangeDraft(val draft: SuperadminOverridesDraft) : SuperadminOverridesIntent
    data object SaveDraft : SuperadminOverridesIntent
    data object CancelDraft : SuperadminOverridesIntent
    data class Remove(val id: String) : SuperadminOverridesIntent
}

sealed interface SuperadminOverridesResult {
    data class Loaded(val entries: List<SuperadminOverridesEntry>) : SuperadminOverridesResult
    data object Working : SuperadminOverridesResult
    data class Failed(val message: String) : SuperadminOverridesResult
    data class Told(val message: String) : SuperadminOverridesResult
    data class FilterPicked(val filter: SuperadminOverridesFilter) : SuperadminOverridesResult
    data class DraftOpened(val draft: SuperadminOverridesDraft) : SuperadminOverridesResult
    data class DraftChanged(val draft: SuperadminOverridesDraft) : SuperadminOverridesResult
    data class DraftRefused(val message: String) : SuperadminOverridesResult
    data object DraftClosed : SuperadminOverridesResult
    data object ChoicesLoading : SuperadminOverridesResult
    data class ChoicesLoaded(val choices: SuperadminOverridesChoices) : SuperadminOverridesResult
    data class ChoicesFailed(val message: String) : SuperadminOverridesResult
}

fun reduceSuperadminOverrides(state: SuperadminOverridesState, result: SuperadminOverridesResult): SuperadminOverridesState = when (result) {
    is SuperadminOverridesResult.Loaded -> state.copy(loading = false, entries = result.entries, working = false, problem = null)
    SuperadminOverridesResult.Working -> state.copy(working = true, problem = null, notice = null, draftProblem = null)
    is SuperadminOverridesResult.Failed -> state.copy(loading = false, working = false, problem = result.message, notice = null)
    is SuperadminOverridesResult.Told -> state.copy(notice = result.message, problem = null)
    is SuperadminOverridesResult.FilterPicked -> state.copy(filter = result.filter)
    is SuperadminOverridesResult.DraftOpened -> state.copy(draft = result.draft, draftProblem = null, problem = null, notice = null)
    is SuperadminOverridesResult.DraftChanged -> state.copy(draft = result.draft, draftProblem = null)
    is SuperadminOverridesResult.DraftRefused -> state.copy(working = false, draftProblem = result.message)
    SuperadminOverridesResult.DraftClosed -> state.copy(draft = null, draftProblem = null)
    SuperadminOverridesResult.ChoicesLoading -> state.copy(choicesLoading = true)
    is SuperadminOverridesResult.ChoicesLoaded -> state.copy(choices = result.choices, choicesLoading = false)
    is SuperadminOverridesResult.ChoicesFailed -> state.copy(choicesLoading = false, draftProblem = result.message)
}

class SuperadminOverridesStore(
    private val loadOverrides: SuperadminOverridesLoad,
    private val loadChoices: SuperadminOverridesLoadChoices,
    private val saveOverride: SuperadminOverridesSave,
    private val removeOverride: SuperadminOverridesRemove,
    scope: CoroutineScope,
) : MviStore<SuperadminOverridesState, SuperadminOverridesIntent, SuperadminOverridesResult, Nothing>(SuperadminOverridesState(), scope) {

    override fun reduce(state: SuperadminOverridesState, result: SuperadminOverridesResult) = reduceSuperadminOverrides(state, result)

    override fun onIntent(intent: SuperadminOverridesIntent) {
        when (intent) {
            SuperadminOverridesIntent.Start -> scope.launch { reload() }
            is SuperadminOverridesIntent.PickFilter -> dispatch(SuperadminOverridesResult.FilterPicked(intent.filter))
            SuperadminOverridesIntent.OpenAdd -> openAdd()
            is SuperadminOverridesIntent.ChangeDraft -> dispatch(SuperadminOverridesResult.DraftChanged(intent.draft))
            SuperadminOverridesIntent.SaveDraft -> save()
            SuperadminOverridesIntent.CancelDraft -> dispatch(SuperadminOverridesResult.DraftClosed)
            is SuperadminOverridesIntent.Remove -> remove(intent.id)
        }
    }

    /** Opens the dialog at once and reads the subjects, classes and teachers once (they are kept for the next time). */
    private fun openAdd() {
        dispatch(SuperadminOverridesResult.DraftOpened(SuperadminOverridesDraft()))
        if (state.value.choices != null) return
        dispatch(SuperadminOverridesResult.ChoicesLoading)
        scope.launch {
            when (val outcome = loadChoices()) {
                is SchoolOutcome.Success -> dispatch(SuperadminOverridesResult.ChoicesLoaded(outcome.value))
                is SchoolOutcome.Failure -> dispatch(SuperadminOverridesResult.ChoicesFailed(outcome.message))
            }
        }
    }

    private fun save() {
        val draft = state.value.draft ?: return
        if (state.value.working) return
        dispatch(SuperadminOverridesResult.Working)
        scope.launch {
            when (val outcome = saveOverride(draft)) {
                is SchoolOutcome.Success -> {
                    val sentence = superadminOverridesSentence(draft.capability.orEmpty(), draft.allowed, draft.scopeType, draft.target?.name)
                    dispatch(SuperadminOverridesResult.DraftClosed)
                    dispatch(SuperadminOverridesResult.Told("Saved: $sentence."))
                    reload(keepNotice = true)
                }
                is SchoolOutcome.Failure -> dispatch(SuperadminOverridesResult.DraftRefused(outcome.message))
            }
        }
    }

    private fun remove(id: String) {
        if (state.value.working) return
        dispatch(SuperadminOverridesResult.Working)
        scope.launch {
            when (val outcome = removeOverride(id)) {
                is SchoolOutcome.Success -> { dispatch(SuperadminOverridesResult.Told("Removed. The role's setting applies again.")); reload(keepNotice = true) }
                is SchoolOutcome.Failure -> { dispatch(SuperadminOverridesResult.Failed(outcome.message)); reload(keepProblem = true) }
            }
        }
    }

    /** Reads the list again so the screen shows what the school now says; a refused change just comes back as it was. */
    private suspend fun reload(keepProblem: Boolean = false, keepNotice: Boolean = false) {
        val problem = state.value.problem
        val notice = state.value.notice
        when (val outcome = loadOverrides()) {
            is SchoolOutcome.Success -> {
                dispatch(SuperadminOverridesResult.Loaded(outcome.value))
                if (keepProblem && problem != null) dispatch(SuperadminOverridesResult.Failed(problem))
                if (keepNotice && notice != null) dispatch(SuperadminOverridesResult.Told(notice))
            }
            is SchoolOutcome.Failure -> dispatch(SuperadminOverridesResult.Failed(outcome.message))
        }
    }
}
