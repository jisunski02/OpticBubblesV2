package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the item analysis screen.

data class AnalysisScreenState(
    /** Null until the answer key is read. */
    val key: AnswerKey? = null,
    val results: List<ScanResult> = emptyList(),
    val hardestFirst: Boolean = true,
)

sealed interface AnalysisIntent {
    data object Start : AnalysisIntent
    data class OrderHardestFirst(val hardestFirst: Boolean) : AnalysisIntent
}

sealed interface AnalysisResult {
    data class KeyLoaded(val key: AnswerKey?) : AnalysisResult
    data class ResultsLoaded(val results: List<ScanResult>) : AnalysisResult
    data class Ordered(val hardestFirst: Boolean) : AnalysisResult
}

fun reduceAnalysis(state: AnalysisScreenState, result: AnalysisResult): AnalysisScreenState = when (result) {
    is AnalysisResult.KeyLoaded -> state.copy(key = result.key)
    is AnalysisResult.ResultsLoaded -> state.copy(results = result.results)
    is AnalysisResult.Ordered -> state.copy(hardestFirst = result.hardestFirst)
}

class AnalysisStore(
    private val subjectId: Long,
    private val classId: Long?,
    private val keyId: Long,
    private val loadKey: LoadAnalysisKey,
    private val observeResults: ObserveAnalysisResults,
    scope: CoroutineScope,
) : MviStore<AnalysisScreenState, AnalysisIntent, AnalysisResult, Nothing>(AnalysisScreenState(), scope) {
    private var started = false
    private var observing: Job? = null

    override fun reduce(state: AnalysisScreenState, result: AnalysisResult) = reduceAnalysis(state, result)

    override fun onIntent(intent: AnalysisIntent) {
        when (intent) {
            AnalysisIntent.Start -> if (!started) {
                started = true
                scope.launch { (loadKey(keyId) as? SchoolOutcome.Success)?.let { outcome -> dispatch(AnalysisResult.KeyLoaded(outcome.value)) } }
                observing = scope.launch { observeResults(subjectId, classId).collect { results -> dispatch(AnalysisResult.ResultsLoaded(results)) } }
            }
            is AnalysisIntent.OrderHardestFirst -> dispatch(AnalysisResult.Ordered(intent.hardestFirst))
        }
    }
}
