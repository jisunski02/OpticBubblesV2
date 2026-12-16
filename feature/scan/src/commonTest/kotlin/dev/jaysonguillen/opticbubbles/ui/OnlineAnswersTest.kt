package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** An online score is shown as the student's own answers set against the key, not as a marked sheet. */
class OnlineAnswersTest {
    @Test
    fun eachItemShowsTheChosenLetterAndWhetherItScored() {
        val key = scanTestKey(answers = "ABCD" + "A".repeat(16))
        val items = onlineAnswerItems("ABD_" + "A".repeat(16), key)
        assertEquals(20, items.size)
        assertEquals(listOf('A', 'B', 'D', null), items.take(4).map { it.chosen })
        assertEquals(listOf(true, true, false, false), items.take(4).map { it.correct }, "a blank item did not score")
        assertEquals("C", items[2].accepted, "a wrong item carries the right letter")
        assertEquals(1, items.first().number)
    }

    @Test
    fun aMultipleMarkReadsAsBlankAndWithoutAKeyNothingIsJudged() {
        val items = onlineAnswerItems("*" + "A".repeat(19), null)
        assertNull(items.first().chosen)
        assertNull(items.first().correct, "no key: not judged")
        assertEquals("", items.first().accepted)
    }

    @Test
    fun theCountsAndFiltersSeparateRightWrongAndBlankItems() {
        val key = scanTestKey(answers = "ABCD" + "A".repeat(16))
        val items = onlineAnswerItems("ABD_" + "A".repeat(16), key)
        assertEquals(OnlineAnswerCounts(correct = 18, wrong = 1, blank = 1), onlineAnswerCounts(items))
        assertEquals(listOf(3), items.filter { OnlineAnswerFilter.Wrong.matches(it) }.map { it.number }, "a blank item is not a wrong one")
        assertEquals(listOf(4), items.filter { OnlineAnswerFilter.Blank.matches(it) }.map { it.number })
        assertEquals(18, items.count { OnlineAnswerFilter.Correct.matches(it) })
        assertEquals(20, items.count { OnlineAnswerFilter.All.matches(it) })
    }

    @Test
    fun eachFilterHasItsOwnMessageForWhenNothingMatches() {
        assertEquals("No wrong answer", OnlineAnswerFilter.Wrong.nothing)
        assertEquals("No correct answer", OnlineAnswerFilter.Correct.nothing)
        assertEquals("No blank answer", OnlineAnswerFilter.Blank.nothing)
    }
}
