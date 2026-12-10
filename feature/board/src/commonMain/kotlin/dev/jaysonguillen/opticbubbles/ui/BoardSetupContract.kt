package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for setting up a board exam.

data class BoardSetupState(
    val presets: List<BoardPreset> = emptyList(),
    val name: String = "",
    /** The preset the form was last filled from; null while it is the plain custom starting point. */
    val chosen: Long? = null,
    val form: BoardFormFields = BoardFormFields(),
    val items: String = "100",
    val savingPreset: Boolean = false,
    val problem: String? = null,
) {
    val itemCount: Int? get() = boardItemsPerPart(items)
    val canCreate: Boolean get() = name.isNotBlank() && form.rule != null && itemCount != null && form.partsValid
    val canSaveAsPreset: Boolean get() = form.rule != null && form.partsValid
}

sealed interface BoardSetupIntent {
    data object Start : BoardSetupIntent
    data class SetName(val text: String) : BoardSetupIntent
    data class ChoosePreset(val preset: BoardPreset) : BoardSetupIntent
    data object ChooseBlank : BoardSetupIntent
    data class Edit(val edit: BoardFormEdit) : BoardSetupIntent
    data class SetItems(val text: String) : BoardSetupIntent
    data object AskSavePreset : BoardSetupIntent
    data object DismissSavePreset : BoardSetupIntent
    data class SavePreset(val presetName: String) : BoardSetupIntent
    data object Create : BoardSetupIntent
}

sealed interface BoardSetupResult {
    data class PresetsLoaded(val presets: List<BoardPreset>) : BoardSetupResult
    data class NameSet(val text: String) : BoardSetupResult
    data class PresetChosen(val preset: BoardPreset) : BoardSetupResult
    data object BlankChosen : BoardSetupResult
    data class FormEdited(val edit: BoardFormEdit) : BoardSetupResult
    data class ItemsSet(val text: String) : BoardSetupResult
    data object SavePresetAsked : BoardSetupResult
    data object SavePresetDismissed : BoardSetupResult
    data class PresetSaved(val presetId: Long) : BoardSetupResult
    data class Failed(val message: String) : BoardSetupResult
}

sealed interface BoardSetupEffect {
    /** The exam exists: [name] is the trimmed name the person typed. */
    data class Created(val subjectId: Long, val name: String) : BoardSetupEffect
}

fun reduceBoardSetup(state: BoardSetupState, result: BoardSetupResult): BoardSetupState = when (result) {
    is BoardSetupResult.PresetsLoaded -> state.copy(presets = result.presets)
    is BoardSetupResult.NameSet -> state.copy(name = result.text)
    // Filling from a preset never switches "every part" on, as the setup screen always did.
    is BoardSetupResult.PresetChosen -> state.copy(chosen = result.preset.id, form = boardFormOf(result.preset, everyPartFromRule = false))
    BoardSetupResult.BlankChosen -> state.copy(chosen = null, form = BoardFormFields())
    is BoardSetupResult.FormEdited -> state.copy(form = applyBoardFormEdit(state.form, result.edit))
    is BoardSetupResult.ItemsSet -> state.copy(items = result.text.filter(Char::isDigit).take(3))
    BoardSetupResult.SavePresetAsked -> state.copy(savingPreset = true)
    BoardSetupResult.SavePresetDismissed -> state.copy(savingPreset = false)
    is BoardSetupResult.PresetSaved -> state.copy(chosen = result.presetId, savingPreset = false)
    is BoardSetupResult.Failed -> state.copy(problem = result.message, savingPreset = false)
}

class BoardSetupStore(
    private val observePresets: ObserveBoardSetupPresets,
    private val savePreset: SaveBoardSetupAsPreset,
    private val createExam: CreateBoardExam,
    scope: CoroutineScope,
) : MviStore<BoardSetupState, BoardSetupIntent, BoardSetupResult, BoardSetupEffect>(BoardSetupState(), scope) {
    private var started = false

    override fun reduce(state: BoardSetupState, result: BoardSetupResult) = reduceBoardSetup(state, result)

    override fun onIntent(intent: BoardSetupIntent) {
        when (intent) {
            BoardSetupIntent.Start -> {
                if (started) return
                started = true
                scope.launch { observePresets().collect { dispatch(BoardSetupResult.PresetsLoaded(it)) } }
            }
            is BoardSetupIntent.SetName -> dispatch(BoardSetupResult.NameSet(intent.text))
            is BoardSetupIntent.ChoosePreset -> dispatch(BoardSetupResult.PresetChosen(intent.preset))
            BoardSetupIntent.ChooseBlank -> dispatch(BoardSetupResult.BlankChosen)
            is BoardSetupIntent.Edit -> dispatch(BoardSetupResult.FormEdited(intent.edit))
            is BoardSetupIntent.SetItems -> dispatch(BoardSetupResult.ItemsSet(intent.text))
            BoardSetupIntent.AskSavePreset -> dispatch(BoardSetupResult.SavePresetAsked)
            BoardSetupIntent.DismissSavePreset -> dispatch(BoardSetupResult.SavePresetDismissed)
            is BoardSetupIntent.SavePreset -> {
                val form = state.value.form
                scope.launch {
                    when (val outcome = savePreset(intent.presetName, form)) {
                        is SchoolOutcome.Success -> dispatch(BoardSetupResult.PresetSaved(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(BoardSetupResult.Failed(outcome.message))
                    }
                }
            }
            BoardSetupIntent.Create -> {
                val current = state.value
                val itemCount = current.itemCount
                if (!current.canCreate || itemCount == null) return
                scope.launch {
                    when (val outcome = createExam(current.name, current.form, itemCount)) {
                        is SchoolOutcome.Success -> send(BoardSetupEffect.Created(outcome.value, current.name.trim()))
                        is SchoolOutcome.Failure -> dispatch(BoardSetupResult.Failed(outcome.message))
                    }
                }
            }
        }
    }
}
