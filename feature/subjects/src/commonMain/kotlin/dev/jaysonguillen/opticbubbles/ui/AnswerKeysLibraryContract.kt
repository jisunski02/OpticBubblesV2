package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the Answer keys tool.

data class AnswerKeysLibraryState(
    val subjects: List<AnswerKeysLibrarySubject> = emptyList(),
    val loaded: Boolean = false,
    val search: String = "",
) {
    val shown: List<AnswerKeysLibrarySubject> get() = answerKeysLibraryShown(subjects, search)
    val keyCount: Int get() = subjects.sumOf { it.keys.size }
}

sealed interface AnswerKeysLibraryIntent {
    data object Start : AnswerKeysLibraryIntent
    data class Search(val text: String) : AnswerKeysLibraryIntent
}

sealed interface AnswerKeysLibraryResult {
    data class Loaded(val subjects: List<AnswerKeysLibrarySubject>) : AnswerKeysLibraryResult
    data class Searched(val text: String) : AnswerKeysLibraryResult
}

fun reduceAnswerKeysLibrary(state: AnswerKeysLibraryState, result: AnswerKeysLibraryResult): AnswerKeysLibraryState = when (result) {
    is AnswerKeysLibraryResult.Loaded -> state.copy(subjects = result.subjects, loaded = true)
    is AnswerKeysLibraryResult.Searched -> state.copy(search = result.text)
}

class AnswerKeysLibraryStore(private val observe: ObserveAnswerKeysLibrary, scope: CoroutineScope) :
    MviStore<AnswerKeysLibraryState, AnswerKeysLibraryIntent, AnswerKeysLibraryResult, Nothing>(AnswerKeysLibraryState(), scope) {
    private var observing: Job? = null

    override fun reduce(state: AnswerKeysLibraryState, result: AnswerKeysLibraryResult) = reduceAnswerKeysLibrary(state, result)

    override fun onIntent(intent: AnswerKeysLibraryIntent) {
        when (intent) {
            AnswerKeysLibraryIntent.Start -> if (observing == null) observing = scope.launch { observe().collect { dispatch(AnswerKeysLibraryResult.Loaded(it)) } }
            is AnswerKeysLibraryIntent.Search -> dispatch(AnswerKeysLibraryResult.Searched(intent.text))
        }
    }
}
