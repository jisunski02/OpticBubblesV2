package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the preset list and for the preset editor.

data class BoardPresetsState(
    val presets: List<BoardPreset> = emptyList(),
    val deleting: BoardPreset? = null,
    val problem: String? = null,
)

sealed interface BoardPresetsIntent {
    data object Start : BoardPresetsIntent
    data class AskDelete(val preset: BoardPreset) : BoardPresetsIntent
    data object Dismiss : BoardPresetsIntent
    data object ConfirmDelete : BoardPresetsIntent
    data object RestoreBuiltIn : BoardPresetsIntent
}

sealed interface BoardPresetsResult {
    data class Loaded(val presets: List<BoardPreset>) : BoardPresetsResult
    data class DeleteAsked(val preset: BoardPreset) : BoardPresetsResult
    data object Dismissed : BoardPresetsResult
    data class Failed(val message: String) : BoardPresetsResult
}

sealed interface BoardPresetsEffect {
    data class Message(val text: String) : BoardPresetsEffect
}

fun reduceBoardPresets(state: BoardPresetsState, result: BoardPresetsResult): BoardPresetsState = when (result) {
    is BoardPresetsResult.Loaded -> state.copy(presets = result.presets)
    is BoardPresetsResult.DeleteAsked -> state.copy(deleting = result.preset)
    BoardPresetsResult.Dismissed -> state.copy(deleting = null)
    is BoardPresetsResult.Failed -> state.copy(problem = result.message)
}

class BoardPresetsStore(
    private val observePresets: ObserveBoardPresets,
    private val deletePreset: DeleteBoardPreset,
    private val restoreBuiltIn: RestoreBuiltInBoardPresets,
    scope: CoroutineScope,
) : MviStore<BoardPresetsState, BoardPresetsIntent, BoardPresetsResult, BoardPresetsEffect>(BoardPresetsState(), scope) {
    private var started = false

    override fun reduce(state: BoardPresetsState, result: BoardPresetsResult) = reduceBoardPresets(state, result)

    override fun onIntent(intent: BoardPresetsIntent) {
        when (intent) {
            BoardPresetsIntent.Start -> {
                if (started) return
                started = true
                scope.launch { observePresets().collect { dispatch(BoardPresetsResult.Loaded(it)) } }
            }
            is BoardPresetsIntent.AskDelete -> dispatch(BoardPresetsResult.DeleteAsked(intent.preset))
            BoardPresetsIntent.Dismiss -> dispatch(BoardPresetsResult.Dismissed)
            BoardPresetsIntent.ConfirmDelete -> {
                val preset = state.value.deleting ?: return
                dispatch(BoardPresetsResult.Dismissed)
                scope.launch {
                    val outcome = deletePreset(preset.id)
                    if (outcome is SchoolOutcome.Failure) dispatch(BoardPresetsResult.Failed(outcome.message))
                }
            }
            BoardPresetsIntent.RestoreBuiltIn -> scope.launch {
                when (val outcome = restoreBuiltIn()) {
                    is SchoolOutcome.Success -> send(BoardPresetsEffect.Message(boardRestoreMessage(outcome.value)))
                    is SchoolOutcome.Failure -> dispatch(BoardPresetsResult.Failed(outcome.message))
                }
            }
        }
    }
}

// The preset editor.

data class BoardPresetEditorState(
    /** False while an existing preset is still being read, so the Save button waits for it. */
    val loaded: Boolean,
    val name: String = "",
    val note: String = "",
    val form: BoardFormFields = BoardFormFields(),
    val problem: String? = null,
) {
    val canSave: Boolean get() = loaded && name.isNotBlank() && form.rule != null && form.partsValid
}

sealed interface BoardPresetEditorIntent {
    data object Start : BoardPresetEditorIntent
    data class SetName(val text: String) : BoardPresetEditorIntent
    data class SetNote(val text: String) : BoardPresetEditorIntent
    data class Edit(val edit: BoardFormEdit) : BoardPresetEditorIntent
    data object Save : BoardPresetEditorIntent
}

sealed interface BoardPresetEditorResult {
    /** The preset being edited, or null when it is gone. */
    data class PresetRead(val preset: dev.jaysonguillen.opticbubbles.data.BoardPreset?) : BoardPresetEditorResult
    data class NameSet(val text: String) : BoardPresetEditorResult
    data class NoteSet(val text: String) : BoardPresetEditorResult
    data class FormEdited(val edit: BoardFormEdit) : BoardPresetEditorResult
    data class Failed(val message: String) : BoardPresetEditorResult
}

sealed interface BoardPresetEditorEffect {
    data object Saved : BoardPresetEditorEffect
}

fun reduceBoardPresetEditor(state: BoardPresetEditorState, result: BoardPresetEditorResult): BoardPresetEditorState = when (result) {
    is BoardPresetEditorResult.PresetRead -> {
        val preset = result.preset
        if (preset == null) state.copy(loaded = true)
        else state.copy(loaded = true, name = preset.name, note = preset.note, form = boardFormOf(preset, everyPartFromRule = true))
    }
    is BoardPresetEditorResult.NameSet -> state.copy(name = result.text)
    is BoardPresetEditorResult.NoteSet -> state.copy(note = result.text)
    is BoardPresetEditorResult.FormEdited -> state.copy(form = applyBoardFormEdit(state.form, result.edit))
    // Also ends the wait for the preset: a preset that could not be read leaves the form as a new one.
    is BoardPresetEditorResult.Failed -> state.copy(loaded = true, problem = result.message)
}

class BoardPresetEditorStore(
    private val presetId: Long?,
    private val loadPreset: LoadBoardPreset,
    private val savePreset: SaveBoardPreset,
    scope: CoroutineScope,
) : MviStore<BoardPresetEditorState, BoardPresetEditorIntent, BoardPresetEditorResult, BoardPresetEditorEffect>(BoardPresetEditorState(loaded = presetId == null), scope) {
    private var started = false

    override fun reduce(state: BoardPresetEditorState, result: BoardPresetEditorResult) = reduceBoardPresetEditor(state, result)

    override fun onIntent(intent: BoardPresetEditorIntent) {
        when (intent) {
            BoardPresetEditorIntent.Start -> {
                // Read the preset once: coming back to the screen must not overwrite what was typed since.
                if (started || presetId == null) return
                started = true
                scope.launch {
                    when (val outcome = loadPreset(presetId)) {
                        is SchoolOutcome.Success -> dispatch(BoardPresetEditorResult.PresetRead(outcome.value))
                        is SchoolOutcome.Failure -> dispatch(BoardPresetEditorResult.Failed(outcome.message))
                    }
                }
            }
            is BoardPresetEditorIntent.SetName -> dispatch(BoardPresetEditorResult.NameSet(intent.text))
            is BoardPresetEditorIntent.SetNote -> dispatch(BoardPresetEditorResult.NoteSet(intent.text))
            is BoardPresetEditorIntent.Edit -> dispatch(BoardPresetEditorResult.FormEdited(intent.edit))
            BoardPresetEditorIntent.Save -> {
                val current = state.value
                if (!current.canSave) return
                scope.launch {
                    when (val outcome = savePreset(presetId, current.name, current.note, current.form)) {
                        is SchoolOutcome.Success -> send(BoardPresetEditorEffect.Saved)
                        is SchoolOutcome.Failure -> dispatch(BoardPresetEditorResult.Failed(outcome.message))
                    }
                }
            }
        }
    }
}
