package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the School tools hub: the counts shown beside the areas.

data class ToolsHubState(
    /** What waits for the person, by area; an area without a count (or one that could not be read) is not here. */
    val counts: Map<SchoolArea, Int> = emptyMap(),
) {
    /** The areas that have something waiting. */
    val attention: List<Pair<SchoolArea, Int>> get() = counts.filter { (area, count) -> count > 0 && area.countLabel(count) != null }.toList()

    /** Everything that waits, for the sentence at the top. */
    val total: Int get() = attention.sumOf { it.second }
}

sealed interface ToolsHubIntent {
    /** Read the counts (again): sent every time the hub is shown. */
    data object Start : ToolsHubIntent
}

sealed interface ToolsHubResult {
    data class Counted(val counts: Map<SchoolArea, Int>) : ToolsHubResult
}

fun reduceToolsHub(state: ToolsHubState, result: ToolsHubResult): ToolsHubState = when (result) {
    // A count that could not be read this time keeps the number it had, so a hiccup does not make the badges flicker away.
    is ToolsHubResult.Counted -> state.copy(counts = state.counts + result.counts)
}

class ToolsHubStore(
    private val loadCounts: LoadToolsHubCounts,
    private val areas: List<SchoolArea>,
    scope: CoroutineScope,
) : MviStore<ToolsHubState, ToolsHubIntent, ToolsHubResult, Nothing>(ToolsHubState(), scope) {

    override fun reduce(state: ToolsHubState, result: ToolsHubResult) = reduceToolsHub(state, result)

    override fun onIntent(intent: ToolsHubIntent) {
        when (intent) {
            ToolsHubIntent.Start -> scope.launch { dispatch(ToolsHubResult.Counted(loadCounts(areas))) }
        }
    }
}
