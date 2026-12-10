package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.ExamineeOutcome
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// One examinee's board result and the "What if..." that tries other ratings.

interface ExamineeRepository {
    fun rule(subjectId: Long): Flow<BoardRule>
    fun parts(subjectId: Long): Flow<List<BoardPart>>
    fun student(studentId: Long): Flow<Student?>
    fun batches(subjectId: Long): Flow<List<ClassSummary>>
    fun results(subjectId: Long): Flow<List<ScanResult>>
    suspend fun setExamineeNumber(studentId: Long, number: String)
}

/** What the screen shows of an examinee: the rule, the parts and how they did; [outcome] is null until the student has loaded. */
class ExamineeView(val rule: BoardRule, val parts: List<BoardPart>, val student: Student?, val outcome: ExamineeOutcome?)

fun examineeOutcomeOf(rule: BoardRule, parts: List<BoardPart>, student: Student?, batches: List<ClassSummary>, results: List<ScanResult>): ExamineeOutcome? =
    student?.let { BoardGrading.evaluate(rule, it, batches.firstOrNull { batch -> batch.id == it.classId }?.name.orEmpty(), parts, BoardGrading.latestByStudentAndPart(results)) }

/** The outcome with the ratings tried so far swapped in. */
fun examineeSimulation(view: ExamineeView, tried: Map<Long, Float>, outcome: ExamineeOutcome): BoardGrading.Simulation =
    BoardGrading.simulate(view.rule, view.parts, outcome, tried.mapValues { it.value.toDouble() })

/** Where the slider of [part] starts: what was tried, else the real rating, else the minimum. */
fun examineeSliderStart(tried: Map<Long, Float>, part: BoardPart, outcome: ExamineeOutcome): Float =
    tried[part.keyId] ?: outcome.ratings.first { it.part.keyId == part.keyId }.percent?.toFloat() ?: part.minimum.toFloat()

fun examineeWhatIfSentence(rule: BoardRule, simulation: BoardGrading.Simulation): String {
    val average = BoardGrading.format(simulation.average)
    return when (simulation.status) {
        BoardStatus.PASSED -> "the general average would be $average%, reaching the required ${rule.generalAverage}%, with every part at or above its minimum."
        BoardStatus.FAILED_AVERAGE -> "the general average would be $average%, still below the required ${rule.generalAverage}%."
        BoardStatus.FAILED_PART -> "the general average would be $average%, enough, but a part would be below its minimum."
        BoardStatus.FAILED_BOTH -> "the general average would be $average%, short, and a part would be below its minimum."
        BoardStatus.INCOMPLETE -> "the general average so far would be $average%, with parts still to scan."
    }
}

/** The hint that follows the slider: what the parts still to scan must reach, or that passing is out of reach. Null when nothing is missing. */
fun examineeNeedText(rule: BoardRule, parts: List<BoardPart>, simulation: BoardGrading.Simulation): String? =
    BoardGrading.neededInMissingParts(rule, parts, simulation.ratings)?.let { need ->
        val names = simulation.ratings.filter { it.second == null }.joinToString(" and ") { it.first.name }
        if (need > 100.0 + 1e-9) "Passing is no longer possible: even a perfect score in $names would leave the average short."
        else "To pass, they need about ${BoardGrading.format(need)}% in $names."
    }

class ObserveExaminee(private val repository: ExamineeRepository) {
    operator fun invoke(subjectId: Long, studentId: Long): Flow<ExamineeView> = combine(
        repository.rule(subjectId), repository.parts(subjectId), repository.student(studentId), repository.batches(subjectId), repository.results(subjectId),
    ) { rule, parts, student, batches, results -> ExamineeView(rule, parts, student, examineeOutcomeOf(rule, parts, student, batches, results)) }
}

class SetExamineeNumber(private val repository: ExamineeRepository) {
    suspend operator fun invoke(studentId: Long, number: String): SchoolOutcome<Unit> = boardOutcomeOf { repository.setExamineeNumber(studentId, number.trim()) }
}

/** The data layer: the on-device database. */
class ExamineeDatabaseRepository(private val repository: Repository) : ExamineeRepository {
    override fun rule(subjectId: Long) = repository.boardRule(subjectId)
    override fun parts(subjectId: Long) = repository.boardParts(subjectId)
    override fun student(studentId: Long) = repository.student(studentId)
    override fun batches(subjectId: Long) = repository.classSummaries(subjectId)
    override fun results(subjectId: Long) = repository.resultsOfSubject(subjectId)
    override suspend fun setExamineeNumber(studentId: Long, number: String) { repository.setExamineeNo(studentId, number) }
}
