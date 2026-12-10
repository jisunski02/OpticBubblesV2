package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.StudentProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for one student's progress screen.

data class StudentDetailState(
    val studentId: Long = 0,
    val results: List<ScanResult> = emptyList(),
) {
    val progress: StudentProgress = StudentProgress.build(studentId, results)
}

sealed interface StudentDetailIntent {
    data object Start : StudentDetailIntent
}

sealed interface StudentDetailResult {
    data class Loaded(val results: List<ScanResult>) : StudentDetailResult
}

fun reduceStudentDetail(state: StudentDetailState, result: StudentDetailResult): StudentDetailState = when (result) {
    is StudentDetailResult.Loaded -> state.copy(results = result.results)
}

class StudentDetailStore(
    private val classId: Long,
    studentId: Long,
    private val observeResults: ObserveStudentResults,
    scope: CoroutineScope,
) : MviStore<StudentDetailState, StudentDetailIntent, StudentDetailResult, Nothing>(StudentDetailState(studentId), scope) {
    private var observing: Job? = null

    override fun reduce(state: StudentDetailState, result: StudentDetailResult) = reduceStudentDetail(state, result)

    override fun onIntent(intent: StudentDetailIntent) {
        when (intent) {
            StudentDetailIntent.Start -> if (observing == null) observing = scope.launch { observeResults(classId).collect { results -> dispatch(StudentDetailResult.Loaded(results)) } }
        }
    }
}
