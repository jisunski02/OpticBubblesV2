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

// The faculty home: the teacher's counts (classes, students, scans). The school owns the subjects, classes and students, so the app
// does not add, rename or delete any.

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

interface SubjectsRepository {
    fun subjectSummaries(): Flow<List<SubjectSummary>>
    fun distinctStudentCount(): Flow<Int>
}

class ObserveSubjectsOverview(private val repository: SubjectsRepository) {
    // The student count starts at 0 so the list shows as soon as the subjects are read, as it always has.
    operator fun invoke(): Flow<SubjectsOverview> =
        combine(repository.subjectSummaries(), repository.distinctStudentCount().onStart { emit(0) }) { all, studentCount -> subjectsOverviewOf(all, studentCount) }
}

/** The subjects repository over the device's database. */
class SubjectsLocalRepository(private val repository: Repository) : SubjectsRepository {
    override fun subjectSummaries(): Flow<List<SubjectSummary>> = repository.subjectSummaries()
    override fun distinctStudentCount(): Flow<Int> = repository.distinctStudentCount()
}
