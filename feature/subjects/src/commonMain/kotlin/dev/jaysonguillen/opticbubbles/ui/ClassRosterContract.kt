package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ClassOption
import dev.jaysonguillen.opticbubbles.data.ExamineeEntry
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.data.StudentSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for a class's screen: its students (or a board exam's examinees) and their scores.

sealed interface ClassRosterDialog {
    data object AddingStudent : ClassRosterDialog
    data class RenamingStudent(val student: Student) : ClassRosterDialog
    data object SettingMark : ClassRosterDialog
    data object PickingExam : ClassRosterDialog
    data object Pasting : ClassRosterDialog
    /** [newCounts] is how many students each other class would add, read when the box was opened. */
    data class Copying(val newCounts: Map<Long, Int>) : ClassRosterDialog
}

data class ClassRosterState(
    val classId: Long = 0,
    val content: ClassRosterContent = ClassRosterContent(),
    /** Students and scores whose delete waits a few seconds behind an Undo: hidden at once, really deleted when the time is up. */
    val hiddenStudentIds: Set<Long> = emptySet(),
    val hiddenResultIds: Set<Long> = emptySet(),
    val query: String = "",
    /** Which exam (answer key) the Scores tab is narrowed to; null shows every exam. Kept across tab switches. */
    val examFilter: Long? = null,
    val dialog: ClassRosterDialog? = null,
    /** A line to show once in the snackbar: what a paste or copy added, or why a write was refused. */
    val notice: String? = null,
) {
    val students: List<Student> = classRosterVisibleStudents(content.students, hiddenStudentIds)
    val keys: List<AnswerKey> = content.keys
    val results: List<ScanResult> = classRosterVisibleResults(content.results, hiddenResultIds, hiddenStudentIds)
    val otherClasses: List<ClassOption> = classRosterCopySources(content.classOptions, classId)
    val unassignedCount: Int = results.count { !it.isAssigned }
    val shownStudents: List<Student> = classRosterSearch(students, query)
    val canScan: Boolean = classRosterCanScan(keys.isNotEmpty(), students.isNotEmpty())
    val scanBlockedReason: String = classRosterScanBlockedReason(keys.isNotEmpty(), students.isNotEmpty())
    val activeExam: Long? = classRosterActiveExam(examFilter, results)
    val shownResults: List<ScanResult> = if (activeExam == null) results else results.filter { it.keyId == activeExam }
    val exams: List<ClassRosterExam> = classRosterExams(results)
    val analysisKeyId: Long? = classRosterAnalysisKeyId(activeExam, exams)
    /** The exam in view, which says what passing mark applies and where it was set. */
    val viewKey: AnswerKey? = keys.firstOrNull { it.id == analysisKeyId }
}

sealed interface ClassRosterIntent {
    data object Start : ClassRosterIntent
    data class Search(val query: String) : ClassRosterIntent
    data class PickExam(val keyId: Long?) : ClassRosterIntent
    data class SortBy(val sort: StudentSort) : ClassRosterIntent
    data class HideStudent(val studentId: Long) : ClassRosterIntent
    data class RestoreStudent(val studentId: Long) : ClassRosterIntent
    data class DeleteStudent(val studentId: Long) : ClassRosterIntent
    data class HideResult(val resultId: Long) : ClassRosterIntent
    data class RestoreResult(val resultId: Long) : ClassRosterIntent
    data class DeleteResult(val resultId: Long) : ClassRosterIntent
    data object AskAddStudent : ClassRosterIntent
    data class AskRenameStudent(val student: Student) : ClassRosterIntent
    data object AskSetMark : ClassRosterIntent
    data object AskPickExam : ClassRosterIntent
    data object AskPaste : ClassRosterIntent
    data object AskCopy : ClassRosterIntent
    data object Dismiss : ClassRosterIntent
    data class AddStudent(val name: String) : ClassRosterIntent
    data class AddExaminee(val number: String, val name: String) : ClassRosterIntent
    data class RenameStudent(val student: Student, val name: String) : ClassRosterIntent
    data class SaveMark(val keyId: Long, val percent: Int?) : ClassRosterIntent
    data class PasteStudents(val names: List<String>) : ClassRosterIntent
    data class PasteExaminees(val entries: List<ExamineeEntry>) : ClassRosterIntent
    data class CopyFrom(val source: ClassOption) : ClassRosterIntent
    data object NoticeShown : ClassRosterIntent
}

sealed interface ClassRosterResult {
    data class Loaded(val content: ClassRosterContent) : ClassRosterResult
    data class Searched(val query: String) : ClassRosterResult
    data class ExamPicked(val keyId: Long?) : ClassRosterResult
    data class StudentHidden(val studentId: Long) : ClassRosterResult
    data class StudentRestored(val studentId: Long) : ClassRosterResult
    data class ResultHidden(val resultId: Long) : ClassRosterResult
    data class ResultRestored(val resultId: Long) : ClassRosterResult
    data class Asked(val dialog: ClassRosterDialog) : ClassRosterResult
    data object Dismissed : ClassRosterResult
    data class Noticed(val message: String) : ClassRosterResult
    data object NoticeCleared : ClassRosterResult
}

fun reduceClassRoster(state: ClassRosterState, result: ClassRosterResult): ClassRosterState = when (result) {
    is ClassRosterResult.Loaded -> state.copy(content = result.content)
    is ClassRosterResult.Searched -> state.copy(query = result.query)
    is ClassRosterResult.ExamPicked -> state.copy(examFilter = result.keyId)
    is ClassRosterResult.StudentHidden -> state.copy(hiddenStudentIds = state.hiddenStudentIds + result.studentId)
    is ClassRosterResult.StudentRestored -> state.copy(hiddenStudentIds = state.hiddenStudentIds - result.studentId)
    is ClassRosterResult.ResultHidden -> state.copy(hiddenResultIds = state.hiddenResultIds + result.resultId)
    is ClassRosterResult.ResultRestored -> state.copy(hiddenResultIds = state.hiddenResultIds - result.resultId)
    is ClassRosterResult.Asked -> state.copy(dialog = result.dialog)
    ClassRosterResult.Dismissed -> state.copy(dialog = null)
    is ClassRosterResult.Noticed -> state.copy(notice = result.message)
    ClassRosterResult.NoticeCleared -> state.copy(notice = null)
}

class ClassRosterStore(
    private val subjectId: Long,
    private val classId: Long,
    private val observeRoster: ObserveClassRoster,
    private val setSort: SetRosterStudentSort,
    private val addStudent: AddRosterStudent,
    private val renameStudent: RenameRosterStudent,
    private val deleteStudent: DeleteRosterStudent,
    private val deleteResult: DeleteRosterResult,
    private val setKeyMark: SetRosterKeyPassingMark,
    private val pasteStudents: PasteRosterStudents,
    private val pasteExaminees: PasteRosterExaminees,
    private val countNewStudents: CountNewRosterStudents,
    private val copyStudents: CopyRosterStudents,
    scope: CoroutineScope,
) : MviStore<ClassRosterState, ClassRosterIntent, ClassRosterResult, Nothing>(ClassRosterState(classId = classId), scope) {
    private var observing: Job? = null

    override fun reduce(state: ClassRosterState, result: ClassRosterResult) = reduceClassRoster(state, result)

    override fun onIntent(intent: ClassRosterIntent) {
        when (intent) {
            // Shown again after another screen was on top: already watching, so the list, the search and the opened exam stay as they were.
            ClassRosterIntent.Start -> if (observing == null) observing = scope.launch { observeRoster(subjectId, classId).collect { content -> dispatch(ClassRosterResult.Loaded(content)) } }
            is ClassRosterIntent.Search -> dispatch(ClassRosterResult.Searched(intent.query))
            is ClassRosterIntent.PickExam -> dispatch(ClassRosterResult.ExamPicked(intent.keyId))
            is ClassRosterIntent.SortBy -> scope.launch { report(setSort(intent.sort)) }
            is ClassRosterIntent.HideStudent -> dispatch(ClassRosterResult.StudentHidden(intent.studentId))
            is ClassRosterIntent.RestoreStudent -> dispatch(ClassRosterResult.StudentRestored(intent.studentId))
            is ClassRosterIntent.DeleteStudent -> scope.launch { report(deleteStudent(intent.studentId)) }
            is ClassRosterIntent.HideResult -> dispatch(ClassRosterResult.ResultHidden(intent.resultId))
            is ClassRosterIntent.RestoreResult -> dispatch(ClassRosterResult.ResultRestored(intent.resultId))
            is ClassRosterIntent.DeleteResult -> scope.launch { report(deleteResult(intent.resultId)) }
            ClassRosterIntent.AskAddStudent -> dispatch(ClassRosterResult.Asked(ClassRosterDialog.AddingStudent))
            is ClassRosterIntent.AskRenameStudent -> dispatch(ClassRosterResult.Asked(ClassRosterDialog.RenamingStudent(intent.student)))
            ClassRosterIntent.AskSetMark -> dispatch(ClassRosterResult.Asked(ClassRosterDialog.SettingMark))
            ClassRosterIntent.AskPickExam -> dispatch(ClassRosterResult.Asked(ClassRosterDialog.PickingExam))
            ClassRosterIntent.AskPaste -> dispatch(ClassRosterResult.Asked(ClassRosterDialog.Pasting))
            ClassRosterIntent.AskCopy -> scope.launch {
                when (val outcome = countNewStudents(state.value.otherClasses, classId)) {
                    is SchoolOutcome.Success -> dispatch(ClassRosterResult.Asked(ClassRosterDialog.Copying(outcome.value)))
                    is SchoolOutcome.Failure -> dispatch(ClassRosterResult.Noticed(outcome.message))
                }
            }
            ClassRosterIntent.Dismiss -> dispatch(ClassRosterResult.Dismissed)
            is ClassRosterIntent.AddStudent -> { dispatch(ClassRosterResult.Dismissed); scope.launch { report(addStudent(classId, intent.name)) } }
            is ClassRosterIntent.AddExaminee -> { dispatch(ClassRosterResult.Dismissed); scope.launch { report(addStudent(classId, intent.name, intent.number)) } }
            is ClassRosterIntent.RenameStudent -> { dispatch(ClassRosterResult.Dismissed); scope.launch { report(renameStudent(intent.student.id, intent.name)) } }
            is ClassRosterIntent.SaveMark -> { dispatch(ClassRosterResult.Dismissed); scope.launch { report(setKeyMark(intent.keyId, intent.percent)) } }
            is ClassRosterIntent.PasteStudents -> {
                dispatch(ClassRosterResult.Dismissed)
                scope.launch { say(pasteStudents(classId, intent.names)) { added -> classRosterAddedMessage(added, "student") } }
            }
            is ClassRosterIntent.PasteExaminees -> {
                dispatch(ClassRosterResult.Dismissed)
                scope.launch { say(pasteExaminees(classId, intent.entries)) { added -> classRosterAddedMessage(added, "examinee") } }
            }
            is ClassRosterIntent.CopyFrom -> {
                dispatch(ClassRosterResult.Dismissed)
                scope.launch { say(copyStudents(intent.source.id, classId)) { added -> classRosterCopiedMessage(added, intent.source.label) } }
            }
            ClassRosterIntent.NoticeShown -> dispatch(ClassRosterResult.NoticeCleared)
        }
    }

    private fun report(outcome: SchoolOutcome<Unit>) {
        if (outcome is SchoolOutcome.Failure) dispatch(ClassRosterResult.Noticed(outcome.message))
    }

    private fun say(outcome: SchoolOutcome<Int>, message: (Int) -> String) {
        dispatch(ClassRosterResult.Noticed(when (outcome) {
            is SchoolOutcome.Success -> message(outcome.value)
            is SchoolOutcome.Failure -> outcome.message
        }))
    }
}
