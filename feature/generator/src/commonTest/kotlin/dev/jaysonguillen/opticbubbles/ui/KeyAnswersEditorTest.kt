package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class KeyAnswersEditorTest {
    @Test
    fun withOneRightAnswerTappingAnotherLetterReplacesItAndTappingTheSameOneClearsIt() {
        assertEquals("B", toggleLetter("A", 'B', 1))
        assertEquals("", toggleLetter("A", 'A', 1))
        assertEquals("C", toggleLetter("", 'C', 1))
    }

    @Test
    fun whenSeveralAreAllowedLettersAreAddedInAlphabeticalOrderAndRemovedAgain() {
        assertEquals("AC", toggleLetter("C", 'A', 2))
        assertEquals("A", toggleLetter("AC", 'C', 2))
        assertEquals("ABC", toggleLetter("AB", 'C', 3))
    }

    @Test
    fun onceTheMostAreChosenTheNextOnePushesOutTheFirst() {
        assertEquals("BC", toggleLetter("AB", 'C', 2))
        assertEquals("CD", toggleLetter("BC", 'D', 2))
    }

    @Test
    fun theChangesAreCountedAgainstWhatTheKeyHadAndUnsetItemsAreCounted() {
        val original = listOf("A", "B", "C", "")
        assertEquals(0 to 1, answerChanges(original, original))
        assertEquals(2 to 0, answerChanges(listOf("B", "B", "C", "D"), original), "item 1 changed and item 4 got an answer")
        assertEquals(1 to 1, answerChanges(listOf("A", "B", "D", ""), original))
    }
}
