package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the scan setup screen: choose the exam, then a whole class or one student.

data class ScanSetupState(
    val students: List<Student> = emptyList(),
    val keys: List<AnswerKey> = emptyList(),
    val keyId: Long? = null,
    val wholeClass: Boolean = true,
    val studentId: Long? = null,
) {
    val step: ScanSetupStep get() = scanSetupStep(keyId, wholeClass, studentId)
}

sealed interface ScanSetupIntent {
    data object Start : ScanSetupIntent
    data class PickKey(val keyId: Long) : ScanSetupIntent
    data object PickWholeClass : ScanSetupIntent
    data object PickOneStudent : ScanSetupIntent
    data class PickStudent(val studentId: Long) : ScanSetupIntent
    data object Begin : ScanSetupIntent
}

sealed interface ScanSetupResult {
    data class StudentsChanged(val students: List<Student>) : ScanSetupResult
    data class KeysChanged(val keys: List<AnswerKey>) : ScanSetupResult
    data class KeyChosen(val keyId: Long) : ScanSetupResult
    data class ScopeChosen(val wholeClass: Boolean) : ScanSetupResult
    data class StudentChosen(val studentId: Long) : ScanSetupResult
}

sealed interface ScanSetupEffect {
    /** Open the camera or the file picker; [studentId] is null for the whole-class batch. */
    data class Started(val studentId: Long?, val keyId: Long) : ScanSetupEffect
}

fun reduceScanSetup(state: ScanSetupState, result: ScanSetupResult): ScanSetupState = when (result) {
    is ScanSetupResult.StudentsChanged -> state.copy(students = result.students)
    is ScanSetupResult.KeysChanged -> state.copy(keys = result.keys)
    is ScanSetupResult.KeyChosen -> state.copy(keyId = result.keyId)
    is ScanSetupResult.ScopeChosen -> state.copy(wholeClass = result.wholeClass)
    is ScanSetupResult.StudentChosen -> state.copy(studentId = result.studentId)
}

class ScanSetupStore(
    private val subjectId: Long,
    private val classId: Long,
    private val observeStudents: ObserveScanSetupStudents,
    private val observeKeys: ObserveScanSetupKeys,
    scope: CoroutineScope,
) : MviStore<ScanSetupState, ScanSetupIntent, ScanSetupResult, ScanSetupEffect>(ScanSetupState(), scope) {
    private var observing: Job? = null

    override fun reduce(state: ScanSetupState, result: ScanSetupResult) = reduceScanSetup(state, result)

    override fun onIntent(intent: ScanSetupIntent) {
        when (intent) {
            // Shown again after coming back from the camera: keep watching the same lists and the choices made.
            ScanSetupIntent.Start -> if (observing == null) observing = scope.launch {
                launch { observeStudents(classId).collect { dispatch(ScanSetupResult.StudentsChanged(it)) } }
                launch { observeKeys(subjectId).collect { dispatch(ScanSetupResult.KeysChanged(it)) } }
            }
            is ScanSetupIntent.PickKey -> dispatch(ScanSetupResult.KeyChosen(intent.keyId))
            ScanSetupIntent.PickWholeClass -> dispatch(ScanSetupResult.ScopeChosen(true))
            ScanSetupIntent.PickOneStudent -> dispatch(ScanSetupResult.ScopeChosen(false))
            is ScanSetupIntent.PickStudent -> dispatch(ScanSetupResult.StudentChosen(intent.studentId))
            ScanSetupIntent.Begin -> {
                val current = state.value
                val keyId = current.keyId
                if (current.step == ScanSetupStep.Ready && keyId != null) send(ScanSetupEffect.Started(if (current.wholeClass) null else current.studentId, keyId))
            }
        }
    }
}
