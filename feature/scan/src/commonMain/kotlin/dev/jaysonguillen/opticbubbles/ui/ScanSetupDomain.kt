package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.flow.Flow

// Domain of the scan setup screen: what it reads to let the teacher pick an exam and who to scan.

interface ScanSetupRepository {
    fun students(classId: Long): Flow<List<Student>>
    fun keys(subjectId: Long): Flow<List<AnswerKey>>
}

class ObserveScanSetupStudents(private val repository: ScanSetupRepository) {
    operator fun invoke(classId: Long): Flow<List<Student>> = repository.students(classId)
}

class ObserveScanSetupKeys(private val repository: ScanSetupRepository) {
    operator fun invoke(subjectId: Long): Flow<List<AnswerKey>> = repository.keys(subjectId)
}

/** What the start button says and whether it can be pressed. */
enum class ScanSetupStep { PickKey, PickStudent, Ready }

/** The one rule of the screen: an exam is needed, and for a single sheet a student too. */
fun scanSetupStep(keyId: Long?, wholeClass: Boolean, studentId: Long?): ScanSetupStep = when {
    keyId == null -> ScanSetupStep.PickKey
    !wholeClass && studentId == null -> ScanSetupStep.PickStudent
    else -> ScanSetupStep.Ready
}

class ScanSetupDataRepository(private val repository: Repository) : ScanSetupRepository {
    override fun students(classId: Long) = repository.students(classId)
    override fun keys(subjectId: Long) = repository.keys(subjectId)
}
