package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the superadmin's home.

data class SchoolHomeState(
    val loading: Boolean = true,
    val data: SchoolHomeData? = null,
    val problem: String? = null,
)

sealed interface SchoolHomeIntent {
    /** Read the numbers (again): sent every time the home is shown and by pull-to-refresh style taps. */
    data object Start : SchoolHomeIntent
}

sealed interface SchoolHomeResult {
    data class Loaded(val data: SchoolHomeData) : SchoolHomeResult
    data class Failed(val message: String) : SchoolHomeResult
}

fun reduceSchoolHome(state: SchoolHomeState, result: SchoolHomeResult): SchoolHomeState = when (result) {
    is SchoolHomeResult.Loaded -> state.copy(loading = false, data = result.data, problem = null)
    // Numbers already on screen stay while a refresh fails; the problem is shown beside them.
    is SchoolHomeResult.Failed -> state.copy(loading = false, problem = result.message)
}

class SchoolHomeStore(private val load: LoadSchoolHome, scope: CoroutineScope) :
    MviStore<SchoolHomeState, SchoolHomeIntent, SchoolHomeResult, Nothing>(SchoolHomeState(), scope) {

    override fun reduce(state: SchoolHomeState, result: SchoolHomeResult) = reduceSchoolHome(state, result)

    override fun onIntent(intent: SchoolHomeIntent) {
        when (intent) {
            SchoolHomeIntent.Start -> scope.launch {
                when (val outcome = load()) {
                    is SchoolOutcome.Success -> dispatch(SchoolHomeResult.Loaded(outcome.value))
                    is SchoolOutcome.Failure -> dispatch(SchoolHomeResult.Failed(outcome.message))
                }
            }
        }
    }
}
