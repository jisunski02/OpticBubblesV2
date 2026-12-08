package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.BoardCsv
import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.ExamineeEntry
import dev.jaysonguillen.opticbubbles.data.ExamineeList
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoardListsAndCsvTest {
    @Test fun aPastedListReadsNumbersAndNamesInTheCommonWaysItIsWritten() {
        val text = listOf(
            "2024-0001, Ana Cruz",
            "2024-0002;Ben Reyes",
            "2024-0003\tCarla Santos",
            "2024-0004 Dan Lim",
            "Eli Mae Torres",
            "Faye Dela Cruz, 2024-0006",
        ).joinToString("\n")
        assertEquals(
            listOf(
                ExamineeEntry("2024-0001", "Ana Cruz"), ExamineeEntry("2024-0002", "Ben Reyes"), ExamineeEntry("2024-0003", "Carla Santos"),
                ExamineeEntry("2024-0004", "Dan Lim"), ExamineeEntry("", "Eli Mae Torres"), ExamineeEntry("2024-0006", "Faye Dela Cruz"),
            ),
            ExamineeList.parse(text),
        )
    }

    @Test fun aHeaderRowAndBlankLinesCarryNoOne() {
        assertEquals(listOf(ExamineeEntry("101", "Ana Cruz")), ExamineeList.parse("No., Name\n\n101, Ana Cruz\n  \n"))
        assertTrue(ExamineeList.parse("Name\nFull Name").isEmpty())
    }

    @Test fun aNameWithNoDigitsIsNeverTakenForANumber() {
        assertEquals(ExamineeEntry("", "Juan dela Cruz Jr."), ExamineeList.parse("Juan dela Cruz Jr.").single())
    }

    private val parts = listOf(BoardPart(1, "General Education", 40, 50, 100), BoardPart(2, "Professional Education", 60, 50, 100))
    private val rule = BoardRule(75, 50)
    private fun scan(student: Long, key: Long, pct: Int) = ScanResult(student * 10 + key, student, "x", key, "k", pct, 100, "", 1)

    private val students = listOf(Student(1, 1, "Ana, Cruz", classId = 10, examineeNo = "A-1"), Student(2, 1, "Ben", classId = 11), Student(3, 1, "Cy", classId = 11))
    private val outcomes = BoardGrading.outcomes(
        rule, parts, students, mapOf(10L to "Batch 1", 11L to "Batch 2"),
        listOf(scan(1, 1, 90), scan(1, 2, 80), scan(2, 1, 60), scan(2, 2, 40), scan(3, 1, 70)),
    )

    @Test fun theExplanationNamesTheNumbersAndTheReason() {
        val ana = outcomes.first { it.student.name.startsWith("Ana") }
        assertEquals("General average 84.00% reached the required 75%, and every part is at or above its minimum.", BoardGrading.explain(rule, ana))
        val ben = outcomes.first { it.student.name == "Ben" }
        assertEquals(
            "General average 48.00% is below the required 75%, and Professional Education (40.00%) is below its minimum of 50%.",
            BoardGrading.explain(rule, ben),
        )
        val cy = outcomes.first { it.student.name == "Cy" }
        assertEquals("Still to scan: Professional Education. The result comes once every part has a score.", BoardGrading.explain(rule, cy))
        val partOnly = BoardGrading.evaluate(rule, students[0], "", parts.map { it.copy(weight = if (it.keyId == 1L) 60 else 40) }, BoardGrading.latestByStudentAndPart(listOf(scan(1, 1, 100), scan(1, 2, 45))))
        assertEquals("General average 78.00% reached 75%, but Professional Education (45.00%) is below its minimum of 50%.", BoardGrading.explain(rule, partOnly))
    }

    @Test fun theCsvHasOneRowPerExamineeRankedWithTheReasonForAFailure() {
        val lines = BoardCsv.build(parts, outcomes).trimStart('﻿').trim().lines()
        assertEquals("Rank,Examinee No,Name,Batch,General Education (%),Professional Education (%),General Average,Result,Remarks", lines[0])
        assertEquals("1,A-1,\"Ana, Cruz\",Batch 1,90.00,80.00,84.00,Passed,", lines[1])        // a comma in a name is quoted
        assertEquals("2,,Ben,Batch 2,60.00,40.00,48.00,Failed,General average short; Below the minimum in Professional Education", lines[2])
        assertEquals(",,Cy,Batch 2,70.00,,70.00,Incomplete,Not yet scanned: Professional Education", lines[3])   // no rank until complete
    }

    @Test fun theFileNameIsSafe() {
        assertEquals("LET-Mock-Board-1-results.csv", BoardCsv.fileName("LET Mock / Board #1"))
        assertEquals("board-exam-results.csv", BoardCsv.fileName("///"))
    }
}
