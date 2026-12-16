package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the dialog shown over the camera that names each scanned sheet. It reads the same class list and scores as the naming screen.

data class NameSheetState(
    val students: List<Student> = emptyList(),
    val results: List<ScanResult> = emptyList(),
    val problem: String? = null,
)

sealed interface NameSheetIntent {
    data object Start : NameSheetIntent
    data class Pick(val student: Student) : NameSheetIntent
    data class AddNew(val name: String) : NameSheetIntent
}

sealed interface NameSheetResult {
    data class StudentsChanged(val students: List<Student>) : NameSheetResult
    data class ResultsChanged(val results: List<ScanResult>) : NameSheetResult
    data class Failed(val message: String) : NameSheetResult
}

sealed interface NameSheetEffect {
    /** A student was chosen (or just added): the sheet is theirs. */
    data class Chosen(val studentId: Long, val name: String) : NameSheetEffect
}

fun reduceNameSheet(state: NameSheetState, result: NameSheetResult): NameSheetState = when (result) {
    is NameSheetResult.StudentsChanged -> state.copy(students = result.students)
    is NameSheetResult.ResultsChanged -> state.copy(results = result.results)
    is NameSheetResult.Failed -> state.copy(problem = result.message)
}

class NameSheetStore(
    private val classId: Long,
    private val observeStudents: ObserveSheetAssignStudents,
    private val observeResults: ObserveSheetAssignResults,
    private val addStudent: AddSheetStudent,
    scope: CoroutineScope,
    /** The exam being scanned: a student who already has a score for it is refused. Null checks nothing. */
    private val keyId: Long? = null,
    private val fromFiles: Boolean = false,
) : MviStore<NameSheetState, NameSheetIntent, NameSheetResult, NameSheetEffect>(NameSheetState(), scope) {
    private var observing: Job? = null

    override fun reduce(state: NameSheetState, result: NameSheetResult) = reduceNameSheet(state, result)

    override fun onIntent(intent: NameSheetIntent) {
        when (intent) {
            NameSheetIntent.Start -> if (observing == null) observing = scope.launch {
                launch { observeStudents(classId).collect { dispatch(NameSheetResult.StudentsChanged(it)) } }
                launch { observeResults(classId).collect { dispatch(NameSheetResult.ResultsChanged(it)) } }
            }
            is NameSheetIntent.Pick -> {
                val refusal = keyId?.let { scanTakenRefusal(state.value.results, it, intent.student.id, intent.student.name, fromFiles) }
                if (refusal != null) dispatch(NameSheetResult.Failed(refusal)) else send(NameSheetEffect.Chosen(intent.student.id, intent.student.name))
            }
            is NameSheetIntent.AddNew -> scope.launch {
                when (val outcome = addStudent(classId, intent.name)) {
                    is SchoolOutcome.Success -> send(NameSheetEffect.Chosen(outcome.value, intent.name))
                    is SchoolOutcome.Failure -> dispatch(NameSheetResult.Failed(outcome.message))
                }
            }
        }
    }
}
