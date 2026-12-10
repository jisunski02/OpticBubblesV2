package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * The base of a screen's store in the MVI layout (see CLAUDE.md): it owns the one [state], turns an [Intent] into use-case calls ([onIntent]), says what came of them as
 * a [Result] ([dispatch]), which the pure [reduce] folds into the next state, and sends one-off [Effect]s (share a file, go back) that are not state.
 * The [scope] belongs to whoever shows the screen, so work stops when the screen goes away.
 */
abstract class MviStore<State, Intent, Result, Effect>(initial: State, protected val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(initial)
    private val effectChannel = Channel<Effect>(Channel.BUFFERED)

    val state: StateFlow<State> = mutableState.asStateFlow()
    val effects: Flow<Effect> = effectChannel.receiveAsFlow()

    abstract fun onIntent(intent: Intent)

    /** The pure step from one state to the next. */
    protected abstract fun reduce(state: State, result: Result): State

    protected fun dispatch(result: Result) = mutableState.update { reduce(it, result) }

    protected fun send(effect: Effect) {
        effectChannel.trySend(effect)
    }
}

/** What a use case answers: the value, or a line to show the person. Expected outcomes (refused, not allowed) are [Failure]s with the server's own words; nothing throws for them. */
sealed interface SchoolOutcome<out Value> {
    data class Success<Value>(val value: Value) : SchoolOutcome<Value>
    data class Failure(val message: String) : SchoolOutcome<Nothing>
}
