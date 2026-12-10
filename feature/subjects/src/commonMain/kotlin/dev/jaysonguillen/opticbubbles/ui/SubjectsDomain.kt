package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.KIND_BOARD
import dev.jaysonguillen.opticbubbles.data.KIND_CLASS
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

// The subjects list: the teacher's subjects with their counts, and adding, renaming and deleting one.

/** What a local write answers with: the value, or a line to show. A local database seldom refuses, but a refusal is shown instead of crashing the screen. */
internal suspend fun <Value> subjectsOutcomeOf(block: suspend () -> Value): SchoolOutcome<Value> = try {
    SchoolOutcome.Success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    SchoolOutcome.Failure(failure.message ?: "Something went wrong")
}

/** What the list shows: the subjects (board exams live in their own area), how many board exams there are, and the students across them all. */
data class SubjectsOverview(val subjects: List<SubjectSummary>, val boardExamCount: Int, val studentCount: Int)

fun subjectsOverviewOf(all: List<SubjectSummary>, studentCount: Int): SubjectsOverview =
    SubjectsOverview(all.filter { it.kind == KIND_CLASS }, all.count { it.kind == KIND_BOARD }, studentCount)

/** The "Back up your records" card shows only when a backup is overdue, the teacher has not said Later, and there is something worth backing up. */
fun subjectsBackupReminderShown(backupOverdue: Boolean, dismissed: Boolean, subjects: List<SubjectSummary>?): Boolean =
    backupOverdue && !dismissed && subjects != null && subjects.any { it.scans > 0 || it.students > 0 }

interface SubjectsRepository {
    fun subjectSummaries(): Flow<List<SubjectSummary>>
    fun distinctStudentCount(): Flow<Int>
    suspend fun addSubject(name: String)
    suspend fun renameSubject(id: Long, name: String, section: String)
    suspend fun deleteSubject(id: Long)
}

class ObserveSubjectsOverview(private val repository: SubjectsRepository) {
    // The student count starts at 0 so the list shows as soon as the subjects are read, as it always has.
    operator fun invoke(): Flow<SubjectsOverview> =
        combine(repository.subjectSummaries(), repository.distinctStudentCount().onStart { emit(0) }) { all, studentCount -> subjectsOverviewOf(all, studentCount) }
}

class AddSubject(private val repository: SubjectsRepository) {
    suspend operator fun invoke(name: String): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.addSubject(name) }
}

class RenameSubject(private val repository: SubjectsRepository) {
    suspend operator fun invoke(subject: SubjectSummary, name: String): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.renameSubject(subject.id, name, subject.section) }
}

class DeleteSubject(private val repository: SubjectsRepository) {
    suspend operator fun invoke(subjectId: Long): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.deleteSubject(subjectId) }
}

/** The subjects repository over the device's database. */
class SubjectsLocalRepository(private val repository: Repository) : SubjectsRepository {
    override fun subjectSummaries(): Flow<List<SubjectSummary>> = repository.subjectSummaries()
    override fun distinctStudentCount(): Flow<Int> = repository.distinctStudentCount()
    override suspend fun addSubject(name: String) { repository.addSubject(name) }
    override suspend fun renameSubject(id: Long, name: String, section: String) { repository.updateSubject(id, name, section) }
    override suspend fun deleteSubject(id: Long) { repository.deleteSubject(id) }
}
