package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.StudentProgress
import dev.jaysonguillen.opticbubbles.data.Trend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudentProgressTest {
    private var nextId = 1L
    private fun score(student: Long?, exam: Long, correct: Int, at: Long, total: Int = 20) =
        ScanResult(nextId++, student, student?.let { "S$it" }, exam, "Exam $exam", correct, total, "", at)

    @Test
    fun scoresAreListedOldestFirstWithAveragePassesAndBest() {
        val rows = listOf(score(1, 3, 18, at = 30), score(1, 1, 10, at = 10), score(1, 2, 16, at = 20), score(2, 1, 20, at = 11))
        val p = StudentProgress.build(1, rows, passingMark = 75)
        assertEquals(listOf(1L, 2L, 3L), p.points.map { it.result.keyId })           // by date, not by exam number
        assertEquals(listOf(50, 80, 90), p.points.map { it.percent })
        assertEquals(73, p.averagePercent)                                            // (50 + 80 + 90) / 3
        assertEquals(2, p.passedCount)
        assertEquals(90, p.best?.percent)
    }

    @Test
    fun theTrendComparesTheLatestScoreWithTheOneBefore() {
        fun trend(vararg correct: Int) = StudentProgress.build(1, correct.mapIndexed { i, c -> score(1, i + 1L, c, at = i + 1L) }, 75)
        assertEquals(Trend.NONE, trend().trend)
        assertEquals(Trend.NONE, trend(15).trend)
        trend(10, 16).let { assertEquals(Trend.UP, it.trend); assertEquals(30, it.change) }
        trend(18, 12).let { assertEquals(Trend.DOWN, it.trend); assertEquals(-30, it.change) }
        trend(14, 15).let { assertEquals(Trend.UP, it.trend); assertEquals(5, it.change) }       // 70% to 75% is a real rise
    }

    @Test
    fun smallMovesCountAsSteady() {
        // On 20 items one item is 5 points, so a 2-point move needs 100 items.
        val rows = listOf(score(1, 1, 70, 1, total = 100), score(1, 2, 72, 2, total = 100))
        val p = StudentProgress.build(1, rows, 75)
        assertEquals(Trend.STEADY, p.trend)
        assertEquals(2, p.change)
    }

    @Test
    fun theClassAverageCountsEachStudentsLatestSheetOnce() {
        val rows = listOf(
            score(1, 1, 10, at = 1),          // student 1: 50%
            score(2, 1, 20, at = 1),          // student 2: first try 100%...
            score(2, 1, 10, at = 5),          // ...then a retake at 50%: only the retake counts
            score(3, 1, 18, at = 1),          // student 3: 90%
        )
        val p = StudentProgress.build(1, rows, 75)
        assertEquals(63, p.points.single().classAverage)                              // (50 + 50 + 90) / 3 = 63.3
        assertEquals(-13, p.points.single().versusClass)
    }

    @Test
    fun noComparisonWhenNobodyElseWasScoredOnTheExam() {
        val p = StudentProgress.build(1, listOf(score(1, 1, 15, 1), score(null, 1, 5, 2)), 75)   // the other sheet has no name yet
        assertNull(p.points.single().classAverage)
        assertNull(p.points.single().versusClass)
    }

    @Test
    fun aStudentWithNoScoresGetsEmptyNumbers() {
        val p = StudentProgress.build(9, listOf(score(1, 1, 15, 1)), 75)
        assertTrue(p.points.isEmpty())
        assertEquals(0, p.averagePercent)
        assertNull(p.best)
        assertEquals(Trend.NONE, p.trend)
    }

    @Test
    fun passingFollowsTheMark() {
        val rows = listOf(score(1, 1, 15, 1))
        assertEquals(1, StudentProgress.build(1, rows, 75).passedCount)
        assertEquals(0, StudentProgress.build(1, rows, 80).passedCount)
    }
}
