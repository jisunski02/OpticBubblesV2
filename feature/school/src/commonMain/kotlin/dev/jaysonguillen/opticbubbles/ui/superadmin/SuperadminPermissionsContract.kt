package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.Capability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Permissions screen: the matrix of roles and switches, and flipping one.

data class SuperadminPermissionsState(
    /** Role, then capability; null until the server has answered (or when it could not). */
    val matrix: Map<String, Map<String, Capability>>? = null,
    val problem: String? = null,
)

sealed interface SuperadminPermissionsIntent {
    data object Start : SuperadminPermissionsIntent
    data class Flip(val role: String, val capabilityId: String, val allowed: Boolean, val requiresApproval: Boolean) : SuperadminPermissionsIntent
}

sealed interface SuperadminPermissionsResult {
    data class Loaded(val matrix: Map<String, Map<String, Capability>>) : SuperadminPermissionsResult
    data class LoadFailed(val message: String) : SuperadminPermissionsResult
    data object Changed : SuperadminPermissionsResult
    data class ChangeFailed(val message: String) : SuperadminPermissionsResult
}

fun reduceSuperadminPermissions(state: SuperadminPermissionsState, result: SuperadminPermissionsResult): SuperadminPermissionsState = when (result) {
    is SuperadminPermissionsResult.Loaded -> state.copy(matrix = result.matrix)
    is SuperadminPermissionsResult.LoadFailed -> state.copy(matrix = null, problem = result.message)
    SuperadminPermissionsResult.Changed -> state.copy(problem = null)
    // The matrix stays as it was: the switch simply did not change.
    is SuperadminPermissionsResult.ChangeFailed -> state.copy(problem = result.message)
}

class SuperadminPermissionsStore(
    private val loadPermissions: LoadPermissions,
    private val changePermission: ChangePermission,
    scope: CoroutineScope,
) : MviStore<SuperadminPermissionsState, SuperadminPermissionsIntent, SuperadminPermissionsResult, Nothing>(SuperadminPermissionsState(), scope) {

    override fun reduce(state: SuperadminPermissionsState, result: SuperadminPermissionsResult) = reduceSuperadminPermissions(state, result)

    override fun onIntent(intent: SuperadminPermissionsIntent) {
        when (intent) {
            SuperadminPermissionsIntent.Start -> scope.launch { reload() }
            is SuperadminPermissionsIntent.Flip -> scope.launch {
                when (val outcome = changePermission(intent.role, intent.capabilityId, intent.allowed, intent.requiresApproval)) {
                    is SchoolOutcome.Success -> { dispatch(SuperadminPermissionsResult.Changed); reload() }
                    is SchoolOutcome.Failure -> dispatch(SuperadminPermissionsResult.ChangeFailed(outcome.message))
                }
            }
        }
    }

    private suspend fun reload() {
        when (val outcome = loadPermissions()) {
            is SchoolOutcome.Success -> dispatch(SuperadminPermissionsResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(SuperadminPermissionsResult.LoadFailed(outcome.message))
        }
    }
}
