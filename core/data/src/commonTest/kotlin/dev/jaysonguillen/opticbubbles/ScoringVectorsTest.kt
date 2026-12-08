package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Grading
import dev.jaysonguillen.opticbubbles.data.Scoring
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The scoring cases the server also has to satisfy. They are the same cases as `tests/fixtures/scoring-vectors.json` in the private
 * `opticbubbles-api` repository, which runs them against its PHP scoring: if either side changes how a sheet is scored, one of the
 * two tests fails. Keep the two lists identical when you change one.
 */
class ScoringVectorsTest {
    private class Case(
        val name: String, val answers: String, val alsoAccept: String, val detected: String,
        val correct: Int, val blank: Int, val multiple: Int, val wrong: Int,
    )

    private class Passing(val score: Int, val total: Int, val mark: Int, val passed: Boolean)

    private val scoring = listOf(
        Case("a perfect paper", "ABCDABCDABCDABCDABCD", "", "ABCDABCDABCDABCDABCD", correct = 20, blank = 0, multiple = 0, wrong = 0),
        Case("nothing shaded", "ABCDABCDABCDABCDABCD", "", "____________________", correct = 0, blank = 20, multiple = 0, wrong = 0),
        Case("everything wrong", "ABCDABCDABCDABCDABCD", "", "BCDABCDABCDABCDABCDA", correct = 0, blank = 0, multiple = 0, wrong = 20),
        Case("two items with more than one shaded", "ABCDABCDABCDABCDABCD", "", "*BCDA*CDABCDABCDABCD", correct = 18, blank = 0, multiple = 2, wrong = 0),
        Case("two partly shaded items are wrong and not blank", "ABCDABCDABCDABCDABCD", "", "ABC~ABC~ABCDABCDABCD", correct = 18, blank = 0, multiple = 0, wrong = 2),
        Case("a mixture of everything", "ABCDABCDABCDABCDABCD", "", "A_C*ABCD~BCDABCDABCD", correct = 17, blank = 1, multiple = 1, wrong = 1),
        Case("extra accepted letters score", "ABCDABCDABCDABCDABCD", "B,,,AC,,,,,,,,,,,,,,,,", "BBCCABCDABCDABCDABCD", correct = 20, blank = 0, multiple = 0, wrong = 0),
        Case("a letter that is not accepted is wrong", "ABCDABCDABCDABCDABCD", "B,,,AC,,,,,,,,,,,,,,,,", "BBCBABCDABCDABCDABCD", correct = 19, blank = 0, multiple = 0, wrong = 1),
        Case("the main answer still scores when extras exist", "ABCDABCDABCDABCDABCD", "B,,,AC,,,,,,,,,,,,,,,,", "ABCDABCDABCDABCDABCD", correct = 20, blank = 0, multiple = 0, wrong = 0),
        Case("an item the key has not set never matches", "_BCDABCDABCDABCDABCD", "", "ABCDABCDABCDABCDABCD", correct = 19, blank = 0, multiple = 0, wrong = 1),
        Case("an unset key item with a blank reading is blank", "_BCDABCDABCDABCDABCD", "", "____________________", correct = 0, blank = 20, multiple = 0, wrong = 0),
        Case("a letter outside the choices is wrong", "ABCDABCDABCDABCDABCD", "", "EBCDABCDABCDABCDABCD", correct = 19, blank = 0, multiple = 0, wrong = 1),
    )

    private val passing = listOf(
        Passing(15, 20, 75, true),
        Passing(14, 20, 75, false),
        Passing(0, 20, 75, false),
        Passing(20, 20, 100, true),
        Passing(19, 20, 100, false),
        Passing(1, 3, 33, true),
        Passing(1, 3, 34, false),
        Passing(0, 0, 1, false),
    )

    @Test
    fun everySharedScoringCaseGivesTheAnswerTheServerGives() {
        for (case in scoring) {
            val key = AnswerKey(id = 1, subjectId = 1, name = "vector", spec = SheetSpec(case.answers.length, 4), answers = case.answers, alsoAccept = case.alsoAccept, maxCorrect = 3)
            val score = Scoring.score(key, case.detected)
            assertEquals(listOf(case.correct, case.blank, case.multiple, case.wrong), listOf(score.correct, score.blank, score.multiple, score.wrong), case.name)
            assertEquals(case.answers.length, score.total, case.name)
        }
    }

    @Test
    fun everySharedPassingCaseGivesTheAnswerTheServerGives() {
        for (case in passing) {
            assertEquals(case.passed, Grading.passed(case.score, case.total, case.mark), "${case.score}/${case.total} at ${case.mark}")
        }
    }
}
