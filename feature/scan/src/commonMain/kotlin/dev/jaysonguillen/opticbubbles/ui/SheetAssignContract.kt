package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the screen that names sheets scanned without a student.

data class SheetAssignState(
    /** Limits the screen to one exam; null shows every unassigned sheet. */
    val keyFilter: Long? = null,
    val students: List<Student> = emptyList(),
    val results: List<ScanResult> = emptyList(),
    /** The name of the exam the "who has no score yet" panel is about. */
    val panelKeyName: String? = null,
    /** The sheet a student is being chosen for, while the picker is open. */
    val choosing: ScanResult? = null,
    /** The photo of the name written on a sheet, once loaded, by the sheet's id. */
    val nameImages: Map<Long, ByteArray> = emptyMap(),
    val problem: String? = null,
) {
    val unassigned: List<ScanResult> get() = unassignedSheets(results, keyFilter)
    val panelKeyId: Long? get() = panelExamKeyId(keyFilter, unassigned)
    val missing: List<Student> get() = panelKeyId?.let { studentsWithoutScore(students, results, it) }.orEmpty()
}

sealed interface SheetAssignIntent {
    data object Start : SheetAssignIntent
    data class Choose(val sheet: ScanResult) : SheetAssignIntent
    data object CloseChooser : SheetAssignIntent
    /** The student picked in the open chooser gets the sheet being chosen for. */
    data class PickStudent(val student: Student) : SheetAssignIntent
    data class AddNewStudent(val name: String) : SheetAssignIntent
    data class Assign(val resultId: Long, val student: Student) : SheetAssignIntent
    data class Delete(val resultId: Long) : SheetAssignIntent
    data class LoadNameImage(val resultId: Long) : SheetAssignIntent
}

sealed interface SheetAssignResult {
    data class StudentsChanged(val students: List<Student>) : SheetAssignResult
    data class ResultsChanged(val results: List<ScanResult>) : SheetAssignResult
    data class PanelKeyNamed(val name: String?) : SheetAssignResult
    data class ChooserChanged(val sheet: ScanResult?) : SheetAssignResult
    class NameImageLoaded(val resultId: Long, val bytes: ByteArray) : SheetAssignResult
    data class Failed(val message: String) : SheetAssignResult
}

fun reduceSheetAssign(state: SheetAssignState, result: SheetAssignResult): SheetAssignState = when (result) {
    is SheetAssignResult.StudentsChanged -> state.copy(students = result.students)
    is SheetAssignResult.ResultsChanged -> state.copy(results = result.results)
    is SheetAssignResult.PanelKeyNamed -> state.copy(panelKeyName = result.name)
    is SheetAssignResult.ChooserChanged -> state.copy(choosing = result.sheet)
    is SheetAssignResult.NameImageLoaded -> state.copy(nameImages = state.nameImages + (result.resultId to result.bytes))
    is SheetAssignResult.Failed -> state.copy(problem = result.message)
}

class SheetAssignStore(
    private val classId: Long,
    keyFilter: Long?,
    private val observeStudents: ObserveSheetAssignStudents,
    private val observeResults: ObserveSheetAssignResults,
    private val loadKeyName: LoadSheetAssignKeyName,
    private val loadNameImage: LoadSheetNameImage,
    private val assignSheet: AssignSheetToStudent,
    private val assignToNewStudent: AssignSheetToNewStudent,
    private val deleteSheet: DeleteScannedSheet,
    scope: CoroutineScope,
    /** A computer has no camera, so a camera score is worded "Scan" there. */
    private val fromFiles: Boolean = false,
) : MviStore<SheetAssignState, SheetAssignIntent, SheetAssignResult, Nothing>(SheetAssignState(keyFilter = keyFilter), scope) {
    private var observing: Job? = null
    private var namedKeyId: Long? = null
    private var keyNameJob: Job? = null
    private val nameImagesAsked = mutableSetOf<Long>()

    override fun reduce(state: SheetAssignState, result: SheetAssignResult) = reduceSheetAssign(state, result)

    override fun onIntent(intent: SheetAssignIntent) {
        when (intent) {
            // Shown again after coming back: keep watching the same lists.
            SheetAssignIntent.Start -> if (observing == null) observing = scope.launch {
                launch { observeStudents(classId).collect { dispatch(SheetAssignResult.StudentsChanged(it)) } }
                launch {
                    observeResults(classId).collect {
                        dispatch(SheetAssignResult.ResultsChanged(it))
                        refreshPanelKeyName()
                    }
                }
            }
            is SheetAssignIntent.Choose -> dispatch(SheetAssignResult.ChooserChanged(intent.sheet))
            SheetAssignIntent.CloseChooser -> dispatch(SheetAssignResult.ChooserChanged(null))
            is SheetAssignIntent.PickStudent -> state.value.choosing?.let { sheet ->
                if (refuseTaken(sheet.keyId, intent.student)) return
                dispatch(SheetAssignResult.ChooserChanged(null))
                scope.launch { report(assignSheet(sheet.id, intent.student.id)) }
            }
            is SheetAssignIntent.AddNewStudent -> state.value.choosing?.let { sheet ->
                dispatch(SheetAssignResult.ChooserChanged(null))
                scope.launch { report(assignToNewStudent(classId, sheet.id, intent.name)) }
            }
            is SheetAssignIntent.Assign -> {
                val sheetKeyId = state.value.results.firstOrNull { it.id == intent.resultId }?.keyId
                if (sheetKeyId != null && refuseTaken(sheetKeyId, intent.student)) return
                scope.launch { report(assignSheet(intent.resultId, intent.student.id)) }
            }
            is SheetAssignIntent.Delete -> scope.launch { report(deleteSheet(intent.resultId)) }
            is SheetAssignIntent.LoadNameImage -> if (nameImagesAsked.add(intent.resultId)) scope.launch {
                val outcome = loadNameImage(intent.resultId)
                if (outcome is SchoolOutcome.Success) outcome.value?.let { dispatch(SheetAssignResult.NameImageLoaded(intent.resultId, it)) }
            }
        }
    }

    /** One score per student per exam: a student who already has one is refused here as well, whatever the picker showed. True when refused. */
    private fun refuseTaken(keyId: Long, student: Student): Boolean {
        val refusal = scanTakenRefusal(state.value.results, keyId, student.id, student.name, fromFiles) ?: return false
        dispatch(SheetAssignResult.Failed(refusal))
        return true
    }

    private fun report(outcome: SchoolOutcome<Unit>) {
        if (outcome is SchoolOutcome.Failure) dispatch(SheetAssignResult.Failed(outcome.message))
    }

    /** The panel names one exam; fetch its name when that exam changes, and clear it while there is none. */
    private fun refreshPanelKeyName() {
        val keyId = state.value.panelKeyId
        if (keyId == namedKeyId) return
        namedKeyId = keyId
        keyNameJob?.cancel()
        dispatch(SheetAssignResult.PanelKeyNamed(null))
        if (keyId != null) keyNameJob = scope.launch {
            (loadKeyName(keyId) as? SchoolOutcome.Success)?.let { dispatch(SheetAssignResult.PanelKeyNamed(it.value)) }
        }
    }
}
