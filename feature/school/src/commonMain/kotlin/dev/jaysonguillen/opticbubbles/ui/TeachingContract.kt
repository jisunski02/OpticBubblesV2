package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Teaching screen: subjects, this year's classes, assigning teachers and adding students.

/** The box that is open over the screen, if any. */
sealed interface TeachingDialog {
    data object NewSubject : TeachingDialog
    data class NewClass(val subject: SubjectRef) : TeachingDialog
    data class AddStudent(val schoolClass: ClassEntry) : TeachingDialog

    /** [teacherIds] are the teachers ticked right now; they change as boxes are ticked, before the list is read again. */
    data class Teachers(val schoolClass: ClassEntry, val teacherIds: Set<String>) : TeachingDialog
}

data class TeachingState(
    val loading: Boolean = true,
    val snapshot: TeachingSnapshot? = null,
    val dialog: TeachingDialog? = null,
    val problem: String? = null,
)

sealed interface TeachingIntent {
    data object Start : TeachingIntent
    data object AskNewSubject : TeachingIntent
    data class AskNewClass(val subject: SubjectRef) : TeachingIntent
    data class AskAddStudent(val schoolClass: ClassEntry) : TeachingIntent
    data class AskTeachers(val schoolClass: ClassEntry) : TeachingIntent
    data object Dismiss : TeachingIntent
    data class CreateSubject(val name: String) : TeachingIntent
    data class CreateClass(val subject: SubjectRef, val name: String) : TeachingIntent
    data class AddStudent(val schoolClass: ClassEntry, val name: String, val studentNo: String) : TeachingIntent
    data class ToggleTeacher(val teacherId: String, val teaches: Boolean) : TeachingIntent

    /** Closing the teachers box reads the list again so the "Taught by" lines are current. */
    data object FinishTeachers : TeachingIntent
}

sealed interface TeachingResult {
    data class Loaded(val snapshot: TeachingSnapshot) : TeachingResult
    data class Asked(val dialog: TeachingDialog) : TeachingResult
    data object Dismissed : TeachingResult
    data class TeacherTicked(val teacherId: String, val teaches: Boolean) : TeachingResult
    data object Saved : TeachingResult
    data class Failed(val message: String) : TeachingResult
}

fun reduceTeaching(state: TeachingState, result: TeachingResult): TeachingState = when (result) {
    is TeachingResult.Loaded -> state.copy(loading = false, snapshot = result.snapshot, problem = null)
    is TeachingResult.Asked -> state.copy(dialog = result.dialog)
    TeachingResult.Dismissed -> state.copy(dialog = null)
    is TeachingResult.TeacherTicked -> state.copy(dialog = (state.dialog as? TeachingDialog.Teachers)?.let { teachers ->
        teachers.copy(teacherIds = if (result.teaches) teachers.teacherIds + result.teacherId else teachers.teacherIds - result.teacherId)
    } ?: state.dialog)
    TeachingResult.Saved -> state.copy(problem = null)
    is TeachingResult.Failed -> state.copy(loading = false, problem = result.message)
}

class TeachingStore(
    private val loadTeaching: LoadTeaching,
    private val createSubject: CreateTeachingSubject,
    private val createClass: CreateTeachingClass,
    private val addStudent: AddTeachingStudent,
    private val changeTeacher: ChangeClassTeacher,
    scope: CoroutineScope,
) : MviStore<TeachingState, TeachingIntent, TeachingResult, Nothing>(TeachingState(), scope) {

    override fun reduce(state: TeachingState, result: TeachingResult) = reduceTeaching(state, result)

    override fun onIntent(intent: TeachingIntent) {
        when (intent) {
            TeachingIntent.Start -> scope.launch { reload() }
            TeachingIntent.AskNewSubject -> dispatch(TeachingResult.Asked(TeachingDialog.NewSubject))
            is TeachingIntent.AskNewClass -> dispatch(TeachingResult.Asked(TeachingDialog.NewClass(intent.subject)))
            is TeachingIntent.AskAddStudent -> dispatch(TeachingResult.Asked(TeachingDialog.AddStudent(intent.schoolClass)))
            is TeachingIntent.AskTeachers -> dispatch(TeachingResult.Asked(TeachingDialog.Teachers(intent.schoolClass, intent.schoolClass.faculty.map { it.id }.toSet())))
            TeachingIntent.Dismiss -> dispatch(TeachingResult.Dismissed)
            is TeachingIntent.CreateSubject -> {
                dispatch(TeachingResult.Dismissed)
                scope.launch { afterChange(createSubject(intent.name), reloadAfter = true) }
            }
            is TeachingIntent.CreateClass -> {
                val year = state.value.snapshot?.year ?: return
                dispatch(TeachingResult.Dismissed)
                scope.launch { afterChange(createClass(intent.subject.id, intent.name, year.id), reloadAfter = true) }
            }
            is TeachingIntent.AddStudent -> {
                dispatch(TeachingResult.Dismissed)
                scope.launch { afterChange(addStudent(intent.schoolClass.id, intent.name, intent.studentNo), reloadAfter = false) }
            }
            is TeachingIntent.ToggleTeacher -> {
                val schoolClass = (state.value.dialog as? TeachingDialog.Teachers)?.schoolClass ?: return
                dispatch(TeachingResult.TeacherTicked(intent.teacherId, intent.teaches))
                scope.launch {
                    val outcome = changeTeacher(schoolClass.id, intent.teacherId, intent.teaches)
                    // A refused change puts the box back to what the server still has.
                    if (outcome is SchoolOutcome.Failure) dispatch(TeachingResult.TeacherTicked(intent.teacherId, !intent.teaches))
                    afterChange(outcome, reloadAfter = false)
                }
            }
            TeachingIntent.FinishTeachers -> {
                dispatch(TeachingResult.Dismissed)
                scope.launch { reload() }
            }
        }
    }

    private suspend fun afterChange(outcome: SchoolOutcome<Unit>, reloadAfter: Boolean) {
        when (outcome) {
            is SchoolOutcome.Success -> { dispatch(TeachingResult.Saved); if (reloadAfter) reload() }
            is SchoolOutcome.Failure -> dispatch(TeachingResult.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadTeaching()) {
            is SchoolOutcome.Success -> dispatch(TeachingResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(TeachingResult.Failed(outcome.message))
        }
    }
}
