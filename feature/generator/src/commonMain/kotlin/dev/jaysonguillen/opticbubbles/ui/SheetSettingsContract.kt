package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.DEFAULT_PASSING_MARK
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the sheet settings screen.

data class SheetSettingsState(
    val loaded: Boolean = false,
    val header: SheetHeader = SheetHeader(),
    /** The passing mark used by any exam whose answer key and subject don't set their own. */
    val appMark: Int = DEFAULT_PASSING_MARK,
    val problem: String? = null,
) {
    /** Reset is offered only once something differs from the defaults. */
    val changed: Boolean get() = loaded && header.fitted() != SheetHeader().fitted()
}

sealed interface SheetSettingsIntent {
    data object Start : SheetSettingsIntent
    data class ChangeHeader(val header: SheetHeader) : SheetSettingsIntent
    data class ChangeMark(val percent: Int) : SheetSettingsIntent
    data object ResetHeader : SheetSettingsIntent
    data object Save : SheetSettingsIntent
}

sealed interface SheetSettingsResult {
    data class Loaded(val values: SheetSettingsValues) : SheetSettingsResult
    data class HeaderChanged(val header: SheetHeader) : SheetSettingsResult
    data class MarkChanged(val percent: Int) : SheetSettingsResult
    data object HeaderReset : SheetSettingsResult
    data class SaveFailed(val message: String) : SheetSettingsResult
}

sealed interface SheetSettingsEffect {
    /** Saved: the screen goes back. */
    data object Close : SheetSettingsEffect
}

fun reduceSheetSettings(state: SheetSettingsState, result: SheetSettingsResult): SheetSettingsState = when (result) {
    is SheetSettingsResult.Loaded -> state.copy(loaded = true, header = result.values.header, appMark = result.values.passingMark, problem = null)
    is SheetSettingsResult.HeaderChanged -> state.copy(header = result.header)
    is SheetSettingsResult.MarkChanged -> state.copy(appMark = result.percent)
    SheetSettingsResult.HeaderReset -> state.copy(header = SheetHeader())
    is SheetSettingsResult.SaveFailed -> state.copy(problem = result.message)
}

class SheetSettingsStore(
    private val loadSettings: LoadSheetSettings,
    private val saveSettings: SaveSheetSettings,
    scope: CoroutineScope,
) : MviStore<SheetSettingsState, SheetSettingsIntent, SheetSettingsResult, SheetSettingsEffect>(SheetSettingsState(), scope) {

    override fun reduce(state: SheetSettingsState, result: SheetSettingsResult) = reduceSheetSettings(state, result)

    override fun onIntent(intent: SheetSettingsIntent) {
        when (intent) {
            // A quiet refresh: once loaded, coming back to the screen must not overwrite what was being edited.
            SheetSettingsIntent.Start -> if (!state.value.loaded) scope.launch {
                when (val outcome = loadSettings()) {
                    is SchoolOutcome.Success -> dispatch(SheetSettingsResult.Loaded(outcome.value))
                    is SchoolOutcome.Failure -> dispatch(SheetSettingsResult.SaveFailed(outcome.message))
                }
            }
            is SheetSettingsIntent.ChangeHeader -> dispatch(SheetSettingsResult.HeaderChanged(intent.header))
            is SheetSettingsIntent.ChangeMark -> dispatch(SheetSettingsResult.MarkChanged(intent.percent))
            SheetSettingsIntent.ResetHeader -> dispatch(SheetSettingsResult.HeaderReset)
            SheetSettingsIntent.Save -> {
                val current = state.value
                if (!current.loaded) return
                scope.launch {
                    when (val outcome = saveSettings(SheetSettingsValues(current.header, current.appMark))) {
                        is SchoolOutcome.Success -> send(SheetSettingsEffect.Close)
                        is SchoolOutcome.Failure -> dispatch(SheetSettingsResult.SaveFailed(outcome.message))
                    }
                }
            }
        }
    }
}
