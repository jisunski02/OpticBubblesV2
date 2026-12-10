package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ScanReviewMviTest {
    // 3 right, 1 wrong, 1 blank among the first five items; the rest are right.
    private val detected = "AAB_A" + "A".repeat(15)

    private class FakeReview(var failSave: Boolean = false) : ScanReviewRepository {
        val saved = mutableListOf<String>()
        var savedImage: ByteArray? = null
        override fun student(studentId: Long): Flow<Student?> = flowOf(scanTestStudent(studentId))
        override fun key(keyId: Long): Flow<AnswerKey?> = flowOf(scanTestKey(keyId))
        override fun saveScore(classId: Long, studentId: Long, key: AnswerKey, answers: String, markedImage: ByteArray?, nameImage: ByteArray?) {
            if (failSave) error("disk full")
            saved += answers
            savedImage = markedImage
        }
    }

    private fun store(fake: FakeReview, annotator: ResultAnnotator, scope: kotlinx.coroutines.CoroutineScope) =
        ScanReviewStore(1, 7, 1, ScanCapture(detected, listOf(byteArrayOf(1)), doubtful = listOf(2)), LoadScanReviewStudent(fake), LoadScanReviewKey(fake), SaveScanScore(fake, annotator), scope)

    @Test
    fun tappingALetterSetsItAndTappingItAgainBlanksTheItem() {
        assertEquals("AAA_A", toggleScanAnswer("AAB_A", 2, 'A').take(5))
        assertEquals("AA__A", toggleScanAnswer("AAA_A", 2, 'A').take(5))
    }

    @Test
    fun anItemIsCorrectWrongBlankMultipleOrPartial() {
        val key = scanTestKey()
        val answers = "AB_*~" + "A".repeat(15)
        assertEquals(
            listOf(ScanReviewItemState.Correct, ScanReviewItemState.Wrong, ScanReviewItemState.Blank, ScanReviewItemState.Multiple, ScanReviewItemState.Partial),
            (0..4).map { scanReviewItemState(key, answers, it) },
        )
        assertEquals(listOf(1, 2, 3, 4), itemsToCheck(key, answers))
    }

    @Test
    fun theReducerScoresTheCorrectedAnswersAndFixesTheLists() {
        val key = scanTestKey()
        var state = ScanReviewState(detected = detected, answers = detected)
        state = reduceScanReview(state, ScanReviewResult.KeyLoaded(key))
        assertEquals(18, state.score?.correct)
        assertEquals(listOf(2, 3), state.toCheck)
        assertEquals(18, state.matched.size)
        state = reduceScanReview(state, ScanReviewResult.AnswersCorrected(toggleScanAnswer(state.answers, 2, 'A')))
        assertEquals(19, state.score?.correct)
        assertEquals(1, state.edited)
        assertEquals(listOf(2, 3), state.toCheck)
        state = reduceScanReview(state, ScanReviewResult.FilterChosen(ScanReviewFilter.ToCheck))
        assertEquals(listOf(2, 3), state.shownItems)
    }

    @Test
    fun theStoreLoadsCorrectsAndSavesTheCorrectedAnswersWithTheMarkedImage() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReview()
        val store = store(fake, { _, _, _, _ -> byteArrayOf(9) }, backgroundScope)
        store.onIntent(ScanReviewIntent.Start)
        assertEquals("Student 7", store.state.value.student?.name)
        store.onIntent(ScanReviewIntent.Correct(2, 'A'))
        store.onIntent(ScanReviewIntent.Save)
        assertEquals(ScanReviewEffect.Saved, store.effects.first())
        assertEquals(listOf("AAA_A" + "A".repeat(15)), fake.saved)
        assertEquals(9, fake.savedImage?.single()?.toInt())
    }

    @Test
    fun aSheetThatCannotBeDrawnOnStillSavesItsScore() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReview()
        val store = store(fake, { _, _, _, _ -> error("no canvas") }, backgroundScope)
        store.onIntent(ScanReviewIntent.Start)
        store.onIntent(ScanReviewIntent.Save)
        assertEquals(ScanReviewEffect.Saved, store.effects.first())
        assertNull(fake.savedImage)
        assertEquals(1, fake.saved.size)
    }

    @Test
    fun aFailedSaveShowsTheProblemAndAllowsTryingAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReview(failSave = true)
        val store = store(fake, { _, _, _, _ -> null }, backgroundScope)
        store.onIntent(ScanReviewIntent.Start)
        store.onIntent(ScanReviewIntent.Save)
        assertEquals("disk full", store.state.value.problem)
        assertTrue(!store.state.value.saving)
    }
}
