package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// Domain of naming sheets: scanned sheets nobody has been named for yet, and the class list to give them to. Also used by the naming dialog over the camera.

interface SheetAssignRepository {
    fun students(classId: Long): Flow<List<Student>>
    fun results(classId: Long): Flow<List<ScanResult>>
    suspend fun keyName(keyId: Long): String?
    fun nameImage(resultId: Long): ByteArray?
    fun assign(resultId: Long, studentId: Long)
    fun delete(resultId: Long)
    fun addStudent(classId: Long, name: String): Long
}

class ObserveSheetAssignStudents(private val repository: SheetAssignRepository) {
    operator fun invoke(classId: Long): Flow<List<Student>> = repository.students(classId)
}

class ObserveSheetAssignResults(private val repository: SheetAssignRepository) {
    operator fun invoke(classId: Long): Flow<List<ScanResult>> = repository.results(classId)
}

class LoadSheetAssignKeyName(private val repository: SheetAssignRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<String?> = scanOutcomeOf { repository.keyName(keyId) }
}

class LoadSheetNameImage(private val repository: SheetAssignRepository) {
    suspend operator fun invoke(resultId: Long): SchoolOutcome<ByteArray?> = scanOutcomeOf { repository.nameImage(resultId) }
}

class AssignSheetToStudent(private val repository: SheetAssignRepository) {
    suspend operator fun invoke(resultId: Long, studentId: Long): SchoolOutcome<Unit> = scanOutcomeOf { repository.assign(resultId, studentId) }
}

/** Adds the name to the class, then gives the sheet to that new student. */
class AssignSheetToNewStudent(private val repository: SheetAssignRepository) {
    suspend operator fun invoke(classId: Long, resultId: Long, name: String): SchoolOutcome<Unit> = scanOutcomeOf { repository.assign(resultId, repository.addStudent(classId, name)) }
}

/** Adds a student to the class and says who it is; the naming dialog over the camera uses it to save a sheet under a name typed on the spot. */
class AddSheetStudent(private val repository: SheetAssignRepository) {
    suspend operator fun invoke(classId: Long, name: String): SchoolOutcome<Long> = scanOutcomeOf { repository.addStudent(classId, name) }
}

class DeleteScannedSheet(private val repository: SheetAssignRepository) {
    suspend operator fun invoke(resultId: Long): SchoolOutcome<Unit> = scanOutcomeOf { repository.delete(resultId) }
}

/** The sheets still to name, oldest first, limited to one exam when [keyFilter] is set. */
fun unassignedSheets(results: List<ScanResult>, keyFilter: Long?): List<ScanResult> =
    results.filter { !it.isAssigned && (keyFilter == null || it.keyId == keyFilter) }.sortedWith(compareBy({ it.scannedAt }, { it.id }))

/** Each student's latest score for this exam, so a picker can say who already has one. */
fun latestScores(results: List<ScanResult>, keyId: Long): Map<Long, ScanResult> =
    results.filter { it.keyId == keyId && it.studentId != null }.groupBy { it.studentId!! }.mapValues { (_, rows) -> rows.maxBy { it.scannedAt } }

/** The class members with no score yet for this exam. */
fun studentsWithoutScore(students: List<Student>, results: List<ScanResult>, keyId: Long): List<Student> {
    val scored = results.filter { it.keyId == keyId }.mapNotNull { it.studentId }.toSet()
    return students.filter { it.id !in scored }
}

/** Which exam the "who has no score yet" panel is about: the chosen one, or the only one among the sheets. */
fun panelExamKeyId(keyFilter: Long?, unassigned: List<ScanResult>): Long? = keyFilter ?: unassigned.map { it.keyId }.distinct().singleOrNull()

/** When one sheet is left for an exam and one student has no score for it, that student is the likely owner; only ever a hint, since a retake gives a second score. */
fun suggestedOwner(sheet: ScanResult, unassigned: List<ScanResult>, missingForExam: List<Student>): Student? =
    if (unassigned.count { it.keyId == sheet.keyId } == 1 && missingForExam.size == 1) missingForExam.single() else null

class SheetAssignDataRepository(private val repository: Repository) : SheetAssignRepository {
    override fun students(classId: Long) = repository.students(classId)
    override fun results(classId: Long) = repository.results(classId)
    override suspend fun keyName(keyId: Long): String? = repository.key(keyId).first()?.name
    override fun nameImage(resultId: Long) = repository.nameImage(resultId)
    override fun assign(resultId: Long, studentId: Long) { repository.assignResult(resultId, studentId) }
    override fun delete(resultId: Long) { repository.deleteResult(resultId) }
    override fun addStudent(classId: Long, name: String) = repository.addStudent(classId, name)
}
