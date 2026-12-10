package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.ClassSummary
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExamineeMviTest {
    private val rule = BoardRule(75, 50)
    private val math = BoardPart(1, "Math", 1, 50, 20)
    private val english = BoardPart(2, "English", 1, 50, 20)
    private val student = Student(7, 1, "Ana", classId = 3, examineeNo = "A-1")
    private fun scan(keyId: Long, score: Int) = ScanResult(keyId * 10, 7, "Ana", keyId, "k", score, 100, "", 0)

    private class FakeExaminee(val student: Student?, val results: List<ScanResult>, val parts: List<BoardPart>) : ExamineeRepository {
        val numbers = mutableListOf<String>()
        override fun rule(subjectId: Long): Flow<BoardRule> = MutableStateFlow(BoardRule(75, 50))
        override fun parts(subjectId: Long): Flow<List<BoardPart>> = MutableStateFlow(parts)
        override fun student(studentId: Long): Flow<Student?> = MutableStateFlow(student)
        override fun batches(subjectId: Long): Flow<List<ClassSummary>> = MutableStateFlow(listOf(ClassSummary(3, 1, "Room 1", 1, 2)))
        override fun results(subjectId: Long): Flow<List<ScanResult>> = MutableStateFlow(results)
        override suspend fun setExamineeNumber(studentId: Long, number: String) { numbers += number }
    }

    @Test fun theOutcomeNamesTheBatchAndIsNullWithoutAStudent() {
        val outcome = examineeOutcomeOf(rule, listOf(math), student, listOf(ClassSummary(3, 1, "Room 1", 1, 1)), listOf(scan(1, 90)))
        assertEquals("Room 1", outcome?.className)
        assertEquals(BoardStatus.PASSED, outcome?.status)
        assertNull(examineeOutcomeOf(rule, listOf(math), null, emptyList(), emptyList()))
    }

    @Test fun whatIfSentencesAndTheNeedHintFollowTheTriedRating() {
        val outcome = examineeOutcomeOf(rule, listOf(math, english), student, emptyList(), listOf(scan(1, 80)))!!
        val view = ExamineeView(rule, listOf(math, english), student, outcome)
        assertEquals(80f, examineeSliderStart(emptyMap(), math, outcome))
        assertEquals(50f, examineeSliderStart(emptyMap(), english, outcome))
        assertEquals(10f, examineeSliderStart(mapOf(1L to 10f), math, outcome))

        val perfect = examineeSimulation(view, mapOf(2L to 100f), outcome)
        assertEquals(BoardStatus.PASSED, perfect.status)
        assertTrue(examineeWhatIfSentence(rule, perfect).startsWith("the general average would be 90.00%, reaching the required 75%"))
        val middling = examineeSimulation(view, mapOf(1L to 60f), outcome)
        assertEquals("To pass, they need about 90.00% in English.", examineeNeedText(rule, listOf(math, english), middling).also { assertNotNull(it) })
        val hopeless = examineeSimulation(view, mapOf(1L to 10f), outcome)
        assertEquals("Passing is no longer possible: even a perfect score in English would leave the average short.", examineeNeedText(rule, listOf(math, english), hopeless))
    }

    @Test fun theReducerKeepsTriedRatingsAndTogglesThePickedPart() {
        var state = reduceExaminee(ExamineeState(), ExamineeResult.PartPicked(1))
        assertEquals(1L, state.pickedPart)
        state = reduceExaminee(state, ExamineeResult.RatingTried(1, 60f))
        assertEquals(mapOf(1L to 60f), state.tried)
        assertNull(reduceExaminee(state, ExamineeResult.PartPicked(1)).pickedPart)
        state = reduceExaminee(state, ExamineeResult.TriedReset)
        assertTrue(state.tried.isEmpty())
        assertNull(state.pickedPart)
    }

    @Test fun theStoreLoadsAndSavesTheTrimmedNumber() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeExaminee(student, listOf(scan(1, 90), scan(2, 80)), listOf(math, english))
        val store = ExamineeStore(1, 7, ObserveExaminee(fake), SetExamineeNumber(fake), backgroundScope)
        assertNull(store.state.value.view)
        store.onIntent(ExamineeIntent.Start)
        assertEquals("Ana", store.state.value.view?.student?.name)
        assertEquals(BoardStatus.PASSED, store.state.value.view?.outcome?.status)

        store.onIntent(ExamineeIntent.AskEditNumber)
        assertTrue(store.state.value.editingNumber)
        store.onIntent(ExamineeIntent.SaveNumber("  B-2 "))
        assertEquals(false, store.state.value.editingNumber)
        assertEquals(listOf("B-2"), fake.numbers)
        assertEquals("85.00", BoardGrading.format(store.state.value.view?.outcome?.average))
    }
}
