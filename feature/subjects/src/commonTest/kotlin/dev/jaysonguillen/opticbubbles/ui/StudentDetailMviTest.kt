package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** One student's progress screen: the mark note, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class StudentDetailMviTest {
    private fun result(id: Long, studentId: Long, score: Int, mark: Int) = ScanResult(id, studentId, "S", 1, "Quiz $id", score, 10, "", id, passingMark = mark)

    private class FakeStudentResults(val results: MutableStateFlow<List<ScanResult>>) : StudentDetailRepository {
        override fun results(classId: Long) = results
    }

    @Test
    fun theMarkNoteNamesTheOneMarkOrSaysTheyDiffer() {
        val same = StudentDetailState(1, listOf(result(1, 1, 8, 75), result(2, 1, 9, 75))).progress.points
        assertEquals("Passing mark 75%", studentDetailMarkNote(same, 50))
        val differing = StudentDetailState(1, listOf(result(1, 1, 8, 60), result(2, 1, 9, 75))).progress.points
        assertEquals("Passing marks differ by exam (60%, 75%); the dashed line is the latest exam's", studentDetailMarkNote(differing, 50))
        assertEquals(75, studentDetailLatestMark(differing, 50))
        assertEquals("Passing mark 50%", studentDetailMarkNote(emptyList(), 50))
    }

    @Test
    fun theReducerBuildsTheProgressOfOnlyThisStudent() {
        val state = reduceStudentDetail(StudentDetailState(1), StudentDetailResult.Loaded(listOf(result(1, 1, 8, 75), result(2, 2, 3, 75))))
        assertEquals(1, state.progress.points.size)
        assertEquals(1L, state.progress.points.single().result.id)
    }

    @Test
    fun startFollowsTheResults() = runTest(UnconfinedTestDispatcher()) {
        val flow = MutableStateFlow(listOf<ScanResult>())
        val store = StudentDetailStore(10, 1, ObserveStudentResults(FakeStudentResults(flow)), backgroundScope)
        store.onIntent(StudentDetailIntent.Start)
        assertEquals(0, store.state.value.progress.points.size)
        flow.value = listOf(result(1, 1, 8, 75))
        assertEquals(1, store.state.value.progress.points.size)
    }
}
