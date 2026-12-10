package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardSummary
import dev.jaysonguillen.opticbubbles.data.KIND_BOARD
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// The Board exams list: the board exams among the subjects, each with its summary, and renaming or deleting one.

interface BoardExamsRepository {
    fun subjects(): Flow<List<SubjectSummary>>
    fun summaryOf(subjectId: Long): Flow<BoardSummary>
    suspend fun rename(exam: SubjectSummary, name: String)
    suspend fun delete(subjectId: Long)
}

/** Subjects hold class subjects and board exams alike; only the board ones belong here. */
fun boardExamsAmong(subjects: List<SubjectSummary>): List<SubjectSummary> = subjects.filter { it.kind == KIND_BOARD }

/** What deleting a board exam takes with it, said before the person confirms. */
fun boardExamDeleteWarning(exam: SubjectSummary): String =
    "This also deletes its ${exam.keys} part${if (exam.keys == 1) "" else "s"}, ${exam.students} examinee${if (exam.students == 1) "" else "s"} and ${exam.scans} saved score${if (exam.scans == 1) "" else "s"}. This can't be undone."

/** The pass rate in the ring: a whole percent, or a dash while nobody has a complete result. */
fun boardPassRateLabel(passRate: Double?): String =
    passRate?.let { "${BoardGrading.format(it).removeSuffix(".00").substringBefore('.')}%" } ?: "—"

class ObserveBoardExams(private val repository: BoardExamsRepository) {
    operator fun invoke(): Flow<List<SubjectSummary>> = repository.subjects().map(::boardExamsAmong)
}

class ObserveBoardExamSummary(private val repository: BoardExamsRepository) {
    operator fun invoke(subjectId: Long): Flow<BoardSummary> = repository.summaryOf(subjectId)
}

class RenameBoardExam(private val repository: BoardExamsRepository) {
    suspend operator fun invoke(exam: SubjectSummary, name: String): SchoolOutcome<Unit> = boardOutcomeOf { repository.rename(exam, name) }
}

class DeleteBoardExam(private val repository: BoardExamsRepository) {
    suspend operator fun invoke(subjectId: Long): SchoolOutcome<Unit> = boardOutcomeOf { repository.delete(subjectId) }
}

/** The data layer: the on-device database. */
class BoardExamsDatabaseRepository(private val repository: Repository) : BoardExamsRepository {
    override fun subjects() = repository.subjectSummaries()
    override fun summaryOf(subjectId: Long) = repository.boardSummary(subjectId)
    override suspend fun rename(exam: SubjectSummary, name: String) { repository.updateSubject(exam.id, name, exam.section) }
    override suspend fun delete(subjectId: Long) { repository.deleteSubject(subjectId) }
}
