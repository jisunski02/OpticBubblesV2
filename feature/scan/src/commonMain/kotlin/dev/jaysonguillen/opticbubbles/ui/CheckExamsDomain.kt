package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.KIND_CLASS
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// Domain of the "Check exams" screen: one place to choose the class, the exam and who, then scan (phone) or upload (desktop). It replaces walking
// through the subject, the class and the scan setup screens one after another.

/** A class the teacher can check exams for, with its subject, so the list can be shown as "Science · 7-Tulip". */
data class CheckExamsClass(val subjectId: Long, val subjectName: String, val classId: Long, val className: String)

interface CheckExamsRepository {
    fun classes(): Flow<List<CheckExamsClass>>
    fun students(classId: Long): Flow<List<Student>>
    fun keys(subjectId: Long): Flow<List<AnswerKey>>
    fun results(classId: Long): Flow<List<ScanResult>>
}

class ObserveCheckExamsClasses(private val repository: CheckExamsRepository) {
    operator fun invoke(): Flow<List<CheckExamsClass>> = repository.classes()
}

class ObserveCheckExamsStudents(private val repository: CheckExamsRepository) {
    operator fun invoke(classId: Long): Flow<List<Student>> = repository.students(classId)
}

class ObserveCheckExamsKeys(private val repository: CheckExamsRepository) {
    operator fun invoke(subjectId: Long): Flow<List<AnswerKey>> = repository.keys(subjectId)
}

class ObserveCheckExamsResults(private val repository: CheckExamsRepository) {
    operator fun invoke(classId: Long): Flow<List<ScanResult>> = repository.results(classId)
}

/** Where the teacher is in the three choices; what the big button says follows from it. */
enum class CheckExamsStep { PickClass, PickKey, PickStudent, AlreadyTaken, Ready }

fun checkExamsStep(classId: Long?, keyId: Long?, wholeClass: Boolean, studentId: Long?, studentTaken: Boolean = false): CheckExamsStep = when {
    classId == null -> CheckExamsStep.PickClass
    keyId == null -> CheckExamsStep.PickKey
    !wholeClass && studentId == null -> CheckExamsStep.PickStudent
    !wholeClass && studentTaken -> CheckExamsStep.AlreadyTaken
    else -> CheckExamsStep.Ready
}

/** How far a class is with an exam: students who already have a score for it, out of the class. */
data class CheckExamsProgress(val checked: Int, val students: Int) {
    val fraction: Float get() = if (students == 0) 0f else (checked.toFloat() / students).coerceIn(0f, 1f)
    val line: String get() = if (students == 0) "No students yet" else if (checked >= students) "All $students checked" else "$checked of $students checked"
}

fun checkExamsProgress(results: List<ScanResult>, students: List<Student>, keyId: Long): CheckExamsProgress {
    val scored = latestScores(results, keyId).keys
    return CheckExamsProgress(students.count { it.id in scored }, students.size)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CheckExamsDataRepository(private val repository: Repository) : CheckExamsRepository {
    override fun classes(): Flow<List<CheckExamsClass>> = repository.subjects().flatMapLatest { subjects ->
        val teaching = subjects.filter { it.kind == KIND_CLASS }
        if (teaching.isEmpty()) flowOf(emptyList()) else combine(
            teaching.map { subject ->
                repository.classes(subject.id).map { classes -> classes.map { CheckExamsClass(subject.id, subject.name, it.id, it.name) } }
            },
        ) { perSubject -> perSubject.toList().flatten() }
    }

    override fun students(classId: Long) = repository.students(classId)
    override fun keys(subjectId: Long) = repository.keys(subjectId)
    override fun results(classId: Long) = repository.results(classId)
}
