package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// The saved board exam presets and their editor.

interface BoardPresetsRepository {
    fun presets(): Flow<List<BoardPreset>>
    suspend fun savePreset(id: Long?, name: String, note: String, rule: BoardRule, parts: List<Pair<String, Int>>): Long
    suspend fun deletePreset(id: Long)
    /** Puts back the built-in presets that are missing and says how many came back. */
    suspend fun restoreBuiltIn(): Int
}

/** The snackbar line after "bring back the built-in presets". */
fun boardRestoreMessage(restored: Int): String =
    if (restored == 0) "All the built-in presets are already here" else "Brought back $restored built-in preset${if (restored == 1) "" else "s"}"

class ObserveBoardPresets(private val repository: BoardPresetsRepository) {
    operator fun invoke(): Flow<List<BoardPreset>> = repository.presets()
}

class DeleteBoardPreset(private val repository: BoardPresetsRepository) {
    suspend operator fun invoke(presetId: Long): SchoolOutcome<Unit> = boardOutcomeOf { repository.deletePreset(presetId) }
}

class RestoreBuiltInBoardPresets(private val repository: BoardPresetsRepository) {
    suspend operator fun invoke(): SchoolOutcome<Int> = boardOutcomeOf { repository.restoreBuiltIn() }
}

/** Reads the preset being edited once; null when it is gone. */
class LoadBoardPreset(private val repository: BoardPresetsRepository) {
    suspend operator fun invoke(presetId: Long): SchoolOutcome<BoardPreset?> =
        boardOutcomeOf { repository.presets().first().firstOrNull { it.id == presetId } }
}

/** Saves the form as a new preset, or over [presetId]. The caller has checked [BoardFormFields.rule] and [BoardFormFields.partsValid]. */
class SaveBoardPreset(private val repository: BoardPresetsRepository) {
    suspend operator fun invoke(presetId: Long?, name: String, note: String, form: BoardFormFields): SchoolOutcome<Long> {
        val rule = form.rule ?: return SchoolOutcome.Failure("Enter both percents, from 1 to 100.")
        return boardOutcomeOf { repository.savePreset(presetId, name, note, rule, form.partsToSave) }
    }
}

/** The data layer: the on-device database. */
class BoardPresetsDatabaseRepository(private val repository: Repository) : BoardPresetsRepository {
    override fun presets() = repository.boardPresets()
    override suspend fun savePreset(id: Long?, name: String, note: String, rule: BoardRule, parts: List<Pair<String, Int>>) = repository.saveBoardPreset(id, name, note, rule, parts)
    override suspend fun deletePreset(id: Long) { repository.deleteBoardPreset(id) }
    override suspend fun restoreBuiltIn() = repository.restoreBuiltInBoardPresets()
}
