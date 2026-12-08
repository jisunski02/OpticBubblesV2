package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.BoardGrading
import dev.jaysonguillen.opticbubbles.data.BoardPart
import dev.jaysonguillen.opticbubbles.data.BoardPresets
import dev.jaysonguillen.opticbubbles.data.BoardRule
import dev.jaysonguillen.opticbubbles.data.BoardStatus
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.Student
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoardGradingTest {
    private val ana = Student(1, 1, "Ana", classId = 10)
    private val ben = Student(2, 1, "Ben", classId = 10)
    private var nextId = 1L

    /** A scan of [percent] % (of 100 items) for [student] in part [keyId]. */
    private fun scan(student: Long?, keyId: Long, percent: Int, at: Long = 1) =
        ScanResult(nextId++, student, "x", keyId, "k", percent, 100, "A".repeat(100), at)

    private fun let(weightA: Int = 40, weightB: Int = 60, minA: Int = 50, minB: Int = 50) =
        listOf(BoardPart(1, "General Education", weightA, minA, 100), BoardPart(2, "Professional Education", weightB, minB, 100))

    private fun status(rule: BoardRule, parts: List<BoardPart>, vararg scans: ScanResult, who: Student = ana) =
        BoardGrading.evaluate(rule, who, "Batch 1", parts, BoardGrading.latestByStudentAndPart(scans.toList()))

    private val rule = BoardRule(75, 50)

    @Test fun anExamineePassesWithTheAverageReachedAndEveryPartAboveItsMinimum() {
        val o = status(rule, let(), scan(1, 1, 80), scan(1, 2, 78))
        assertEquals(BoardStatus.PASSED, o.status)
        assertEquals(78.8, o.average!!, 1e-9)         // 0.4 * 80 + 0.6 * 78
    }

    @Test fun theWeightsDecideTheAverage() {
        // The same two ratings: weighted towards the weaker part the average is short, towards the stronger one it passes.
        assertEquals(BoardStatus.FAILED_AVERAGE, status(rule, let(40, 60), scan(1, 1, 80), scan(1, 2, 70)).status)   // 74
        assertEquals(BoardStatus.PASSED, status(rule, let(60, 40), scan(1, 1, 80), scan(1, 2, 70)).status)          // 76
    }

    @Test fun aPartBelowItsMinimumFailsEvenWhenTheAverageIsReached() {
        val o = status(rule, let(60, 40), scan(1, 1, 100), scan(1, 2, 49))      // average 79.6, but 49 < 50
        assertEquals(BoardStatus.FAILED_PART, o.status)
        assertEquals(listOf("Professional Education"), o.failedParts.map { it.part.name })
    }

    @Test fun anAverageThatIsShortAndAPartBelowItsMinimumIsBoth() {
        assertEquals(BoardStatus.FAILED_BOTH, status(rule, let(), scan(1, 1, 60), scan(1, 2, 40)).status)
    }

    @Test fun anAverageShortWithEveryPartAboveItsMinimumIsAnAverageFailure() {
        val o = status(rule, let(), scan(1, 1, 60), scan(1, 2, 60))
        assertEquals(BoardStatus.FAILED_AVERAGE, o.status)
        assertTrue(o.failedParts.isEmpty())
    }

    @Test fun exactlyTheRequiredAverageAndExactlyTheMinimumPass() {
        assertEquals(BoardStatus.PASSED, status(BoardRule(75, 50), let(50, 50), scan(1, 1, 75), scan(1, 2, 75)).status)
        assertEquals(BoardStatus.PASSED, status(BoardRule(60, 50), let(1, 1), scan(1, 1, 50), scan(1, 2, 70)).status)   // a part exactly at its minimum
    }

    @Test fun justUnderTheRequiredAverageFails() {
        // 15 of 20 and 14.9 of 20 would be 75 and 74.5: build the average from raw scores to be sure nothing rounds up.
        val parts = listOf(BoardPart(1, "A", 1, 50, 20), BoardPart(2, "B", 1, 50, 20))
        val a = ScanResult(1, 1, "x", 1, "A", 15, 20, "", 1)
        val b = ScanResult(2, 1, "x", 2, "B", 15, 20, "", 1)
        assertEquals(BoardStatus.PASSED, status(rule, parts, a, b).status)                                 // 75.00
        val c = ScanResult(3, 1, "x", 2, "B", 149, 200, "", 2)                                              // 74.5
        val short = status(rule, parts, a, c)
        assertEquals(BoardStatus.FAILED_AVERAGE, short.status)                                              // 74.75
        assertEquals("74.75", BoardGrading.format(short.average))
    }

    @Test fun requiringEveryPartToPassIsAMinimumEqualToTheAverage() {
        // The rule's minimum is carried by each part (the repository sets it from the board's rule), so here it is 75 on both.
        val everyPart = BoardRule(75, 75)
        val parts = let(50, 50, minA = everyPart.partMinimum, minB = everyPart.partMinimum)
        assertEquals(BoardStatus.FAILED_PART, status(everyPart, parts, scan(1, 1, 90), scan(1, 2, 74)).status)   // average 82
        assertEquals(BoardStatus.PASSED, status(everyPart, parts, scan(1, 1, 90), scan(1, 2, 75)).status)
    }

    @Test fun aPartCanHaveItsOwnMinimum() {
        // Nursing-style: 60 in one part, the board default 50 in the other.
        val parts = let(50, 50, minA = 60, minB = 50)
        assertEquals(BoardStatus.FAILED_PART, status(rule, parts, scan(1, 1, 59), scan(1, 2, 99)).status)
        assertEquals(BoardStatus.PASSED, status(rule, parts, scan(1, 1, 60), scan(1, 2, 90)).status)
    }

    @Test fun anExamineeIsIncompleteUntilEveryPartIsScanned() {
        val o = status(rule, let(), scan(1, 1, 90))
        assertEquals(BoardStatus.INCOMPLETE, o.status)
        assertEquals(listOf("Professional Education"), o.missingParts.map { it.name })
        assertEquals(90.0, o.average!!, 1e-9)                      // provisional, over what has been scanned
        assertNull(status(rule, let()).average)                    // nothing scanned: no average at all
        assertEquals(BoardStatus.INCOMPLETE, status(rule, emptyList(), scan(1, 1, 90)).status)   // no parts: nothing to pass
    }

    @Test fun aRetakeOfAPartReplacesTheEarlierTry() {
        val o = status(rule, let(), scan(1, 1, 40, at = 1), scan(1, 1, 90, at = 2), scan(1, 2, 90, at = 1))
        assertEquals(BoardStatus.PASSED, o.status)
        assertEquals(90.0, o.ratings[0].percent!!, 1e-9)
    }

    @Test fun anUnnamedSheetCountsForNobody() {
        val latest = BoardGrading.latestByStudentAndPart(listOf(scan(null, 1, 100), scan(1, 1, 80)))
        assertEquals(1, latest.size)
        assertEquals(80, latest.getValue(1L to 1L).score)
    }

    @Test fun weightsBelowOneAreTreatedAsOne() {
        val parts = let(0, -5)
        assertEquals(75.0, status(rule, parts, scan(1, 1, 80), scan(1, 2, 70)).average!!, 1e-9)
    }

    @Test fun theSummaryCountsEachKindOfResultAndRanksTheBest() {
        val parts = let(50, 50)
        val carl = Student(3, 1, "Carl", classId = 10); val dee = Student(4, 1, "Dee", classId = 11); val eli = Student(5, 1, "Eli", classId = 11)
        val results = listOf(
            scan(1, 1, 90), scan(1, 2, 80),     // Ana 85 passes
            scan(2, 1, 100), scan(2, 2, 40),    // Ben 70: both an average and a part short
            scan(3, 1, 70), scan(3, 2, 70),     // Carl 70: average short only
            scan(4, 1, 100), scan(4, 2, 48),    // Dee 74: both... average 74 < 75 and 48 < 50
            scan(5, 1, 99),                     // Eli: incomplete
        )
        val outcomes = BoardGrading.outcomes(rule, parts, listOf(ana, ben, carl, dee, eli), mapOf(10L to "Batch 1", 11L to "Batch 2"), results)
        val s = BoardGrading.summarise(parts, outcomes)
        assertEquals(5, s.examinees); assertEquals(4, s.complete); assertEquals(1, s.incomplete)
        assertEquals(1, s.passed); assertEquals(1, s.failedAverage); assertEquals(0, s.failedPart); assertEquals(2, s.failedBoth)
        assertEquals(25.0, s.passRate!!, 1e-9)                                  // 1 of the 4 complete
        assertEquals((85.0 + 70 + 70 + 74) / 4, s.meanAverage!!, 1e-9)
        // best average first, the incomplete last
        assertEquals(listOf("Ana", "Dee"), outcomes.take(2).map { it.student.name })
        assertEquals(BoardStatus.INCOMPLETE, outcomes.last().status)
        // per part: everyone scanned part 1 (5), four scanned part 2; Dee (48) is the only one under 50 in part 2... and Ben (40)
        val p2 = s.parts[1]
        assertEquals(4, p2.scanned); assertEquals(2, p2.reachedMinimum)
        assertEquals(50.0, p2.partPassRate!!, 1e-9)
        assertEquals("Batch 2", outcomes.first { it.student.name == "Dee" }.className)
    }

    @Test fun anEmptyExamHasNoPassRate() {
        val s = BoardGrading.summarise(let(), emptyList())
        assertEquals(0, s.examinees); assertNull(s.passRate); assertNull(s.meanAverage)
    }

    @Test fun ratingsAreCutOffNotRoundedSoNothingLooksLikeAPass() {
        assertEquals("74.99", BoardGrading.format(74.996))
        assertEquals("75.00", BoardGrading.format(75.0))
        assertEquals("66.66", BoardGrading.format(66.6666))
        assertEquals("0.00", BoardGrading.format(0.0))
        assertEquals("100.00", BoardGrading.format(100.0))
        assertEquals("—", BoardGrading.format(null))
    }

    @Test fun everyPresetHasSensiblePartsAndRules() {
        for (p in BoardPresets.all) {
            assertTrue(p.parts.isNotEmpty() && p.parts.all { it.second >= 1 && it.first.isNotBlank() }, p.name)
            assertTrue(p.rule.generalAverage in 1..100 && p.rule.partMinimum in 1..100 && p.rule.partMinimum <= p.rule.generalAverage, p.name)
            assertTrue(p.parts.map { it.first }.toSet().size == p.parts.size, "${p.name} repeats a part name")
        }
        val teachers = BoardPresets.all.first { it.name.contains("Secondary") }
        assertEquals(listOf(20, 40, 40), teachers.parts.map { it.second })
        assertEquals(listOf(40, 60), BoardPresets.all.first { it.name.contains("Elementary") }.parts.map { it.second })
    }

    @Test fun aWhatIfRecalculatesTheResultWithoutTouchingTheScores() {
        val o = status(rule, let(), scan(1, 1, 80), scan(1, 2, 70))                       // 74: the average is short
        assertEquals(BoardStatus.FAILED_AVERAGE, o.status)
        val better = BoardGrading.simulate(rule, let(), o, mapOf(2L to 78.0))              // 0.4*80 + 0.6*78 = 78.8
        assertEquals(BoardStatus.PASSED, better.status)
        assertEquals(78.8, better.average!!, 1e-9)
        val worse = BoardGrading.simulate(rule, let(), o, mapOf(2L to 49.0))
        assertEquals(BoardStatus.FAILED_BOTH, worse.status)
        assertTrue(worse.belowMinimum(let()[1]) && !worse.belowMinimum(let()[0]))
        assertEquals(BoardStatus.FAILED_AVERAGE, o.status)                                  // the real outcome is unchanged
        // A part not yet scanned can be tried out too.
        val partial = status(rule, let(), scan(1, 1, 80))
        assertEquals(BoardStatus.INCOMPLETE, partial.status)
        assertEquals(BoardStatus.PASSED, BoardGrading.simulate(rule, let(), partial, mapOf(2L to 75.0)).status)
        // Trying nothing gives back the real result.
        assertEquals(o.status, BoardGrading.simulate(rule, let(), o, emptyMap()).status)
    }

    @Test fun whatTheRemainingPartsMustAverageIsWorkedOutFromTheWeights() {
        val partial = status(rule, let(), scan(1, 1, 80))                    // 40% weight at 80; 60% still to come
        // Needs (75 * 100 - 40 * 80) / 60 = 71.67 in Professional Education.
        assertEquals(71.666666, BoardGrading.neededInMissingParts(rule, let(), partial)!!, 1e-4)
        assertNull(BoardGrading.neededInMissingParts(rule, let(), status(rule, let(), scan(1, 1, 80), scan(1, 2, 80))))
        // A strong first part needs less: 100 * 0.4 + x * 0.6 >= 75 means x >= 58.33...
        val strong = status(rule, let(), scan(1, 1, 100))
        assertEquals(58.333333, BoardGrading.neededInMissingParts(rule, let(), strong)!!, 1e-4)
        // ...but never less than the part's own minimum, which can be the harder bar.
        assertEquals(70.0, BoardGrading.neededInMissingParts(rule, let(minB = 70), strong)!!, 1e-9)
        // And above 100 means it can't be done any more.
        assertTrue(BoardGrading.neededInMissingParts(rule, let(), status(rule, let(), scan(1, 1, 0)))!! > 100)
    }

    @Test fun theHistogramBandsTheAveragesAndSkipsIncompleteExaminees() {
        val parts = let(50, 50)
        val outcomes = listOf(1L to 5, 2L to 55, 3L to 59, 4L to 100, 5L to 91).map { (id, pct) ->
            BoardGrading.evaluate(rule, Student(id, 1, "S$id", classId = 10), "B", parts, BoardGrading.latestByStudentAndPart(listOf(scan(id, 1, pct), scan(id, 2, pct))))
        } + BoardGrading.evaluate(rule, Student(9, 1, "Inc", classId = 10), "B", parts, BoardGrading.latestByStudentAndPart(listOf(scan(9, 1, 80))))
        val h = BoardGrading.histogram(outcomes)
        assertEquals(listOf(1, 0, 0, 0, 0, 2, 0, 0, 0, 2), h.toList())
    }

    @Test fun eachBatchHasItsOwnPassRate() {
        val parts = let(50, 50)
        val a = Student(1, 1, "A", classId = 10); val b = Student(2, 1, "B", classId = 10); val c = Student(3, 1, "C", classId = 11)
        val outcomes = BoardGrading.outcomes(rule, parts, listOf(a, b, c), emptyMap(), listOf(scan(1, 1, 90), scan(1, 2, 90), scan(2, 1, 50), scan(2, 2, 50), scan(3, 1, 90)))
        val stats = BoardGrading.byBatch(outcomes)
        assertEquals(2, stats.getValue(10).examinees); assertEquals(2, stats.getValue(10).complete); assertEquals(50.0, stats.getValue(10).passRate!!, 1e-9)
        assertEquals(1, stats.getValue(11).examinees); assertEquals(0, stats.getValue(11).complete); assertNull(stats.getValue(11).passRate)
    }
}
