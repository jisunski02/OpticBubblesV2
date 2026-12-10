package dev.jaysonguillen.opticbubbles.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope

/** Keeps one screen's store alive for as long as the screen's entry is on the navigation back stack. Its scope is the ViewModel's, so work stops when the entry is dropped. */
class ScreenStoreHolder<Store : Any>(create: (CoroutineScope) -> Store) : ViewModel() {
    val store: Store = create(viewModelScope)
}

/**
 * The store of a screen, made once for that screen's place on the back stack and kept while another screen is on top of it. A plain `remember` is lost when the screen
 * leaves the composition, so pressing back would build a fresh store that reloads from nothing, forgetting the filter, the opened items and the list on screen. With
 * this the same store comes back, the list is still there and the screen only refreshes it quietly.
 *
 * [key] tells screens that share an owner apart. Where there is no navigation owner (a screen shown on its own, as in a test) the store lives as long as the composition.
 */
@Composable
inline fun <reified Store : Any> rememberScreenStore(key: String, noinline create: (CoroutineScope) -> Store): Store {
    val owner = LocalViewModelStoreOwner.current
    if (owner == null) {
        val scope = rememberCoroutineScope()
        return remember { create(scope) }
    }
    return viewModel<ScreenStoreHolder<Store>>(viewModelStoreOwner = owner, key = key) { ScreenStoreHolder(create) }.store
}
