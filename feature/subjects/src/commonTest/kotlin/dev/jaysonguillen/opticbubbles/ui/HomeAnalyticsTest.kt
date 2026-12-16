package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the faculty home works out from the scores on the device. */
class HomeAnalyticsTest {
    private var nextId = 1L
    private fun sheet(student: Long?, name: String?, keyId: Long, score: Int, at: Long, total: Int = 20, mark: Int = 75) =
        ScanResult(nextId++, student, name, keyId, "Quiz $keyId", score, total, "", at, passingMark = mark)

    private fun tulip(vararg sheets: ScanResult, students: Int = 4) = HomeClassData(1, "Science", 10, "7-Tulip", students, sheets.toList())

    @Test
    fun noScoresMeansNothingToShowButUnnamedSheetsAreStillCounted() {
        assertFalse(homeAnalyticsOf(emptyList()).hasScores)
        val onlyUnnamed = homeAnalyticsOf(listOf(tulip(sheet(null, null, 1, 10, 1))))
        assertFalse(onlyUnnamed.hasScores)
        assertEquals(1, onlyUnnamed.unnamedSheets)
    }

    @Test
    fun thePassRateCountsEachStudentsLatestSheetForAnExamOnce() {
        val data = tulip(
            sheet(1, "Ana", 1, 10, at = 1),         // scanned again below: this one no longer counts
            sheet(1, "Ana", 1, 20, at = 2),         // 100%, passed
            sheet(2, "Ben", 1, 10, at = 3),         // 50%, not passed
        )
        val analytics = homeAnalyticsOf(listOf(data))
        assertEquals(2, analytics.checked)
        assertEquals(50, analytics.passRateFor(HomeFilter()))
    }

    @Test
    fun theRankingIsByAverageOverTheExamsTakenWithTiesSharingARankAndEveryStudentListed() {
        val data = tulip(
            sheet(1, "Ana", 1, 20, 1), sheet(1, "Ana", 2, 16, 2),      // 100% and 80% -> 90
            sheet(2, "Ben", 1, 18, 3),                                  // 90, one exam
            sheet(3, "Cy", 1, 18, 4), sheet(3, "Cy", 2, 18, 5),        // 90, two exams
            sheet(4, "Di", 1, 5, 6),                                    // 25
            students = 5,
        )
        val ranking = homeAnalyticsOf(listOf(data)).rankings.single()
        assertEquals(listOf("Ana", "Ben", "Cy", "Di"), ranking.students.map { it.name })
        assertEquals(listOf(1, 1, 1, 4), ranking.students.map { it.rank }, "three share first place, the next is fourth")
        assertEquals(listOf(90, 90, 90, 25), ranking.students.map { it.percent })
        assertEquals(listOf(2, 1, 2, 1), ranking.students.map { it.exams })
        assertEquals(listOf(2, 1, 2, 0), ranking.students.map { it.passed })
    }

    @Test
    fun theHomeShowsTheTopThreeFiveTenOrEveryone() {
        val sheets = (1..12).map { n -> sheet(n.toLong(), "Student ${n.toString().padStart(2, '0')}", 1, 20 - n / 2, at = n.toLong()) }
        val ranking = homeAnalyticsOf(listOf(tulip(*sheets.toTypedArray(), students = 12))).rankings.single()
        assertEquals(3, ranking.shown(HomeRankingSize.Top3).size)
        assertEquals(5, ranking.shown(HomeRankingSize.Top5).size)
        assertEquals(10, ranking.shown(HomeRankingSize.Top10).size)
        assertEquals(12, ranking.shown(HomeRankingSize.All).size)
        assertEquals(ranking.students.take(3), ranking.shown(HomeRankingSize.Top3))
    }

    @Test
    fun theRankingsExportAsOneSpreadsheetWithEveryClassAndEveryStudent() {
        val tulipData = tulip(sheet(1, "Ana, Cruz", 1, 20, 1), sheet(2, "Ben", 1, 10, 2))
        val rose = HomeClassData(1, "Science", 11, "7-Rose", 1, listOf(sheet(9, "Zed", 3, 18, 40)))
        val csv = homeRankingsCsv(homeAnalyticsOf(listOf(tulipData, rose)).rankings)
        val lines = csv.removePrefix("\uFEFF").trim().split("\r\n")
        assertEquals("Subject,Class,Rank,Student,Average %,Exams taken,Exams passed", lines.first())
        assertEquals(4, lines.size, "a header and three students")
        assertTrue(lines.contains("Science,7-Rose,1,Zed,90,1,1"))
        assertTrue(lines.contains("Science,7-Tulip,1,\"Ana, Cruz\",100,1,1"), "a name with a comma is quoted")
        assertTrue(csv.startsWith("\uFEFF"), "starts with a byte-order mark so Excel reads the names")
    }

    @Test
    fun eachClassHasASummaryToCompareWithTheOthers() {
        val tulipData = tulip(sheet(1, "Ana", 1, 20, 1), sheet(2, "Ben", 1, 10, 2), students = 4)
        val summary = homeAnalyticsOf(listOf(tulipData)).classSummaries.single()
        assertEquals(75, summary.average)
        assertEquals(2, summary.scored)
        assertEquals(1, summary.passed)
        assertEquals(4, summary.students)
    }

    @Test
    fun thePassRateAndTheFailedCountAreOfEachClassesLatestExamOnly() {
        val data = tulip(
            sheet(1, "Ana", 1, 5, 1), sheet(2, "Ben", 1, 5, 2),          // an old exam both failed: not counted
            sheet(1, "Ana", 2, 20, 30), sheet(2, "Ben", 2, 10, 31), sheet(3, "Cy", 2, 12, 32),   // latest: Ana passed, Ben and Cy failed
        )
        val rose = HomeClassData(1, "Science", 11, "7-Rose", 1, listOf(sheet(9, "Zed", 3, 18, 40)))
        val analytics = homeAnalyticsOf(listOf(data, rose))
        assertEquals(50, analytics.passRateFor(HomeFilter()), "2 of the 4 sheets of the latest exams passed")
        assertEquals(50, analytics.failRateFor(HomeFilter()))
        val tulipLatest = analytics.latestFor(HomeFilter()).first { it.classId == 10L }
        assertEquals(2, tulipLatest.failed)
        assertEquals("Quiz 2", tulipLatest.examName)
    }

    @Test
    fun thePassAndFailFiguresCanBeNarrowedToASubjectOrAClass() {
        val tulipData = tulip(sheet(1, "Ana", 1, 20, 1), sheet(2, "Ben", 1, 10, 2))                          // 1 of 2 passed
        val rose = HomeClassData(1, "Science", 11, "7-Rose", 2, listOf(sheet(8, "Zed", 3, 18, 40), sheet(9, "Yan", 3, 19, 41)))  // 2 of 2
        val math = HomeClassData(2, "Math", 12, "8-Oak", 1, listOf(sheet(7, "Xia", 5, 4, 50)))                 // 0 of 1
        val analytics = homeAnalyticsOf(listOf(tulipData, rose, math))
        assertEquals(60, analytics.passRateFor(HomeFilter()), "3 of the 5 sheets")
        assertEquals(75, analytics.passRateFor(HomeFilter(subjectId = 1)), "Science: 3 of 4")
        assertEquals(25, analytics.failRateFor(HomeFilter(subjectId = 1)))
        assertEquals(50, analytics.passRateFor(HomeFilter(subjectId = 1, classId = 10)), "7-Tulip alone")
        assertEquals(0, analytics.passRateFor(HomeFilter(subjectId = 2)))
        assertEquals(60, analytics.passRateFor(HomeFilter(subjectId = 99)), "a subject that is gone counts as all")
        assertEquals(listOf(10L), analytics.latestFor(HomeFilter(classId = 10)).map { it.classId })
    }

    @Test
    fun thePassAndFailFiguresCanBeForTheLatestExamEveryExamOrOneExam() {
        val data = tulip(
            sheet(1, "Ana", 1, 20, 1), sheet(2, "Ben", 1, 5, 2),          // Quiz 1: 1 of 2 passed
            sheet(1, "Ana", 2, 20, 30), sheet(2, "Ben", 2, 20, 31),      // Quiz 2 (the latest): 2 of 2
        )
        val rose = HomeClassData(1, "Science", 11, "7-Rose", 1, listOf(sheet(9, "Zed", 1, 4, 40)))   // Quiz 1 only: 0 of 1
        val analytics = homeAnalyticsOf(listOf(data, rose))
        assertEquals(listOf(10L, 11L), analytics.latestFor(HomeFilter()).map { it.classId })
        assertEquals(67, analytics.passRateFor(HomeFilter()), "latest exam of each class: Tulip Quiz 2 (2 of 2) and Rose Quiz 1 (0 of 1)")
        assertEquals(60, analytics.passRateFor(HomeFilter(exam = HomeExamChoice.Every)), "every sheet: 3 of 5")
        assertEquals("All exams", analytics.latestFor(HomeFilter(classId = 10, exam = HomeExamChoice.Every)).single().examName)
        assertEquals(33, analytics.passRateFor(HomeFilter(subjectId = 1, exam = HomeExamChoice.One(1))), "Quiz 1 in both classes: 1 of 3")
        assertEquals(listOf(10L), analytics.latestFor(HomeFilter(exam = HomeExamChoice.One(2))).map { it.classId }, "a class without that exam is left out")
        assertEquals(67, analytics.passRateFor(HomeFilter(exam = HomeExamChoice.One(99))), "an exam that is gone counts as the latest")
    }

    @Test
    fun theLatestExamsComeNewestFirstWithTheirAverageAndPassRate() {
        val data = tulip(sheet(1, "Ana", 1, 20, 1), sheet(2, "Ben", 1, 10, 2), sheet(1, "Ana", 2, 15, 30), sheet(2, "Ben", 2, 17, 31))
        val recent = homeAnalyticsOf(listOf(data)).recentExams
        assertEquals(listOf("Quiz 2", "Quiz 1"), recent.map { it.examName })
        assertEquals(80, recent.first().average)
        assertEquals(100, recent.first().passRate)
        assertEquals(50, recent.last().passRate)
    }

    @Test
    fun aClassWhoseLatestExamLacksSomeScoresIsFlaggedAndAClassThatIsCompleteIsNot() {
        val partial = tulip(sheet(1, "Ana", 2, 15, 30), sheet(2, "Ben", 2, 17, 31), students = 4)
        val complete = HomeClassData(1, "Science", 11, "7-Rose", 1, listOf(sheet(9, "Zed", 3, 18, 40)))
        val analytics = homeAnalyticsOf(listOf(partial, complete))
        assertEquals(1, analytics.missingScores.size)
        assertEquals(2, analytics.missingScores.single().missing)
        assertTrue(analytics.needsAttention)
        assertNull(homeAnalyticsOf(listOf(complete)).missingScores.firstOrNull())
    }
}
