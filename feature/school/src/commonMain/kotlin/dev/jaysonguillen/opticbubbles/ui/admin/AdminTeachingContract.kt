package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MVI for the Teaching screen: subjects, this year's classes, assigning teachers and adding students.

/** The box that is open over the screen, if any. */
sealed interface AdminTeachingDialog {
    data object NewSubject : AdminTeachingDialog
    data class NewClass(val subject: SubjectRef) : AdminTeachingDialog
    data class AddStudent(val schoolClass: ClassEntry) : AdminTeachingDialog

    /** [teacherIds] are the teachers ticked right now; they change as boxes are ticked, before the list is read again. */
    data class Teachers(val schoolClass: ClassEntry, val teacherIds: Set<String>) : AdminTeachingDialog
}

data class AdminTeachingState(
    val loading: Boolean = true,
    val snapshot: TeachingSnapshot? = null,
    val dialog: AdminTeachingDialog? = null,
    val problem: String? = null,
)

sealed interface AdminTeachingIntent {
    data object Start : AdminTeachingIntent
    data object AskNewSubject : AdminTeachingIntent
    data class AskNewClass(val subject: SubjectRef) : AdminTeachingIntent
    data class AskAddStudent(val schoolClass: ClassEntry) : AdminTeachingIntent
    data class AskTeachers(val schoolClass: ClassEntry) : AdminTeachingIntent
    data object Dismiss : AdminTeachingIntent
    data class CreateSubject(val name: String) : AdminTeachingIntent
    data class CreateClass(val subject: SubjectRef, val name: String) : AdminTeachingIntent
    data class AddStudent(val schoolClass: ClassEntry, val name: String, val studentNo: String) : AdminTeachingIntent
    data class ToggleTeacher(val teacherId: String, val teaches: Boolean) : AdminTeachingIntent

    /** Closing the teachers box reads the list again so the "Taught by" lines are current. */
    data object FinishTeachers : AdminTeachingIntent
}

sealed interface AdminTeachingResult {
    data class Loaded(val snapshot: TeachingSnapshot) : AdminTeachingResult
    data class Asked(val dialog: AdminTeachingDialog) : AdminTeachingResult
    data object Dismissed : AdminTeachingResult
    data class TeacherTicked(val teacherId: String, val teaches: Boolean) : AdminTeachingResult
    data object Saved : AdminTeachingResult
    data class Failed(val message: String) : AdminTeachingResult
}

fun reduceAdminTeaching(state: AdminTeachingState, result: AdminTeachingResult): AdminTeachingState = when (result) {
    is AdminTeachingResult.Loaded -> state.copy(loading = false, snapshot = result.snapshot, problem = null)
    is AdminTeachingResult.Asked -> state.copy(dialog = result.dialog)
    AdminTeachingResult.Dismissed -> state.copy(dialog = null)
    is AdminTeachingResult.TeacherTicked -> state.copy(dialog = (state.dialog as? AdminTeachingDialog.Teachers)?.let { teachers ->
        teachers.copy(teacherIds = if (result.teaches) teachers.teacherIds + result.teacherId else teachers.teacherIds - result.teacherId)
    } ?: state.dialog)
    AdminTeachingResult.Saved -> state.copy(problem = null)
    is AdminTeachingResult.Failed -> state.copy(loading = false, problem = result.message)
}

class AdminTeachingStore(
    private val loadTeaching: LoadTeaching,
    private val createSubject: CreateTeachingSubject,
    private val createClass: CreateTeachingClass,
    private val addStudent: AddTeachingStudent,
    private val changeTeacher: ChangeClassTeacher,
    scope: CoroutineScope,
) : MviStore<AdminTeachingState, AdminTeachingIntent, AdminTeachingResult, Nothing>(AdminTeachingState(), scope) {

    override fun reduce(state: AdminTeachingState, result: AdminTeachingResult) = reduceAdminTeaching(state, result)

    override fun onIntent(intent: AdminTeachingIntent) {
        when (intent) {
            AdminTeachingIntent.Start -> scope.launch { reload() }
            AdminTeachingIntent.AskNewSubject -> dispatch(AdminTeachingResult.Asked(AdminTeachingDialog.NewSubject))
            is AdminTeachingIntent.AskNewClass -> dispatch(AdminTeachingResult.Asked(AdminTeachingDialog.NewClass(intent.subject)))
            is AdminTeachingIntent.AskAddStudent -> dispatch(AdminTeachingResult.Asked(AdminTeachingDialog.AddStudent(intent.schoolClass)))
            is AdminTeachingIntent.AskTeachers -> dispatch(AdminTeachingResult.Asked(AdminTeachingDialog.Teachers(intent.schoolClass, intent.schoolClass.faculty.map { it.id }.toSet())))
            AdminTeachingIntent.Dismiss -> dispatch(AdminTeachingResult.Dismissed)
            is AdminTeachingIntent.CreateSubject -> {
                dispatch(AdminTeachingResult.Dismissed)
                scope.launch { afterChange(createSubject(intent.name), reloadAfter = true) }
            }
            is AdminTeachingIntent.CreateClass -> {
                val year = state.value.snapshot?.year ?: return
                dispatch(AdminTeachingResult.Dismissed)
                scope.launch { afterChange(createClass(intent.subject.id, intent.name, year.id), reloadAfter = true) }
            }
            is AdminTeachingIntent.AddStudent -> {
                dispatch(AdminTeachingResult.Dismissed)
                scope.launch { afterChange(addStudent(intent.schoolClass.id, intent.name, intent.studentNo), reloadAfter = false) }
            }
            is AdminTeachingIntent.ToggleTeacher -> {
                val schoolClass = (state.value.dialog as? AdminTeachingDialog.Teachers)?.schoolClass ?: return
                dispatch(AdminTeachingResult.TeacherTicked(intent.teacherId, intent.teaches))
                scope.launch {
                    val outcome = changeTeacher(schoolClass.id, intent.teacherId, intent.teaches)
                    // A refused change puts the box back to what the server still has.
                    if (outcome is SchoolOutcome.Failure) dispatch(AdminTeachingResult.TeacherTicked(intent.teacherId, !intent.teaches))
                    afterChange(outcome, reloadAfter = false)
                }
            }
            AdminTeachingIntent.FinishTeachers -> {
                dispatch(AdminTeachingResult.Dismissed)
                scope.launch { reload() }
            }
        }
    }

    private suspend fun afterChange(outcome: SchoolOutcome<Unit>, reloadAfter: Boolean) {
        when (outcome) {
            is SchoolOutcome.Success -> { dispatch(AdminTeachingResult.Saved); if (reloadAfter) reload() }
            is SchoolOutcome.Failure -> dispatch(AdminTeachingResult.Failed(outcome.message))
        }
    }

    private suspend fun reload() {
        when (val outcome = loadTeaching()) {
            is SchoolOutcome.Success -> dispatch(AdminTeachingResult.Loaded(outcome.value))
            is SchoolOutcome.Failure -> dispatch(AdminTeachingResult.Failed(outcome.message))
        }
    }
}
