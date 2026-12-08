package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Grading
import dev.jaysonguillen.opticbubbles.data.ItemAnalysis
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemAnalysisTest {
    // A 20-item key where the right answer is A for items 1-10 and B for 11-20.
    private val keyAnswers = "A".repeat(10) + "B".repeat(10)
    private val key = AnswerKey(1, 1, "Quiz", SheetSpec(20, 4), keyAnswers)

    private fun sheet(student: Long?, answers: String, at: Long = 1, id: Long = (student ?: 0) * 100 + at): ScanResult {
        val score = answers.indices.count { answers[it] == keyAnswers[it] }
        return ScanResult(id, student, student?.let { "S$it" }, keyId = 1, keyName = "Quiz", score = score, total = 20, answers = answers, scannedAt = at)
    }

    @Test
    fun passingNeedsTheMarkInWholeNumbers() {
        assertTrue(Grading.passed(15, 20, 75))
        assertFalse(Grading.passed(14, 20, 75))
        assertTrue(Grading.passed(113, 150, 75))      // 75.3%
        assertFalse(Grading.passed(112, 150, 75))     // 74.7%
        assertTrue(Grading.passed(10, 20, 50))
        assertFalse(Grading.passed(0, 0, 75))
    }

    @Test
    fun countsAreWorkedOutPerItem() {
        val perfect = keyAnswers
        val missesItem1 = "B" + keyAnswers.drop(1)                       // item 1 wrong: chose B
        val alsoMissesItem1 = "B" + keyAnswers.drop(1)
        val blankItem2 = "A_" + keyAnswers.drop(2)                       // item 2 left blank
        val doubleItem3 = "AA*" + keyAnswers.drop(3)                     // item 3 two bubbles shaded
        val a = ItemAnalysis.build(key, listOf(sheet(1, perfect), sheet(2, missesItem1), sheet(3, alsoMissesItem1), sheet(4, blankItem2), sheet(5, doubleItem3)), 75)

        assertEquals(5, a.sheets)
        val item1 = a.items[0]
        assertEquals(3, item1.correct)
        assertEquals('B', item1.commonMistake)
        assertEquals(60, item1.percentCorrect)
        assertEquals(mapOf('A' to 3, 'B' to 2), item1.chosen)
        assertEquals(1, a.items[1].blank)
        assertEquals(1, a.items[2].multiple)
        assertEquals(4, a.items[2].correct)                                // the one who shaded two bubbles gets no credit
        assertNull(a.items[10].commonMistake)                              // nobody chose a wrong letter on item 11
    }

    @Test
    fun hardestItemsComeFirstAndTiesGoByNumber() {
        val allWrongOn5 = keyAnswers.replaceRange(4, 5, "C")
        val a = ItemAnalysis.build(key, listOf(sheet(1, allWrongOn5), sheet(2, allWrongOn5), sheet(3, keyAnswers)), 75)
        assertEquals(5, a.hardestFirst.first().number)
        assertEquals(33, a.hardestFirst.first().percentCorrect)
        assertEquals(listOf(5, 1, 2), a.hardestFirst.take(3).map { it.number })
    }

    @Test
    fun scoresAreSummarisedAndBandedByTens() {
        // 20/20 = 100%, 15/20 = 75%, 14/20 = 70%, 0/20 = 0%
        val s100 = keyAnswers
        val s75 = keyAnswers.replaceRange(0, 5, "CCCCC")
        val s70 = keyAnswers.replaceRange(0, 6, "CCCCCC")
        val s0 = "C".repeat(20)
        val a = ItemAnalysis.build(key, listOf(sheet(1, s100), sheet(2, s75), sheet(3, s70), sheet(4, s0)), passingMark = 75)
        assertEquals(4, a.sheets)
        assertEquals(2, a.passed)
        assertEquals(61, a.averagePercent)                   // (100 + 75 + 70 + 0) / 4 = 61.25
        assertEquals(100, a.highestPercent)
        assertEquals(0, a.lowestPercent)
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 0, 2, 0, 1), a.histogram)   // 0%, 70% and 75%, 100%
    }

    @Test
    fun aRetakeReplacesTheEarlierTryButUnnamedSheetsAllCount() {
        val bad = "C".repeat(20)
        val a = ItemAnalysis.build(
            key,
            listOf(sheet(1, bad, at = 1), sheet(1, keyAnswers, at = 2), sheet(null, bad, at = 3, id = 900), sheet(null, bad, at = 4, id = 901)),
            75,
        )
        assertEquals(3, a.sheets)           // student 1's latest, plus two unnamed
        assertEquals(1, a.passed)
    }

    @Test
    fun sheetsFromOtherExamsOrOtherSizesAreIgnoredAndNothingBreaksWhenEmpty() {
        val other = sheet(1, keyAnswers).copy(keyId = 2)
        val wrongSize = sheet(2, "A".repeat(5))
        val a = ItemAnalysis.build(key, listOf(other, wrongSize), 75)
        assertEquals(0, a.sheets)
        assertEquals(0, a.averagePercent)
        assertEquals(20, a.items.size)
        assertEquals(0, a.items[0].percentCorrect)
    }
}
