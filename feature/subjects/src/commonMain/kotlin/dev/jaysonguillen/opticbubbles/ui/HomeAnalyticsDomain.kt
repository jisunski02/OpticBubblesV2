package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.KIND_CLASS
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScoreCsv
import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

// What the faculty home shows about the teacher's own classes: how the scores are doing, the latest exams, how the scores spread, who is on top in each class and
// what still needs doing. It is all worked out from the scores on the device; nothing here changes anything.

/** One class with its students counted and every score kept for it. */
data class HomeClassData(val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val students: Int, val results: List<ScanResult>)

/**
 * One student in a class's ranking. [percent] is the average of the student's score (in percent) over the exams they took, counting the latest sheet of each exam
 * once; [exams] is how many exams that was and [passed] how many of them they passed. Students with the same percent share a rank (1, 2, 2, 4).
 */
data class HomeRankedStudent(val rank: Int, val name: String, val percent: Int, val exams: Int, val passed: Int, val studentId: Long = 0)

/** Every student of a class who has a score, best first. */
data class HomeClassRanking(val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val students: List<HomeRankedStudent>)

/** How a whole class is doing, so classes can be compared side by side. */
data class HomeClassSummary(val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val scored: Int, val students: Int, val average: Int, val passed: Int)

/** How much of each ranking the home shows. */
enum class HomeRankingSize(val label: String, val limit: Int?) { Top3("Top 3", 3), Top5("Top 5", 5), Top10("Top 10", 10), All("All", null) }

fun HomeClassRanking.shown(size: HomeRankingSize): List<HomeRankedStudent> = if (size.limit == null) students else students.take(size.limit)

/** Rankings as one spreadsheet file (opens in Excel; the class ranking screen exports its own class): subject, class, rank, student, average, exams taken, exams passed. */
fun homeRankingsCsv(rankings: List<HomeClassRanking>): String = buildString {
    append('\uFEFF')
    append("Subject,Class,Rank,Student,Average %,Exams taken,Exams passed\r\n")
    for (ranking in rankings.sortedWith(compareBy({ it.subjectName.lowercase() }, { it.className.lowercase() }))) {
        for (student in ranking.students) {
            append(ScoreCsv.field(ranking.subjectName)).append(',').append(ScoreCsv.field(ranking.className)).append(',')
            append(student.rank).append(',').append(ScoreCsv.field(student.name)).append(',').append(student.percent).append(',')
            append(student.exams).append(',').append(student.passed).append("\r\n")
        }
    }
}

/** One exam of one class: how many were checked, the class average and how many passed. */
data class HomeExamRow(val classId: Long, val examName: String, val className: String, val subjectName: String, val checked: Int, val average: Int, val passRate: Int)

/** A class whose latest exam still lacks some students' scores. */
data class HomeMissingScores(val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val examName: String, val missing: Int)

/** One exam of one class: how many sheets it has (each student's latest counted once), how many passed and when the newest was scanned. */
data class HomeClassExam(
    val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val keyId: Long, val examName: String, val sheets: Int, val passed: Int, val lastAt: Long,
)

/** The pass and fail figure of one class for the exam choice made: [examName] is the exam, or "All exams". */
data class HomeClassLatest(val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val examName: String, val sheets: Int, val passed: Int) {
    val failed: Int get() = sheets - passed
}

/** Which exam the pass and fail figures are about: each class's newest, every exam together, or one exam of the chosen subject. */
sealed interface HomeExamChoice {
    data object Latest : HomeExamChoice
    data object Every : HomeExamChoice
    data class One(val keyId: Long) : HomeExamChoice
}

/** What the home's pass and fail figures are about: every class, one subject's classes or a single class, and the latest exam, all of them or one. */
data class HomeFilter(val subjectId: Long? = null, val classId: Long? = null, val exam: HomeExamChoice = HomeExamChoice.Latest)

data class HomeAnalytics(
    /** Scores checked (a student's latest sheet for an exam counts once). */
    val checked: Int = 0,
    /** Every exam of every class, so the pass and fail figures can be given for any subject, class and exam. */
    val classExams: List<HomeClassExam> = emptyList(),
    /** Sheets scanned but not yet given to a student. */
    val unnamedSheets: Int = 0,
    val recentExams: List<HomeExamRow> = emptyList(),
    /** Each class's average and how many passed, to compare classes. */
    val classSummaries: List<HomeClassSummary> = emptyList(),
    val rankings: List<HomeClassRanking> = emptyList(),
    val missingScores: List<HomeMissingScores> = emptyList(),
) {
    val hasScores: Boolean get() = checked > 0

    /** The exams of the subject and class the [filter] names (all of them when it names none, or names something that is gone). */
    fun examsInScope(filter: HomeFilter): List<HomeClassExam> {
        val chosen = classExams.filter { (filter.subjectId == null || it.subjectId == filter.subjectId) && (filter.classId == null || it.classId == filter.classId) }
        return chosen.ifEmpty { classExams }
    }

    /** One figure per class for the [filter]: each class's newest exam, all its exams together, or the one exam chosen (a class without it is left out). */
    fun latestFor(filter: HomeFilter): List<HomeClassLatest> {
        val scope = examsInScope(filter)
        val picked = when (val choice = filter.exam) {
            HomeExamChoice.Latest -> scope.groupBy { it.classId }.values.map { exams -> listOf(exams.maxBy { it.lastAt }) }
            HomeExamChoice.Every -> scope.groupBy { it.classId }.values.toList()
            is HomeExamChoice.One -> scope.filter { it.keyId == choice.keyId }.groupBy { it.classId }.values.toList()
        }.ifEmpty { scope.groupBy { it.classId }.values.map { exams -> listOf(exams.maxBy { it.lastAt }) } }
        return picked.map { exams ->
            val first = exams.first()
            HomeClassLatest(first.subjectId, first.subjectName, first.classId, first.className, if (exams.size == 1) first.examName else "All exams", exams.sumOf { it.sheets }, exams.sumOf { it.passed })
        }
    }

    /** Percent of the filtered sheets that passed; null when there are none. */
    fun passRateFor(filter: HomeFilter): Int? = latestFor(filter).let { latest ->
        val sheets = latest.sumOf { it.sheets }
        if (sheets == 0) null else (latest.sumOf { it.passed } * 100.0 / sheets).roundToInt()
    }

    /** Percent that failed: what is left of the pass rate. */
    fun failRateFor(filter: HomeFilter): Int? = passRateFor(filter)?.let { 100 - it }
    val needsAttention: Boolean get() = unnamedSheets > 0 || missingScores.isNotEmpty()
}

private fun percentOf(result: ScanResult): Int = if (result.total == 0) 0 else (result.score * 100.0 / result.total).roundToInt()

/** A student's latest sheet for each exam: scanning again replaces the earlier score, and a sheet nobody has been named for is not a student's score. */
private fun latestPerStudentAndExam(results: List<ScanResult>): List<ScanResult> =
    results.filter { it.studentId != null }.groupBy { it.studentId to it.keyId }.values.map { sheets -> sheets.maxWith(compareBy({ it.scannedAt }, { it.id })) }

fun homeAnalyticsOf(classes: List<HomeClassData>, recentLimit: Int = 4): HomeAnalytics {
    val scored = classes.map { it to latestPerStudentAndExam(it.results) }
    val all = scored.flatMap { it.second }
    if (all.isEmpty()) return HomeAnalytics(unnamedSheets = classes.sumOf { data -> data.results.count { it.studentId == null } })

    val recent = scored.flatMap { (data, results) ->
        results.groupBy { it.keyId }.values.map { sheets ->
            HomeExamRow(
                data.classId, sheets.first().keyName, data.className, data.subjectName, sheets.size,
                average = sheets.map(::percentOf).average().roundToInt(), passRate = (sheets.count { it.passed } * 100.0 / sheets.size).roundToInt(),
            ) to sheets.maxOf { it.scannedAt }
        }
    }.sortedByDescending { it.second }.take(recentLimit).map { it.first }

    val summaries = scored.mapNotNull { (data, results) ->
        if (results.isEmpty()) null else HomeClassSummary(
            data.subjectId, data.subjectName, data.classId, data.className, scored = results.map { it.studentId }.distinct().size, students = data.students,
            average = results.map(::percentOf).average().roundToInt(), passed = results.count { it.passed },
        )
    }

    val rankings = scored.mapNotNull { (data, results) ->
        val ordered = results.groupBy { it.studentId }.values
            .map { sheets -> Triple(sheets.first().studentName.orEmpty(), sheets.map(::percentOf).average().roundToInt(), sheets.sortedBy { it.scannedAt }) }
            .sortedWith(compareByDescending<Triple<String, Int, List<ScanResult>>> { it.second }.thenBy { it.first.lowercase() })
        if (ordered.isEmpty()) null else HomeClassRanking(
            data.subjectId, data.subjectName, data.classId, data.className,
            ordered.mapIndexed { place, (name, percent, sheets) ->
                // The same percent shares the rank of the first student who has it.
                HomeRankedStudent(
                    ordered.indexOfFirst { it.second == percent } + 1, name, percent, sheets.size, sheets.count { it.passed }, sheets.first().studentId ?: 0,
                )
            },
        )
    }

    val missing = scored.mapNotNull { (data, results) ->
        val latest = results.maxWithOrNull(compareBy({ it.scannedAt }, { it.id })) ?: return@mapNotNull null
        val have = results.filter { it.keyId == latest.keyId }.size
        val short = data.students - have
        if (short > 0) HomeMissingScores(data.subjectId, data.subjectName, data.classId, data.className, latest.keyName, short) else null
    }

    // Every exam of every class: a student's latest sheet counting once.
    val classExams = scored.flatMap { (data, results) ->
        results.groupBy { it.keyId }.values.map { sheets ->
            HomeClassExam(data.subjectId, data.subjectName, data.classId, data.className, sheets.first().keyId, sheets.first().keyName, sheets.size, sheets.count { it.passed }, sheets.maxOf { it.scannedAt })
        }
    }

    return HomeAnalytics(
        checked = all.size,
        classExams = classExams,
        unnamedSheets = classes.sumOf { data -> data.results.count { it.studentId == null } },
        recentExams = recent, classSummaries = summaries, rankings = rankings, missingScores = missing,
    )
}

interface HomeAnalyticsRepository {
    fun classes(): Flow<List<HomeClassData>>
}

class ObserveHomeAnalytics(private val repository: HomeAnalyticsRepository) {
    operator fun invoke(): Flow<HomeAnalytics> = repository.classes().map { homeAnalyticsOf(it) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeAnalyticsLocalRepository(private val repository: Repository) : HomeAnalyticsRepository {
    override fun classes(): Flow<List<HomeClassData>> = repository.subjects().flatMapLatest { subjects ->
        val teaching = subjects.filter { it.kind == KIND_CLASS }
        if (teaching.isEmpty()) flowOf(emptyList()) else combine(
            teaching.map { subject ->
                repository.classes(subject.id).flatMapLatest { classes ->
                    if (classes.isEmpty()) flowOf(emptyList()) else combine(
                        classes.map { schoolClass ->
                            combine(repository.students(schoolClass.id), repository.results(schoolClass.id)) { students, results ->
                                HomeClassData(subject.id, subject.name, schoolClass.id, schoolClass.name, students.size, results)
                            }
                        },
                    ) { perClass -> perClass.toList() }
                }
            },
        ) { perSubject -> perSubject.toList().flatten() }
    }
}
