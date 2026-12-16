package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassOption
import dev.jaysonguillen.opticbubbles.data.ExamineeEntry
import dev.jaysonguillen.opticbubbles.data.PersonName
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.ScoreCsv
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.data.StudentSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart

// One class (or one batch of a board exam): its students, the scores they got, and the things a teacher does with both.

/** Everything the class screen reads from the device. */
data class ClassRosterContent(
    val students: List<Student> = emptyList(),
    /** The subject's answer keys, shared by all its classes; here they only say whether a scan can start. */
    val keys: List<AnswerKey> = emptyList(),
    val results: List<ScanResult> = emptyList(),
    val sort: StudentSort = StudentSort.LAST_NAME,
    val classOptions: List<ClassOption> = emptyList(),
    val subjectPassingMark: Int? = null,
    /** The one passing rate of the class's school year, when the class came from the school; null for a class made on this device. */
    val classPassingMark: Int? = null,
)

/** One exam that has scores in the class, with how many. */
data class ClassRosterExam(val keyId: Long, val name: String, val scoreCount: Int)

/** A spreadsheet of one exam's scores, ready to hand to the platform's share sheet. */
data class ClassRosterShare(val fileName: String, val csv: String)

fun classRosterVisibleStudents(students: List<Student>, hiddenStudentIds: Set<Long>): List<Student> = students.filter { it.id !in hiddenStudentIds }

/** A score is hidden while its delete waits behind an Undo, and so are the scores of a student whose delete is waiting. */
fun classRosterVisibleResults(results: List<ScanResult>, hiddenResultIds: Set<Long>, hiddenStudentIds: Set<Long>): List<ScanResult> =
    results.filter { it.id !in hiddenResultIds && (it.studentId == null || it.studentId !in hiddenStudentIds) }

/** Only other classes that actually have students can be copied from. */
fun classRosterCopySources(options: List<ClassOption>, classId: Long): List<ClassOption> = options.filter { it.id != classId && it.students > 0 }

/** Students whose name or examinee number contains what was typed, ignoring case and spacing; everyone when nothing is typed. */
fun classRosterSearch(students: List<Student>, query: String): List<Student> {
    val wanted = PersonName.identity(query)
    return if (wanted.isEmpty()) students else students.filter { wanted in PersonName.identity(it.name) || wanted in it.examineeNo.lowercase() }
}

/**
 * The one passing rate shown for a class. A class from the school has the rate of its school year (the same for every exam, whatever its type); otherwise it is the mark of
 * the exam being looked at, or the mark every exam shares. Null only when a class made on this device has exams with different marks of their own.
 */
fun classRosterShownPassingMark(classMark: Int?, viewKeyMark: Int?, examMarks: List<Int>, appMark: Int): Int? =
    classMark ?: viewKeyMark ?: examMarks.distinct().singleOrNull() ?: if (examMarks.isEmpty()) appMark else null

/** Scanning needs something to grade against and someone to grade. */
fun classRosterCanScan(hasKeys: Boolean, hasStudents: Boolean): Boolean = hasKeys && hasStudents

fun classRosterScanBlockedReason(hasKeys: Boolean, hasStudents: Boolean): String = when {
    !hasKeys && !hasStudents -> "Add an answer key to the subject and students to this class first"
    !hasKeys -> "Add an answer key to the subject first"
    else -> "Add your students first"
}

/** The exams that have scores, A to Z, each with its count. Scores are shared one exam at a time, never all mixed into one file. */
fun classRosterExams(results: List<ScanResult>): List<ClassRosterExam> =
    results.groupBy { it.keyId }.map { (keyId, rows) -> ClassRosterExam(keyId, rows.first().keyName, rows.size) }.sortedBy { it.name.lowercase() }

/** The exam the Scores tab is narrowed to, or null when the chosen one has no scores any more (or none was chosen). */
fun classRosterActiveExam(examFilter: Long?, results: List<ScanResult>): Long? = examFilter?.takeIf { keyId -> results.any { it.keyId == keyId } }

/** Item analysis is about one exam: the one being looked at, or the only one there is. */
fun classRosterAnalysisKeyId(activeExam: Long?, exams: List<ClassRosterExam>): Long? = activeExam ?: exams.singleOrNull()?.keyId

fun classRosterShare(subjectName: String, className: String, results: List<ScanResult>, keyId: Long): ClassRosterShare {
    val rows = results.filter { it.keyId == keyId }
    return ClassRosterShare(ScoreCsv.fileName("$subjectName $className", rows.first().keyName), ScoreCsv.build(rows))
}

/** What a pasted list adds: the names that are not already in the class, ignoring case. */
fun studentNamesToAdd(existingNames: List<String>, pastedNames: List<String>): List<String> {
    val have = existingNames.map { it.lowercase() }.toSet()
    return pastedNames.filter { it.lowercase() !in have }
}

fun classRosterAddedMessage(count: Int, noun: String): String = "Added $count $noun${if (count == 1) "" else "s"}"

fun classRosterCopiedMessage(count: Int, fromLabel: String): String =
    if (count == 0) "Everyone from $fromLabel is already here" else "Added $count student${if (count == 1) "" else "s"} from $fromLabel"

interface ClassRosterRepository {
    fun students(classId: Long): Flow<List<Student>>
    fun keys(subjectId: Long): Flow<List<AnswerKey>>
    fun results(classId: Long): Flow<List<ScanResult>>
    fun studentSort(): Flow<StudentSort>
    fun classOptions(): Flow<List<ClassOption>>
    fun subjectPassingMark(subjectId: Long): Flow<Int?>
    fun classPassingMark(classId: Long): Flow<Int?>
    suspend fun setStudentSort(sort: StudentSort)
    suspend fun addStudent(classId: Long, name: String, examineeNo: String)
    suspend fun renameStudent(studentId: Long, name: String)
    suspend fun deleteStudent(studentId: Long)
    suspend fun deleteResult(resultId: Long)
    suspend fun setKeyPassingMark(keyId: Long, percent: Int?)
    suspend fun addStudents(classId: Long, names: List<String>): Int
    suspend fun addExaminees(classId: Long, entries: List<ExamineeEntry>): Int
    suspend fun newStudentCount(fromClassId: Long, toClassId: Long): Int
    suspend fun copyStudents(fromClassId: Long, toClassId: Long): Int
}

class ObserveClassRoster(private val repository: ClassRosterRepository) {
    // Each part starts with its empty value so the screen shows at once and fills in as each is read.
    operator fun invoke(subjectId: Long, classId: Long): Flow<ClassRosterContent> {
        val people = combine(
            repository.students(classId).onStart { emit(emptyList()) },
            repository.keys(subjectId).onStart { emit(emptyList()) },
            repository.results(classId).onStart { emit(emptyList()) },
        ) { students, keys, results -> Triple(students, keys, results) }
        val settings = combine(
            repository.studentSort().onStart { emit(StudentSort.LAST_NAME) },
            repository.classOptions().onStart { emit(emptyList()) },
            repository.subjectPassingMark(subjectId).onStart { emit(null) },
            repository.classPassingMark(classId).onStart { emit(null) },
        ) { sort, options, mark, classMark -> listOf(sort, options, mark, classMark) }
        @Suppress("UNCHECKED_CAST")
        return combine(people, settings) { (students, keys, results), setting ->
            ClassRosterContent(students, keys, results, setting[0] as StudentSort, setting[1] as List<ClassOption>, setting[2] as Int?, setting[3] as Int?)
        }
    }
}

class SetRosterStudentSort(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(sort: StudentSort): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.setStudentSort(sort) }
}

class AddRosterStudent(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(classId: Long, name: String, examineeNo: String = ""): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.addStudent(classId, name, examineeNo) }
}

class RenameRosterStudent(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(studentId: Long, name: String): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.renameStudent(studentId, name) }
}

class DeleteRosterStudent(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(studentId: Long): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.deleteStudent(studentId) }
}

class DeleteRosterResult(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(resultId: Long): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.deleteResult(resultId) }
}

class SetRosterKeyPassingMark(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(keyId: Long, percent: Int?): SchoolOutcome<Unit> = subjectsOutcomeOf { repository.setKeyPassingMark(keyId, percent) }
}

/** Adds the pasted names; the answer is how many were really new. */
class PasteRosterStudents(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(classId: Long, names: List<String>): SchoolOutcome<Int> = subjectsOutcomeOf { repository.addStudents(classId, names) }
}

class PasteRosterExaminees(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(classId: Long, entries: List<ExamineeEntry>): SchoolOutcome<Int> = subjectsOutcomeOf { repository.addExaminees(classId, entries) }
}

/** How many students each of [sources] would add to [classId]. */
class CountNewRosterStudents(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(sources: List<ClassOption>, classId: Long): SchoolOutcome<Map<Long, Int>> =
        subjectsOutcomeOf { sources.associate { option -> option.id to repository.newStudentCount(option.id, classId) } }
}

class CopyRosterStudents(private val repository: ClassRosterRepository) {
    suspend operator fun invoke(fromClassId: Long, toClassId: Long): SchoolOutcome<Int> = subjectsOutcomeOf { repository.copyStudents(fromClassId, toClassId) }
}

/** The class repository over the device's database. */
class ClassRosterLocalRepository(private val repository: Repository) : ClassRosterRepository {
    override fun students(classId: Long) = repository.students(classId)
    override fun keys(subjectId: Long) = repository.keys(subjectId)
    override fun results(classId: Long) = repository.results(classId)
    override fun studentSort() = repository.studentSort()
    override fun classOptions() = repository.classOptions()
    override fun subjectPassingMark(subjectId: Long) = repository.subjectPassingMark(subjectId)
    override fun classPassingMark(classId: Long) = repository.classPassingMark(classId)
    override suspend fun setStudentSort(sort: StudentSort) { repository.setStudentSort(sort) }
    override suspend fun addStudent(classId: Long, name: String, examineeNo: String) { repository.addStudent(classId, name, examineeNo) }
    override suspend fun renameStudent(studentId: Long, name: String) { repository.renameStudent(studentId, name) }
    override suspend fun deleteStudent(studentId: Long) { repository.deleteStudent(studentId) }
    override suspend fun deleteResult(resultId: Long) { repository.deleteResult(resultId) }
    override suspend fun setKeyPassingMark(keyId: Long, percent: Int?) { repository.setKeyPassingMark(keyId, percent) }
    override suspend fun addStudents(classId: Long, names: List<String>) = repository.addStudents(classId, names)
    override suspend fun addExaminees(classId: Long, entries: List<ExamineeEntry>) = repository.addExaminees(classId, entries)
    override suspend fun newStudentCount(fromClassId: Long, toClassId: Long) = repository.newStudentCount(fromClassId, toClassId)
    override suspend fun copyStudents(fromClassId: Long, toClassId: Long) = repository.copyStudents(fromClassId, toClassId)
}
