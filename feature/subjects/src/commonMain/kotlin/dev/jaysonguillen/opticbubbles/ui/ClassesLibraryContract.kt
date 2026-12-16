package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the Class results tool.

data class ClassesLibraryState(val classes: List<ClassesLibraryClass> = emptyList(), val loaded: Boolean = false, val search: String = "") {
    val shown: List<ClassesLibraryClass> get() = classesLibraryShown(classes, search)
}

sealed interface ClassesLibraryIntent {
    data object Start : ClassesLibraryIntent
    data class Search(val text: String) : ClassesLibraryIntent
}

sealed interface ClassesLibraryResult {
    data class Loaded(val classes: List<ClassesLibraryClass>) : ClassesLibraryResult
    data class Searched(val text: String) : ClassesLibraryResult
}

fun reduceClassesLibrary(state: ClassesLibraryState, result: ClassesLibraryResult): ClassesLibraryState = when (result) {
    is ClassesLibraryResult.Loaded -> state.copy(classes = result.classes, loaded = true)
    is ClassesLibraryResult.Searched -> state.copy(search = result.text)
}

class ClassesLibraryStore(private val observe: ObserveClassesLibrary, scope: CoroutineScope) :
    MviStore<ClassesLibraryState, ClassesLibraryIntent, ClassesLibraryResult, Nothing>(ClassesLibraryState(), scope) {
    private var observing: Job? = null

    override fun reduce(state: ClassesLibraryState, result: ClassesLibraryResult) = reduceClassesLibrary(state, result)

    override fun onIntent(intent: ClassesLibraryIntent) {
        when (intent) {
            ClassesLibraryIntent.Start -> if (observing == null) observing = scope.launch { observe().collect { dispatch(ClassesLibraryResult.Loaded(it)) } }
            is ClassesLibraryIntent.Search -> dispatch(ClassesLibraryResult.Searched(intent.text))
        }
    }
}
