package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.BoardSummary
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.ExamineeOutcome
import dev.jaysonguillen.opticbubbles.data.PersonName
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// One board exam: its results, its parts and weights, and its batches of examinees.

interface BoardExamDetailRepository {
    fun rule(subjectId: Long): Flow<BoardRule>
    fun parts(subjectId: Long): Flow<List<BoardPart>>
    fun keys(subjectId: Long): Flow<List<AnswerKey>>
    fun students(subjectId: Long): Flow<List<Student>>
    fun batches(subjectId: Long): Flow<List<ClassSummary>>
    fun results(subjectId: Long): Flow<List<ScanResult>>
    suspend fun setRule(subjectId: Long, rule: BoardRule)
    suspend fun setPartWeight(keyId: Long, weight: Int)
    suspend fun addBatch(subjectId: Long, name: String)
    suspend fun renameBatch(batchId: Long, name: String)
    suspend fun deleteBatch(batchId: Long)
    suspend fun deletePart(keyId: Long)
}

/** Everything a board exam is read from. */
data class BoardExamDetailData(
    val rule: BoardRule = BoardRule(),
    val parts: List<BoardPart> = emptyList(),
    val keys: List<AnswerKey> = emptyList(),
    val students: List<Student> = emptyList(),
    val batches: List<ClassSummary> = emptyList(),
    val results: List<ScanResult> = emptyList(),
)

enum class BoardExamResultFilter(val label: String) {
    ALL("All"), PASSED("Passed"), FAILED("Failed"), INCOMPLETE("Incomplete");

    fun accepts(status: BoardStatus): Boolean = when (this) {
        ALL -> true
        PASSED -> status == BoardStatus.PASSED
        FAILED -> status == BoardStatus.FAILED_AVERAGE || status == BoardStatus.FAILED_PART || status == BoardStatus.FAILED_BOTH
        INCOMPLETE -> status == BoardStatus.INCOMPLETE
    }
}

enum class BoardExamResultSort(val label: String) { RANK("Rank"), NAME("Name"), BATCH("Batch") }

/** The results worked out from [BoardExamDetailData]: who passed, the summary, the spread of averages, each batch and each examinee's rank. */
class BoardExamResultsView(
    val outcomes: List<ExamineeOutcome>,
    val summary: BoardSummary,
    val histogram: IntArray,
    val batchStats: Map<Long, BoardGrading.BatchStat>,
    /** The rank of each examinee with a complete result, in the order of [outcomes]; null while incomplete. */
    val ranks: Map<Long, Int?>,
)

fun boardExamResultsOf(data: BoardExamDetailData): BoardExamResultsView {
    val outcomes = BoardGrading.outcomes(data.rule, data.parts, data.students, data.batches.associate { it.id to it.name }, data.results)
    var lastRank = 0
    return BoardExamResultsView(
        outcomes = outcomes,
        summary = BoardGrading.summarise(data.parts, outcomes),
        histogram = BoardGrading.histogram(outcomes),
        batchStats = BoardGrading.byBatch(outcomes),
        ranks = outcomes.associate { outcome -> outcome.student.id to (if (outcome.status != BoardStatus.INCOMPLETE) ++lastRank else null) },
    )
}

/** The examinee list as the person has filtered it: by status, by a band of averages (-1 for none), by a search, then sorted. */
fun boardShownExaminees(
    outcomes: List<ExamineeOutcome>, filter: BoardExamResultFilter, band: Int, query: String, sort: BoardExamResultSort,
): List<ExamineeOutcome> {
    val search = PersonName.identity(query)
    return outcomes
        .filter { filter.accepts(it.status) }
        .filter { band < 0 || (it.status != BoardStatus.INCOMPLETE && it.average?.let { average -> (average / 10).toInt().coerceIn(0, 9) == band } == true) }
        .filter { search.isEmpty() || search in PersonName.identity(it.student.name) || search in it.student.examineeNo.lowercase() }
        .let { list ->
            when (sort) {
                BoardExamResultSort.RANK -> list
                BoardExamResultSort.NAME -> list.sortedBy { it.student.name.lowercase() }
                BoardExamResultSort.BATCH -> list.sortedWith(compareBy({ it.className.lowercase() }, { it.student.name.lowercase() }))
            }
        }
}

/** A part's weight after raising or lowering it by [delta]; weights stay between 1 and 1000. */
fun boardWeightAfter(current: Int, delta: Int): Int = (current + delta).coerceIn(1, 1000)

class ObserveBoardExamDetail(private val repository: BoardExamDetailRepository) {
    operator fun invoke(subjectId: Long): Flow<BoardExamDetailData> {
        val ruleAndParts = combine(repository.rule(subjectId), repository.parts(subjectId), repository.keys(subjectId)) { rule, parts, keys -> Triple(rule, parts, keys) }
        val people = combine(repository.students(subjectId), repository.batches(subjectId), repository.results(subjectId)) { students, batches, results -> Triple(students, batches, results) }
        return combine(ruleAndParts, people) { (rule, parts, keys), (students, batches, results) -> BoardExamDetailData(rule, parts, keys, students, batches, results) }
    }
}

class ChangeBoardRule(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(subjectId: Long, rule: BoardRule): SchoolOutcome<Unit> = boardOutcomeOf { repository.setRule(subjectId, rule) }
}

class ChangeBoardPartWeight(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(part: AnswerKey, delta: Int): SchoolOutcome<Unit> = boardOutcomeOf { repository.setPartWeight(part.id, boardWeightAfter(part.weight, delta)) }
}

class MakeBoardWeightsEqual(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(parts: List<AnswerKey>): SchoolOutcome<Unit> = boardOutcomeOf { parts.forEach { repository.setPartWeight(it.id, 1) } }
}

class AddBoardBatch(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(subjectId: Long, name: String): SchoolOutcome<Unit> = boardOutcomeOf { repository.addBatch(subjectId, name) }
}

class RenameBoardBatch(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(batchId: Long, name: String): SchoolOutcome<Unit> = boardOutcomeOf { repository.renameBatch(batchId, name) }
}

class DeleteBoardBatch(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(batchId: Long): SchoolOutcome<Unit> = boardOutcomeOf { repository.deleteBatch(batchId) }
}

class DeleteBoardPart(private val repository: BoardExamDetailRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<Unit> = boardOutcomeOf { repository.deletePart(keyId) }
}

/** The data layer: the on-device database. */
class BoardExamDetailDatabaseRepository(private val repository: Repository) : BoardExamDetailRepository {
    override fun rule(subjectId: Long) = repository.boardRule(subjectId)
    override fun parts(subjectId: Long) = repository.boardParts(subjectId)
    override fun keys(subjectId: Long) = repository.keys(subjectId)
    override fun students(subjectId: Long) = repository.studentsOfSubject(subjectId)
    override fun batches(subjectId: Long) = repository.classSummaries(subjectId)
    override fun results(subjectId: Long) = repository.resultsOfSubject(subjectId)
    override suspend fun setRule(subjectId: Long, rule: BoardRule) { repository.setBoardRule(subjectId, rule) }
    override suspend fun setPartWeight(keyId: Long, weight: Int) { repository.setKeyWeight(keyId, weight) }
    override suspend fun addBatch(subjectId: Long, name: String) { repository.addClass(subjectId, name) }
    override suspend fun renameBatch(batchId: Long, name: String) { repository.renameClass(batchId, name) }
    override suspend fun deleteBatch(batchId: Long) { repository.deleteClass(batchId) }
    override suspend fun deletePart(keyId: Long) { repository.deleteKey(keyId) }
}
