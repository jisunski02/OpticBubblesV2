package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the activity log: the filter, the pages loaded so far, and the integrity check.

data class AuditState(
    val filter: String = "",
    val lines: List<AuditLine> = emptyList(),
    val nextBefore: Long? = null,
    val loading: Boolean = true,
    val problem: String? = null,
    val check: AuditCheck? = null,
)

sealed interface AuditIntent {
    data object Start : AuditIntent
    data class PickFilter(val prefix: String) : AuditIntent
    data object LoadMore : AuditIntent
    data object Verify : AuditIntent
}

sealed interface AuditResult {
    data class FilterPicked(val prefix: String) : AuditResult
    data object Loading : AuditResult
    data class PageLoaded(val page: AuditPage, val more: Boolean) : AuditResult
    data class LoadFailed(val message: String) : AuditResult
    data class Checked(val check: AuditCheck) : AuditResult
    data class CheckFailed(val message: String) : AuditResult
}

fun reduceAudit(state: AuditState, result: AuditResult): AuditState = when (result) {
    is AuditResult.FilterPicked -> state.copy(filter = result.prefix)
    AuditResult.Loading -> state.copy(loading = true)
    is AuditResult.PageLoaded -> state.copy(
        loading = false, problem = null, lines = if (result.more) state.lines + result.page.entries else result.page.entries, nextBefore = result.page.nextBefore,
    )
    is AuditResult.LoadFailed -> state.copy(loading = false, problem = result.message)
    is AuditResult.Checked -> state.copy(check = result.check, problem = null)
    is AuditResult.CheckFailed -> state.copy(problem = result.message)
}

class AuditStore(
    private val loadAuditPage: LoadAuditPage,
    private val verifyAuditRecord: VerifyAuditRecord,
    scope: CoroutineScope,
) : MviStore<AuditState, AuditIntent, AuditResult, Nothing>(AuditState(), scope) {
    private var loadJob: Job? = null

    override fun reduce(state: AuditState, result: AuditResult) = reduceAudit(state, result)

    override fun onIntent(intent: AuditIntent) {
        when (intent) {
            // Coming back to the screen keeps the pages already loaded (and where the person had scrolled to) instead of starting again from the newest.
            AuditIntent.Start -> if (state.value.lines.isEmpty()) load(more = false)
            is AuditIntent.PickFilter -> if (intent.prefix != state.value.filter) { dispatch(AuditResult.FilterPicked(intent.prefix)); load(more = false) }
            AuditIntent.LoadMore -> if (!state.value.loading) load(more = true)
            AuditIntent.Verify -> scope.launch {
                when (val outcome = verifyAuditRecord()) {
                    is SchoolOutcome.Success -> dispatch(AuditResult.Checked(outcome.value))
                    is SchoolOutcome.Failure -> dispatch(AuditResult.CheckFailed(outcome.message))
                }
            }
        }
    }

    /** A new load replaces one still on its way, so a slow answer for the old filter can't overwrite the new one. */
    private fun load(more: Boolean) {
        loadJob?.cancel()
        dispatch(AuditResult.Loading)
        val current = state.value
        loadJob = scope.launch {
            when (val outcome = loadAuditPage(if (more) current.nextBefore else null, current.filter)) {
                is SchoolOutcome.Success -> dispatch(AuditResult.PageLoaded(outcome.value, more))
                is SchoolOutcome.Failure -> dispatch(AuditResult.LoadFailed(outcome.message))
            }
        }
    }
}
