package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.Capability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Permissions screen: the matrix of roles and switches, and flipping one.

data class PermissionsState(
    /** Role, then capability; null until the server has answered (or when it could not). */
    val matrix: Map<String, Map<String, Capability>>? = null,
    val problem: String? = null,
)

sealed interface PermissionsIntent {
    data object Start : PermissionsIntent
    data class Flip(val role: String, val capabilityId: String, val allowed: Boolean, val requiresApproval: Boolean) : PermissionsIntent
}

sealed interface PermissionsResult {
    data class Loaded(val matrix: Map<String, Map<String, Capability>>) : PermissionsResult
    data class LoadFailed(val message: String) : PermissionsResult
    data object Changed : PermissionsResult
    data class ChangeFailed(val message: String) : PermissionsResult
}

fun reducePermissions(state: PermissionsState, result: PermissionsResult): PermissionsState = when (result) {
    is PermissionsResult.Loaded -> state.copy(matrix = result.matrix)
    is PermissionsResult.LoadFailed -> state.copy(matrix = null, problem = result.message)
    PermissionsResult.Changed -> state.copy(problem = null)
    // The matrix stays as it was: the switch simply did not change.
    is PermissionsResult.ChangeFailed -> state.copy(problem = result.message)
}

class PermissionsStore(
    private val loadPermissions: LoadPermissions,
    private val changePermission: ChangePermission,
    scope: CoroutineScope,
) : MviStore<PermissionsState, PermissionsIntent, PermissionsResult, Nothing>(PermissionsState(), scope) {

    override fun reduce(state: PermissionsState, result: PermissionsResult) = reducePermissions(state, result)

    override fun onIntent(intent: PermissionsIntent) {
        when (intent) {
            PermissionsIntent.Start -> scope.launch { reload() }
            is PermissionsIntent.Flip -> scope.launch {
                when (val outcome = changePermission(intent.role, intent.capabilityId, intent.allowed, intent.requiresApproval)) {
                    is SchoolOutcome.Success -> { dispatch(PermissionsResult.Changed); reload() }
                    is SchoolOutcome.Failure -> dispatch(PermissionsResult.ChangeFailed(outcome.message))
                }
            }
        }
    }

    private suspend fun reload() {
        when (val outcome = loadPermissions()) {
            is SchoolOutcome.Success -> dispatch(PermissionsResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(PermissionsResult.LoadFailed(outcome.message))
        }
    }
}
