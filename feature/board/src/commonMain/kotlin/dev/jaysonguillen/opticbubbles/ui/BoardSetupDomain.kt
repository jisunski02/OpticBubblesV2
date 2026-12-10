package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardPreset
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.flow.Flow

// Setting up a new board exam: pick a preset or type a rule and parts, save the form as a preset, create the exam.

interface BoardSetupRepository {
    fun presets(): Flow<List<BoardPreset>>
    suspend fun savePreset(name: String, rule: BoardRule, parts: List<Pair<String, Int>>): Long
    suspend fun createExam(name: String, rule: BoardRule, parts: List<Pair<String, Int>>, itemsPerPart: Int): Long
}

/** How many items each part starts with: 20 to 150, or null while the field holds something else. */
fun boardItemsPerPart(text: String): Int? = text.toIntOrNull()?.takeIf { it in 20..150 }

/** The note shown under the preset row: the chosen preset's own note, or a hint. */
fun boardPresetHint(presets: List<BoardPreset>, chosen: Long?): String =
    presets.firstOrNull { it.id == chosen }?.note?.takeIf { it.isNotBlank() }
        ?: if (presets.isEmpty()) "No presets saved. Set your own rule and parts below, then save them as a preset to reuse."
        else "Pick a preset to fill in its rule and parts, or set your own below."

class ObserveBoardSetupPresets(private val repository: BoardSetupRepository) {
    operator fun invoke(): Flow<List<BoardPreset>> = repository.presets()
}

/** Saves what is typed as a new preset called [name]. */
class SaveBoardSetupAsPreset(private val repository: BoardSetupRepository) {
    suspend operator fun invoke(name: String, form: BoardFormFields): SchoolOutcome<Long> {
        val rule = form.rule ?: return SchoolOutcome.Failure("Enter both percents, from 1 to 100.")
        return boardOutcomeOf { repository.savePreset(name, rule, form.partsToSave) }
    }
}

/** Creates the exam from the form and answers with its id. The caller has checked the form is complete. */
class CreateBoardExam(private val repository: BoardSetupRepository) {
    suspend operator fun invoke(name: String, form: BoardFormFields, itemsPerPart: Int): SchoolOutcome<Long> {
        val rule = form.rule ?: return SchoolOutcome.Failure("Enter both percents, from 1 to 100.")
        return boardOutcomeOf { repository.createExam(name, rule, form.partsToSave, itemsPerPart) }
    }
}

/** The data layer: the on-device database. */
class BoardSetupDatabaseRepository(private val repository: Repository) : BoardSetupRepository {
    override fun presets() = repository.boardPresets()
    override suspend fun savePreset(name: String, rule: BoardRule, parts: List<Pair<String, Int>>) = repository.saveBoardPreset(null, name, "", rule, parts)
    override suspend fun createExam(name: String, rule: BoardRule, parts: List<Pair<String, Int>>, itemsPerPart: Int) = repository.createBoardExam(name, rule, parts, itemsPerPart)
}
