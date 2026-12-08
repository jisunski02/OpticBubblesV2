package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.ScoreCsv
import dev.jaysonguillen.opticbubbles.data.StudentProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Two exams with different passing marks, scored 15 of 20 (75%): one passes and one doesn't. */
class PassingMarkPerExamTest {
    private fun result(id: Long, key: Long, name: String, mark: Int, at: Long, student: Long = 1) =
        ScanResult(id, student, "Ana", key, name, 15, 20, "A".repeat(20), at, passingMark = mark)

    private val results = listOf(result(1, 10, "Quiz", 60, at = 1), result(2, 20, "Final", 90, at = 2))

    @Test fun aScorePassesAgainstItsOwnExamsMark() {
        assertEquals(listOf(true, false), results.map { it.passed })
    }

    @Test fun theCsvSaysPassedOrFailedAgainstEachExamsOwnMark() {
        val lines = ScoreCsv.build(results, offsetFor = { 0L }).trimStart('\uFEFF').lines().filter { it.isNotBlank() }.drop(1)
        assertTrue(lines.single { it.contains("Quiz") }.contains("Passed"))
        assertTrue(lines.single { it.contains("Final") }.contains("Failed"))
        // A mark given outright still overrides them all, as before.
        val all = ScoreCsv.build(results, passingMark = 50, offsetFor = { 0L }).lines().filter { it.contains("Quiz") || it.contains("Final") }
        assertTrue(all.all { it.contains("Passed") })
    }

    @Test fun aStudentsProgressCountsPassesPerExam() {
        val progress = StudentProgress.build(1, results)
        assertEquals(1, progress.passedCount)
        assertEquals(listOf(true, false), progress.points.map { it.passed })
        // And an explicit mark still applies to all of them.
        assertEquals(2, StudentProgress.build(1, results, passingMark = 70).passedCount)
    }
}
