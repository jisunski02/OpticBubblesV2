package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for "Check exams": class, exam, and a whole class or one student, all on one page.

data class CheckExamsState(
    val classes: List<CheckExamsClass> = emptyList(),
    val loaded: Boolean = false,
    val classId: Long? = null,
    val students: List<Student> = emptyList(),
    val keys: List<AnswerKey> = emptyList(),
    val results: List<ScanResult> = emptyList(),
    val keyId: Long? = null,
    val wholeClass: Boolean = true,
    val studentId: Long? = null,
) {
    val chosenClass: CheckExamsClass? get() = classes.firstOrNull { it.classId == classId }
    val chosenKey: AnswerKey? get() = keys.firstOrNull { it.id == keyId }
    val studentScore: ScanResult? get() = if (keyId != null && studentId != null) latestScores(results, keyId)[studentId] else null
    val step: CheckExamsStep get() = checkExamsStep(classId, keyId, wholeClass, studentId, scanStudentAlreadyHasScore(studentScore))
}

sealed interface CheckExamsIntent {
    data object Start : CheckExamsIntent
    /** Opened from a class: start with that class chosen (as soon as the classes are known). */
    data class StartWith(val classId: Long) : CheckExamsIntent
    data class PickClass(val classId: Long) : CheckExamsIntent
    data class PickKey(val keyId: Long) : CheckExamsIntent
    data object PickWholeClass : CheckExamsIntent
    data object PickOneStudent : CheckExamsIntent
    data class PickStudent(val studentId: Long) : CheckExamsIntent
    data object Begin : CheckExamsIntent
}

sealed interface CheckExamsResult {
    data class ClassesChanged(val classes: List<CheckExamsClass>) : CheckExamsResult
    data class StudentsChanged(val students: List<Student>) : CheckExamsResult
    data class KeysChanged(val keys: List<AnswerKey>) : CheckExamsResult
    data class ResultsChanged(val results: List<ScanResult>) : CheckExamsResult
    data class ClassChosen(val classId: Long) : CheckExamsResult
    data class KeyChosen(val keyId: Long) : CheckExamsResult
    data class ScopeChosen(val wholeClass: Boolean) : CheckExamsResult
    data class StudentChosen(val studentId: Long) : CheckExamsResult
}

sealed interface CheckExamsEffect {
    /** Open the camera or the file picker; [studentId] is null for a whole-class batch. */
    data class Started(val subjectId: Long, val classId: Long, val studentId: Long?, val keyId: Long) : CheckExamsEffect
}

fun reduceCheckExams(state: CheckExamsState, result: CheckExamsResult): CheckExamsState = when (result) {
    is CheckExamsResult.ClassesChanged -> state.copy(classes = result.classes, loaded = true)
    is CheckExamsResult.StudentsChanged -> state.copy(students = result.students)
    is CheckExamsResult.KeysChanged -> state.copy(keys = result.keys)
    is CheckExamsResult.ResultsChanged -> state.copy(results = result.results)
    // A new class has its own exams and students, so what was chosen for the old one is dropped.
    is CheckExamsResult.ClassChosen ->
        if (state.classId == result.classId) state
        else state.copy(classId = result.classId, keyId = null, studentId = null, wholeClass = true, students = emptyList(), keys = emptyList(), results = emptyList())
    is CheckExamsResult.KeyChosen -> state.copy(keyId = result.keyId)
    is CheckExamsResult.ScopeChosen -> state.copy(wholeClass = result.wholeClass)
    is CheckExamsResult.StudentChosen -> state.copy(studentId = result.studentId)
}

class CheckExamsStore(
    private val observeClasses: ObserveCheckExamsClasses,
    private val observeStudents: ObserveCheckExamsStudents,
    private val observeKeys: ObserveCheckExamsKeys,
    private val observeResults: ObserveCheckExamsResults,
    scope: CoroutineScope,
) : MviStore<CheckExamsState, CheckExamsIntent, CheckExamsResult, CheckExamsEffect>(CheckExamsState(), scope) {
    private var observingClasses: Job? = null
    private var observingClass: Job? = null
    private var wantedClassId: Long? = null

    override fun reduce(state: CheckExamsState, result: CheckExamsResult) = reduceCheckExams(state, result)

    override fun onIntent(intent: CheckExamsIntent) {
        when (intent) {
            CheckExamsIntent.Start -> if (observingClasses == null) observingClasses = scope.launch {
                observeClasses().collect { classes ->
                    dispatch(CheckExamsResult.ClassesChanged(classes))
                    wantedClassId?.let { wanted -> if (classes.any { it.classId == wanted }) { wantedClassId = null; onIntent(CheckExamsIntent.PickClass(wanted)) } }
                    // With a single class there is nothing to choose.
                    if (state.value.classId == null && classes.size == 1) onIntent(CheckExamsIntent.PickClass(classes.single().classId))
                }
            }
            is CheckExamsIntent.StartWith -> {
                if (state.value.classes.any { it.classId == intent.classId }) onIntent(CheckExamsIntent.PickClass(intent.classId)) else wantedClassId = intent.classId
            }
            is CheckExamsIntent.PickClass -> {
                val chosen = state.value.classes.firstOrNull { it.classId == intent.classId } ?: return
                if (state.value.classId == chosen.classId && observingClass != null) return
                dispatch(CheckExamsResult.ClassChosen(chosen.classId))
                observingClass?.cancel()
                observingClass = scope.launch {
                    launch { observeStudents(chosen.classId).collect { dispatch(CheckExamsResult.StudentsChanged(it)) } }
                    launch { observeKeys(chosen.subjectId).collect { dispatch(CheckExamsResult.KeysChanged(it)) } }
                    launch { observeResults(chosen.classId).collect { dispatch(CheckExamsResult.ResultsChanged(it)) } }
                }
            }
            is CheckExamsIntent.PickKey -> dispatch(CheckExamsResult.KeyChosen(intent.keyId))
            CheckExamsIntent.PickWholeClass -> dispatch(CheckExamsResult.ScopeChosen(true))
            CheckExamsIntent.PickOneStudent -> dispatch(CheckExamsResult.ScopeChosen(false))
            is CheckExamsIntent.PickStudent -> dispatch(CheckExamsResult.StudentChosen(intent.studentId))
            CheckExamsIntent.Begin -> {
                val current = state.value
                val chosen = current.chosenClass
                val keyId = current.keyId
                if (current.step == CheckExamsStep.Ready && chosen != null && keyId != null) {
                    send(CheckExamsEffect.Started(chosen.subjectId, chosen.classId, if (current.wholeClass) null else current.studentId, keyId))
                }
            }
        }
    }
}
