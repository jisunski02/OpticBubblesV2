package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// The answer-key editor: reading a key, saving it on the device, and sending a change to a key that belongs to the school.

/** Where keys are kept on the device. */
interface KeyEditorRepository {
    fun key(keyId: Long): Flow<AnswerKey?>
    fun subjectPassingMark(subjectId: Long): Flow<Int?>
    suspend fun addKey(subjectId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?): Long
    suspend fun updateKey(keyId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?)
    suspend fun setKeyWeight(keyId: Long, weight: Int)
}

/** A key that was just saved, and whether this save made it. */
data class KeyEditorSaved(val keyId: Long, val created: Boolean)

/** Everything a save needs, as the editor holds it. [weight] is set for a board part only. */
data class KeyEditorDraft(
    val name: String,
    val spec: SheetSpec,
    val answers: String,
    val alsoAccept: String,
    val maxCorrect: Int,
    val passingMark: Int?,
    val weight: Int?,
)

class LoadKeyForEditing(private val repository: KeyEditorRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<AnswerKey?> = generatorOutcomeOf { repository.key(keyId).first() }
}

class ObserveKeySubjectMark(private val repository: KeyEditorRepository) {
    operator fun invoke(subjectId: Long): Flow<Int?> = repository.subjectPassingMark(subjectId)
}

/** Saves a key on the device: makes it when [keyId] is null, otherwise updates it. */
class SaveKeyOnDevice(private val repository: KeyEditorRepository) {
    suspend operator fun invoke(subjectId: Long, keyId: Long?, draft: KeyEditorDraft): SchoolOutcome<KeyEditorSaved> = generatorOutcomeOf {
        val savedId = if (keyId == null) {
            repository.addKey(subjectId, draft.name, draft.spec, draft.answers, draft.alsoAccept, draft.maxCorrect, draft.passingMark)
        } else {
            repository.updateKey(keyId, draft.name, draft.spec, draft.answers, draft.alsoAccept, draft.maxCorrect, draft.passingMark)
            keyId
        }
        draft.weight?.let { repository.setKeyWeight(savedId, it.coerceAtLeast(1)) }
        KeyEditorSaved(savedId, created = keyId == null)
    }
}

/**
 * Saves a key that is the school's: the school decides first (its server records the change and recalculates the sheets already scored), and only when it accepts
 * is the copy on the device changed. [send] answers null when the school made the change, otherwise why it refused.
 */
class SaveKeyWithSchool(private val repository: KeyEditorRepository) {
    suspend operator fun invoke(
        keyId: Long, draft: KeyEditorDraft,
        send: suspend (name: String, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?) -> String?,
    ): SchoolOutcome<KeyEditorSaved> {
        when (val sent = generatorOutcomeOf { send(draft.name.trim(), draft.answers, draft.alsoAccept, draft.maxCorrect, draft.passingMark) }) {
            is SchoolOutcome.Failure -> return sent
            is SchoolOutcome.Success -> sent.value?.let { refusal -> return SchoolOutcome.Failure(refusal) }
        }
        return generatorOutcomeOf {
            repository.updateKey(keyId, draft.name, draft.spec, draft.answers, draft.alsoAccept, draft.maxCorrect, draft.passingMark)
            KeyEditorSaved(keyId, created = false)
        }
    }
}

/** The earlier edits of a school key; nothing to show reads as an empty list. */
class LoadKeyEditHistory {
    suspend operator fun invoke(history: suspend () -> List<String>?): SchoolOutcome<List<String>> = generatorOutcomeOf { history() ?: emptyList() }
}

/** The keys kept in the device's database. */
class LocalKeyEditorRepository(private val repo: Repository) : KeyEditorRepository {
    override fun key(keyId: Long) = repo.key(keyId)
    override fun subjectPassingMark(subjectId: Long) = repo.subjectPassingMark(subjectId)
    override suspend fun addKey(subjectId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?) =
        repo.addKey(subjectId, name, spec, answers, alsoAccept, maxCorrect, passingMark)
    override suspend fun updateKey(keyId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?) =
        repo.updateKey(keyId, name, spec, answers, alsoAccept, maxCorrect, passingMark)
    override suspend fun setKeyWeight(keyId: Long, weight: Int) {
        repo.setKeyWeight(keyId, weight)
    }
}
