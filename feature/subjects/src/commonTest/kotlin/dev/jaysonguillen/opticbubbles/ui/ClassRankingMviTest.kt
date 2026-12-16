package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ClassRankingMviTest {
    private fun sheet(id: Long, student: Long, name: String, score: Int) = ScanResult(id, student, name, 1, "Quiz 1", score, 20, "", id)

    private class Fake(initial: HomeClassData) : ClassRankingRepository {
        val flow = MutableStateFlow(initial)
        override fun classData(subjectId: Long, subjectName: String, classId: Long, className: String): Flow<HomeClassData> = flow
    }

    @Test
    fun theStateWorksOutTheRankingTheSummaryAndTheLatestExamsOfTheOneClass() = runTest(UnconfinedTestDispatcher()) {
        val fake = Fake(HomeClassData(1, "Science", 10, "7-Tulip", 4, listOf(sheet(1, 1, "Ana", 20), sheet(2, 2, "Ben", 10))))
        val store = ClassRankingStore(1, "Science", 10, "7-Tulip", HomeRankingSize.Top5, ObserveClassRanking(fake), backgroundScope)
        assertNull(store.state.value.ranking)
        store.onIntent(ClassRankingIntent.Start)
        assertEquals(listOf("Ana", "Ben"), store.state.value.ranking?.students?.map { it.name })
        assertEquals(75, store.state.value.summary?.average)
        assertEquals(listOf("Quiz 1"), store.state.value.recentExams.map { it.examName })
        assertEquals(HomeRankingSize.Top5, store.state.value.size, "starts with the size the home had chosen")

        store.onIntent(ClassRankingIntent.PickSize(HomeRankingSize.All))
        assertEquals(HomeRankingSize.All, store.state.value.size)
        fake.flow.value = HomeClassData(1, "Science", 10, "7-Tulip", 4, listOf(sheet(1, 1, "Ana", 20), sheet(2, 2, "Ben", 10), sheet(3, 3, "Cy", 15)))
        assertEquals(3, store.state.value.ranking?.students?.size)
    }

    @Test
    fun theFileNameNamesTheSubjectAndTheClass() {
        assertEquals("Science-7-Tulip-ranking.csv", classRankingFileName("Science", "7-Tulip"))
        assertEquals("Math-Grade-7-A-ranking.csv", classRankingFileName("Math", "Grade 7 / A"))
    }
}
