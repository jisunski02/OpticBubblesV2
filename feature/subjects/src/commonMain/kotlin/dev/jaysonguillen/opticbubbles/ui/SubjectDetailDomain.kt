package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart

// One subject: its classes and the answer keys they share.

/** What the subject screen lists. */
data class SubjectDetailContent(
    val classes: List<ClassSummary> = emptyList(),
    val keys: List<AnswerKey> = emptyList(),
    /** The passing mark this subject's exams use unless their own answer key sets one; null falls back to the app-wide mark. */
    val subjectPassingMark: Int? = null,
)

/** The keys on show: a key whose delete is waiting behind an Undo is hidden at once. */
fun subjectDetailVisibleKeys(keys: List<AnswerKey>, hiddenKeyIds: Set<Long>): List<AnswerKey> = keys.filter { it.id !in hiddenKeyIds }

interface SubjectDetailRepository {
    fun classSummaries(subjectId: Long): Flow<List<ClassSummary>>
    fun keys(subjectId: Long): Flow<List<AnswerKey>>
    fun subjectPassingMark(subjectId: Long): Flow<Int?>
    suspend fun setSubjectPassingMark(subjectId: Long, percent: Int?)
    suspend fun addClass(subjectId: Long, name: String)
    suspend fun renameClass(classId: Long, name: String)
    suspend fun deleteClass(classId: Long)
    suspend fun deleteKey(keyId: Long)
}

class ObserveSubjectDetail(private val repository: SubjectDetailRepository) {
    // Each part starts with its empty value so the screen shows at once and fills in as each is read.
    operator fun invoke(subjectId: Long): Flow<SubjectDetailContent> = combine(
        repository.classSummaries(subjectId).onStart { emit(emptyList()) },
        repository.keys(subjectId).onStart { emit(emptyList()) },
        repository.subjectPassingMark(subjectId).onStart { emit(null) },
    ) { classes, keys, mark -> SubjectDetailContent(classes, keys, mark) }
}

class SetSubjectPassingMark(private val repository: SubjectDetailRepository) {
    suspend operator fun invoke(subjectId: Long, percent: Int?): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.setSubjectPassingMark(subjectId, percent) }
}

class AddSubjectClass(private val repository: SubjectDetailRepository) {
    suspend operator fun invoke(subjectId: Long, name: String): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.addClass(subjectId, name) }
}

class RenameSubjectClass(private val repository: SubjectDetailRepository) {
    suspend operator fun invoke(classId: Long, name: String): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.renameClass(classId, name) }
}

class DeleteSubjectClass(private val repository: SubjectDetailRepository) {
    suspend operator fun invoke(classId: Long): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.deleteClass(classId) }
}

class DeleteSubjectKey(private val repository: SubjectDetailRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.deleteKey(keyId) }
}

/** The subject repository over the device's database. */
class SubjectDetailLocalRepository(private val repository: Repository) : SubjectDetailRepository {
    override fun classSummaries(subjectId: Long) = repository.classSummaries(subjectId)
    override fun keys(subjectId: Long) = repository.keys(subjectId)
    override fun subjectPassingMark(subjectId: Long) = repository.subjectPassingMark(subjectId)
    override suspend fun setSubjectPassingMark(subjectId: Long, percent: Int?) { repository.setSubjectPassingMark(subjectId, percent) }
    override suspend fun addClass(subjectId: Long, name: String) { repository.addClass(subjectId, name) }
    override suspend fun renameClass(classId: Long, name: String) { repository.renameClass(classId, name) }
    override suspend fun deleteClass(classId: Long) { repository.deleteClass(classId) }
    override suspend fun deleteKey(keyId: Long) { repository.deleteKey(keyId) }
}
