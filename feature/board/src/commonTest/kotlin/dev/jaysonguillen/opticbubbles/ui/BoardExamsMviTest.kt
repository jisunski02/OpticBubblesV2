package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardSummary
import dev.jaysonguillen.opticbubbles.data.KIND_BOARD
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class BoardExamsMviTest {
    private fun exam(id: Long, kind: String = KIND_BOARD) = SubjectSummary(id, "Exam $id", "", students = 2, keys = 1, scans = 3, classes = 1, kind = kind)
    private fun summary() = BoardSummary(2, 1, 1, 0, 0, 0, 1, 100.0, 80.0, emptyList())

    private class FakeBoardExams(initial: List<SubjectSummary>) : BoardExamsRepository {
        val subjects = MutableStateFlow(initial)
        val calls = mutableListOf<String>()
        override fun subjects(): Flow<List<SubjectSummary>> = subjects
        override fun summaryOf(subjectId: Long): Flow<BoardSummary> = MutableStateFlow(BoardSummary(2, 1, 1, 0, 0, 0, 1, 100.0, 80.0, emptyList()))
        override suspend fun rename(exam: SubjectSummary, name: String) { calls += "rename ${exam.id} $name" }
        override suspend fun delete(subjectId: Long) { calls += "delete $subjectId" }
    }

    private fun store(fake: FakeBoardExams, scope: kotlinx.coroutines.CoroutineScope) =
        BoardExamsStore(ObserveBoardExams(fake), ObserveBoardExamSummary(fake), RenameBoardExam(fake), DeleteBoardExam(fake), scope)

    @Test fun onlyBoardExamsAreListedAndWordingIsKept() {
        assertEquals(listOf(1L), boardExamsAmong(listOf(exam(1), exam(2, kind = "class"))).map { it.id })
        assertEquals("This also deletes its 1 part, 2 examinees and 3 saved scores. This can't be undone.", boardExamDeleteWarning(exam(1)))
        assertEquals("—", boardPassRateLabel(null))
        assertEquals("75%", boardPassRateLabel(75.0))
    }

    @Test fun theReducerDropsSummariesOfExamsThatWentAway() {
        var state = reduceBoardExams(BoardExamsState(), BoardExamsResult.ExamsLoaded(listOf(exam(1), exam(2))))
        state = reduceBoardExams(state, BoardExamsResult.SummaryLoaded(1, summary()))
        state = reduceBoardExams(state, BoardExamsResult.SummaryLoaded(2, summary()))
        state = reduceBoardExams(state, BoardExamsResult.ExamsLoaded(listOf(exam(2))))
        assertEquals(setOf(2L), state.summaries.keys)
        state = reduceBoardExams(state, BoardExamsResult.RenameAsked(exam(2)))
        assertEquals(exam(2), state.renaming)
        assertNull(reduceBoardExams(state, BoardExamsResult.Dismissed).renaming)
    }

    @Test fun theStoreLoadsRenamesAndDeletes() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeBoardExams(listOf(exam(1), exam(2, kind = "class")))
        val store = store(fake, backgroundScope)
        assertNull(store.state.value.exams)
        store.onIntent(BoardExamsIntent.Start)
        store.onIntent(BoardExamsIntent.Start)
        assertEquals(listOf(1L), store.state.value.exams?.map { it.id })
        assertEquals(setOf(1L), store.state.value.summaries.keys)

        store.onIntent(BoardExamsIntent.AskRename(exam(1)))
        store.onIntent(BoardExamsIntent.ConfirmRename("New"))
        assertNull(store.state.value.renaming)
        store.onIntent(BoardExamsIntent.AskDelete(exam(1)))
        store.onIntent(BoardExamsIntent.ConfirmDelete)
        assertNull(store.state.value.deleting)
        assertEquals(listOf("rename 1 New", "delete 1"), fake.calls)

        fake.subjects.value = listOf(exam(3))
        assertEquals(setOf(3L), store.state.value.summaries.keys)
    }
}
