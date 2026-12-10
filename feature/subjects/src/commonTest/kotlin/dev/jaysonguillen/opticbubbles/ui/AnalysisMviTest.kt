package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The item analysis screen: the mark rules, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisMviTest {
    private val key = AnswerKey(4, 1, "Quiz", SheetSpec(20, 4), "A".repeat(20), effectivePassingMark = 60)
    private fun sheet(id: Long) = ScanResult(id, id, "S$id", 4, "Quiz", 15, 20, "A".repeat(20), id)

    private class FakeAnalysis(val key: AnswerKey?) : AnalysisRepository {
        val classResults = MutableStateFlow(listOf<ScanResult>())
        val subjectResults = MutableStateFlow(listOf<ScanResult>())
        override suspend fun key(keyId: Long) = key
        override fun resultsOfClass(classId: Long) = classResults
        override fun resultsOfSubject(subjectId: Long) = subjectResults
    }

    @Test
    fun theKeyDecidesThePassingMarkAndTheAppMarkCoversUntilItIsRead() {
        assertEquals(60, analysisPassingMark(key, 75))
        assertEquals(75, analysisPassingMark(null, 75))
        assertEquals("the app default", analysisMarkNote(null))
        assertNull(analysisOf(null, listOf(sheet(1)), 75))
        assertEquals(1, analysisOf(key, listOf(sheet(1)), 75)?.sheets)
    }

    @Test
    fun theReducerOrdersAndLoads() {
        var state = reduceAnalysis(AnalysisScreenState(), AnalysisResult.KeyLoaded(key))
        state = reduceAnalysis(state, AnalysisResult.ResultsLoaded(listOf(sheet(1))))
        assertEquals(key, state.key)
        assertEquals(1, state.results.size)
        assertFalse(reduceAnalysis(state, AnalysisResult.Ordered(false)).hardestFirst)
    }

    @Test
    fun aClassIdReadsThatClassAndNullReadsTheWholeSubject() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAnalysis(key)
        fake.classResults.value = listOf(sheet(1))
        fake.subjectResults.value = listOf(sheet(2), sheet(3))
        val classStore = AnalysisStore(1, 10, 4, LoadAnalysisKey(fake), ObserveAnalysisResults(fake), backgroundScope)
        classStore.onIntent(AnalysisIntent.Start)
        assertEquals(1, classStore.state.value.results.size)
        assertNotNull(classStore.state.value.key)
        val subjectStore = AnalysisStore(1, null, 4, LoadAnalysisKey(fake), ObserveAnalysisResults(fake), backgroundScope)
        subjectStore.onIntent(AnalysisIntent.Start)
        assertEquals(2, subjectStore.state.value.results.size)
        subjectStore.onIntent(AnalysisIntent.OrderHardestFirst(false))
        assertFalse(subjectStore.state.value.hardestFirst)
    }
}
