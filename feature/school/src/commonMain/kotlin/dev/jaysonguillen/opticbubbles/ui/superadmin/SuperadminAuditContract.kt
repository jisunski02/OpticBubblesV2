package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the activity log: the filter, the pages loaded so far, and the integrity check.

data class SuperadminAuditState(
    val filter: String = "",
    val lines: List<AuditLine> = emptyList(),
    val nextBefore: Long? = null,
    val loading: Boolean = true,
    val problem: String? = null,
    val check: AuditCheck? = null,
)

sealed interface SuperadminAuditIntent {
    data object Start : SuperadminAuditIntent
    data class PickFilter(val prefix: String) : SuperadminAuditIntent
    data object LoadMore : SuperadminAuditIntent
    data object Verify : SuperadminAuditIntent
}

sealed interface SuperadminAuditResult {
    data class FilterPicked(val prefix: String) : SuperadminAuditResult
    data object Loading : SuperadminAuditResult
    data class PageLoaded(val page: AuditPage, val more: Boolean) : SuperadminAuditResult
    data class LoadFailed(val message: String) : SuperadminAuditResult
    data class Checked(val check: AuditCheck) : SuperadminAuditResult
    data class CheckFailed(val message: String) : SuperadminAuditResult
}

fun reduceSuperadminAudit(state: SuperadminAuditState, result: SuperadminAuditResult): SuperadminAuditState = when (result) {
    is SuperadminAuditResult.FilterPicked -> state.copy(filter = result.prefix)
    SuperadminAuditResult.Loading -> state.copy(loading = true)
    is SuperadminAuditResult.PageLoaded -> state.copy(
        loading = false, problem = null, lines = if (result.more) state.lines + result.page.entries else result.page.entries, nextBefore = result.page.nextBefore,
    )
    is SuperadminAuditResult.LoadFailed -> state.copy(loading = false, problem = result.message)
    is SuperadminAuditResult.Checked -> state.copy(check = result.check, problem = null)
    is SuperadminAuditResult.CheckFailed -> state.copy(problem = result.message)
}

class SuperadminAuditStore(
    private val loadAuditPage: LoadAuditPage,
    private val verifyAuditRecord: VerifyAuditRecord,
    scope: CoroutineScope,
) : MviStore<SuperadminAuditState, SuperadminAuditIntent, SuperadminAuditResult, Nothing>(SuperadminAuditState(), scope) {
    private var loadJob: Job? = null

    override fun reduce(state: SuperadminAuditState, result: SuperadminAuditResult) = reduceSuperadminAudit(state, result)

    override fun onIntent(intent: SuperadminAuditIntent) {
        when (intent) {
            // Coming back to the screen keeps the pages already loaded (and where the person had scrolled to) instead of starting again from the newest.
            SuperadminAuditIntent.Start -> if (state.value.lines.isEmpty()) load(more = false)
            is SuperadminAuditIntent.PickFilter -> if (intent.prefix != state.value.filter) { dispatch(SuperadminAuditResult.FilterPicked(intent.prefix)); load(more = false) }
            SuperadminAuditIntent.LoadMore -> if (!state.value.loading) load(more = true)
            SuperadminAuditIntent.Verify -> scope.launch {
                when (val outcome = verifyAuditRecord()) {
                    is SchoolOutcome.Success -> dispatch(SuperadminAuditResult.Checked(outcome.value))
                    is SchoolOutcome.Failure -> dispatch(SuperadminAuditResult.CheckFailed(outcome.message))
                }
            }
        }
    }

    /** A new load replaces one still on its way, so a slow answer for the old filter can't overwrite the new one. */
    private fun load(more: Boolean) {
        loadJob?.cancel()
        dispatch(SuperadminAuditResult.Loading)
        val current = state.value
        loadJob = scope.launch {
            when (val outcome = loadAuditPage(if (more) current.nextBefore else null, current.filter)) {
                is SchoolOutcome.Success -> dispatch(SuperadminAuditResult.PageLoaded(outcome.value, more))
                is SchoolOutcome.Failure -> dispatch(SuperadminAuditResult.LoadFailed(outcome.message))
            }
        }
    }
}
