package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.ScoreCsv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScoreCsvTest {
    // 2026-10-24 03:50:00 UTC
    private val at = 1_792_813_800_000L

    private fun result(student: String?, exam: String, score: Int, total: Int, at: Long = this.at) =
        ScanResult(id = 1, studentId = if (student == null) null else 1, studentName = student, keyId = 1, keyName = exam, score = score, total = total, answers = "", scannedAt = at)

    @Test
    fun datesFollowTheOffsetGiven() {
        assertEquals("Oct 24, 2026", Dates.short(at, 0))
        assertEquals("2026-10-24 03:50", Dates.iso(at, 0))
        // Manila is 8 hours ahead: still the 24th. San Francisco, 7 hours behind, is still the 23rd.
        assertEquals("2026-10-24 11:50", Dates.iso(at, 8 * 3_600_000L))
        assertEquals("Oct 23, 2026", Dates.short(at, -7 * 3_600_000L))
        assertEquals("1970-01-01 00:00", Dates.iso(0, 0))
        assertEquals("2000-02-29 12:00", Dates.iso(951_825_600_000L, 0))
    }

    @Test
    fun headerRowsAndPercentages() {
        val csv = ScoreCsv.build(listOf(result("Ana Cruz", "Quiz 1", 17, 20)), offsetFor = { 0 })
        assertEquals("﻿Student,Exam,Score,Total,Percent,Result,Date,Checked by\r\nAna Cruz,Quiz 1,17,20,85.0,Passed,2026-10-24 03:50,Camera scan\r\n", csv)
        assertEquals("66.7", ScoreCsv.percent(100, 150))
        assertEquals("100.0", ScoreCsv.percent(20, 20))
        assertEquals("0.0", ScoreCsv.percent(0, 20))
        assertEquals("0.0", ScoreCsv.percent(0, 0))
    }

    @Test
    fun theCheckedByColumnSaysHowEachScoreWasChecked() {
        val rows = listOf(
            result("Ana", "Quiz", 1, 2).copy(source = ScanSource.Upload),
            result("Ben", "Quiz", 1, 2).copy(source = ScanSource.Online),
            result("Cy", "Quiz", 1, 2),
        )
        val labels = ScoreCsv.build(rows, offsetFor = { 0 }).lines().filter { it.isNotBlank() }.drop(1).map { it.split(",").last() }
        assertEquals(listOf("Uploaded picture", "Online assessment", "Camera scan"), labels)
    }

    @Test
    fun namesWithCommasAndQuotesAreQuoted() {
        assertEquals("\"Cruz, Ana\"", ScoreCsv.field("Cruz, Ana"))
        assertEquals("\"Juan \"\"JJ\"\" Reyes\"", ScoreCsv.field("Juan \"JJ\" Reyes"))
        assertEquals("Plain Name", ScoreCsv.field("Plain Name"))
        val csv = ScoreCsv.build(listOf(result("Cruz, Ana", "Long, quiz", 1, 2)), offsetFor = { 0 })
        assertTrue(csv.contains("\"Cruz, Ana\",\"Long, quiz\",1,2,50.0,Failed,"))
    }

    @Test
    fun rowsAreOrderedByExamThenStudentAndUnassignedGoLast() {
        val csv = ScoreCsv.build(
            listOf(result("Ben", "Quiz 2", 5, 10), result(null, "Quiz 1", 3, 10), result("Zed", "Quiz 1", 4, 10), result("Ana", "Quiz 1", 6, 10)),
            offsetFor = { 0 },
        ).lines().filter { it.isNotBlank() }.drop(1).map { it.substringBefore(",") + "/" + it.split(",")[1] }
        assertEquals(listOf("Ana/Quiz 1", "Zed/Quiz 1", "(unassigned)/Quiz 1", "Ben/Quiz 2"), csv)
    }

    @Test
    fun fileNamesAreSafe() {
        assertEquals("Math-Long-quiz-scores.csv", ScoreCsv.fileName("Math", "Long quiz"))
        assertEquals("English-8-scores.csv", ScoreCsv.fileName("English 8", null))
        assertEquals("Sci-Q-A-scores.csv", ScoreCsv.fileName("Sci/", "Q: A?"))
    }

    @Test
    fun theResultColumnFollowsThePassingMark() {
        val rows = listOf(result("Ana", "Quiz", 15, 20), result("Ben", "Quiz", 14, 20))
        val at75 = ScoreCsv.build(rows, passingMark = 75, offsetFor = { 0 }).lines().filter { it.isNotBlank() }.drop(1).map { it.split(",")[5] }
        assertEquals(listOf("Passed", "Failed"), at75)
        val at60 = ScoreCsv.build(rows, passingMark = 60, offsetFor = { 0 }).lines().filter { it.isNotBlank() }.drop(1).map { it.split(",")[5] }
        assertEquals(listOf("Passed", "Passed"), at60)
    }
}
