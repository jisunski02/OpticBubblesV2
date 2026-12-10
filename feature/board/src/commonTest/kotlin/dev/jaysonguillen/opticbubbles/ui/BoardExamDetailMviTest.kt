package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BoardExamDetailMviTest {
    private val math = BoardPart(1, "Math", 1, 50, 20)
    private val batch = ClassSummary(3, 1, "Room 1", 3, 2)
    private val ana = Student(1, 1, "Ana", classId = 3, examineeNo = "A-1")
    private val ben = Student(2, 1, "Ben", classId = 3, examineeNo = "B-2")
    private val cara = Student(3, 1, "Cara", classId = 3)
    private fun scan(studentId: Long, score: Int) = ScanResult(studentId, studentId, "s", 1, "k", score, 100, "", 0)
    private fun key(id: Long, weight: Int) = AnswerKey(id, 1, "Key $id", SheetSpec(20, 4), "A".repeat(20), weight = weight)

    private fun data() = BoardExamDetailData(
        rule = BoardRule(75, 50), parts = listOf(math), keys = listOf(key(1, 1)), students = listOf(ana, ben, cara),
        batches = listOf(batch), results = listOf(scan(1, 90), scan(2, 40)),
    )

    private class FakeDetail(val data: BoardExamDetailData) : BoardExamDetailRepository {
        val calls = mutableListOf<String>()
        override fun rule(subjectId: Long): Flow<BoardRule> = MutableStateFlow(data.rule)
        override fun parts(subjectId: Long): Flow<List<BoardPart>> = MutableStateFlow(data.parts)
        override fun keys(subjectId: Long): Flow<List<AnswerKey>> = MutableStateFlow(data.keys)
        override fun students(subjectId: Long): Flow<List<Student>> = MutableStateFlow(data.students)
        override fun batches(subjectId: Long): Flow<List<ClassSummary>> = MutableStateFlow(data.batches)
        override fun results(subjectId: Long): Flow<List<ScanResult>> = MutableStateFlow(data.results)
        override suspend fun setRule(subjectId: Long, rule: BoardRule) { calls += "rule $subjectId $rule" }
        override suspend fun setPartWeight(keyId: Long, weight: Int) { calls += "weight $keyId $weight" }
        override suspend fun addBatch(subjectId: Long, name: String) { calls += "add $subjectId $name" }
        override suspend fun renameBatch(batchId: Long, name: String) { calls += "rename $batchId $name" }
        override suspend fun deleteBatch(batchId: Long) { calls += "deleteBatch $batchId" }
        override suspend fun deletePart(keyId: Long) { calls += "deletePart $keyId" }
    }

    private fun store(fake: FakeDetail, scope: kotlinx.coroutines.CoroutineScope) = BoardExamDetailStore(
        1, ObserveBoardExamDetail(fake), ChangeBoardRule(fake), ChangeBoardPartWeight(fake), MakeBoardWeightsEqual(fake),
        AddBoardBatch(fake), RenameBoardBatch(fake), DeleteBoardBatch(fake), DeleteBoardPart(fake), scope,
    )

    @Test fun ranksCountOnlyCompleteResultsAndFiltersNarrowTheList() {
        val view = boardExamResultsOf(data())
        assertEquals(mapOf(1L to 1, 2L to 2, 3L to null), view.ranks)
        val outcomes = view.outcomes
        assertEquals(listOf("Ana"), boardShownExaminees(outcomes, BoardExamResultFilter.PASSED, -1, "", BoardExamResultSort.RANK).map { it.student.name })
        assertEquals(listOf("Ben"), boardShownExaminees(outcomes, BoardExamResultFilter.FAILED, -1, "", BoardExamResultSort.RANK).map { it.student.name })
        assertEquals(listOf("Cara"), boardShownExaminees(outcomes, BoardExamResultFilter.INCOMPLETE, -1, "", BoardExamResultSort.RANK).map { it.student.name })
        assertEquals(listOf("Ana"), boardShownExaminees(outcomes, BoardExamResultFilter.ALL, 9, "", BoardExamResultSort.RANK).map { it.student.name })
        assertEquals(listOf("Ben"), boardShownExaminees(outcomes, BoardExamResultFilter.ALL, -1, "b-2", BoardExamResultSort.RANK).map { it.student.name })
        assertEquals(listOf("Ana", "Ben", "Cara"), boardShownExaminees(outcomes, BoardExamResultFilter.ALL, -1, "", BoardExamResultSort.NAME).map { it.student.name })
        assertEquals(BoardStatus.INCOMPLETE, outcomes.last().status)
    }

    @Test fun weightsStayBetweenOneAndAThousand() {
        assertEquals(1, boardWeightAfter(1, -1))
        assertEquals(1000, boardWeightAfter(1000, 1))
        assertEquals(6, boardWeightAfter(5, 1))
    }

    @Test fun theReducerDropsTheBandWithAFilterAndTheFilterWithABand() {
        var state = reduceBoardExamDetail(BoardExamDetailState(), BoardExamDetailResult.FilterPicked(BoardExamResultFilter.FAILED))
        state = reduceBoardExamDetail(state, BoardExamDetailResult.BandPicked(7))
        assertEquals(BoardExamResultFilter.ALL, state.filter)
        assertEquals(7, state.band)
        state = reduceBoardExamDetail(state, BoardExamDetailResult.FilterPicked(BoardExamResultFilter.PASSED))
        assertEquals(-1, state.band)
        state = reduceBoardExamDetail(state, BoardExamDetailResult.BandPicked(-1))
        assertEquals(BoardExamResultFilter.PASSED, state.filter)
        state = reduceBoardExamDetail(state, BoardExamDetailResult.PartToggled(5))
        assertEquals(5L, state.expandedPart)
        assertNull(reduceBoardExamDetail(state, BoardExamDetailResult.PartToggled(5)).expandedPart)
        assertEquals(2, reduceBoardExamDetail(state, BoardExamDetailResult.PartHighlighted(2)).highlightedPart)
    }

    @Test fun theStoreLoadsAndWritesThroughTheUseCases() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeDetail(data().copy(keys = listOf(key(1, 3), key(2, 2))))
        val store = store(fake, backgroundScope)
        store.onIntent(BoardExamDetailIntent.Start)
        assertEquals(3, store.state.value.view.outcomes.size)

        store.onIntent(BoardExamDetailIntent.ChangeWeight(key(1, 3), 1))
        store.onIntent(BoardExamDetailIntent.MakeWeightsEqual)
        store.onIntent(BoardExamDetailIntent.Ask(BoardExamDialog.EditRule))
        store.onIntent(BoardExamDetailIntent.SaveRule(BoardRule(80, 60)))
        assertNull(store.state.value.dialog)
        store.onIntent(BoardExamDetailIntent.Ask(BoardExamDialog.AddBatch))
        store.onIntent(BoardExamDetailIntent.ConfirmName("Room 2"))
        store.onIntent(BoardExamDetailIntent.Ask(BoardExamDialog.RenameBatch(batch)))
        store.onIntent(BoardExamDetailIntent.ConfirmName("Room A"))
        store.onIntent(BoardExamDetailIntent.Ask(BoardExamDialog.DeleteBatch(batch)))
        store.onIntent(BoardExamDetailIntent.ConfirmDelete)
        store.onIntent(BoardExamDetailIntent.Ask(BoardExamDialog.DeletePart(key(2, 2))))
        store.onIntent(BoardExamDetailIntent.ConfirmDelete)

        assertEquals(
            listOf("weight 1 4", "weight 1 1", "weight 2 1", "rule 1 BoardRule(generalAverage=80, partMinimum=60)", "add 1 Room 2", "rename 3 Room A", "deleteBatch 3", "deletePart 2"),
            fake.calls,
        )
        assertTrue(store.state.value.problem == null)
    }
}
