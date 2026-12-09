package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.performClick
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.KeyAnswersEditor
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The list of letters used to change a school key, driven the way a person drives it: several taps one after another, on different items. */
@OptIn(ExperimentalTestApi::class)
class KeyAnswersEditorScreenTest {
    private val original = List(20) { listOf("A", "B", "C", "D")[it % 4] }

    @Test
    fun changesMadeOnOneItemSurviveChoosingAnswersOnOtherItemsAndEachStaysMarkedAsChanged() = runComposeUiTest {
        var answers by mutableStateOf(original)
        setContent {
            OpticTheme {
                KeyAnswersEditor(
                    "Quiz 1", SheetSpec(20, 4), answers, original, 1,
                    onAnswers = { answers = it },
                    onBack = {}, saveEnabled = true, saving = false, onSave = {},
                )
            }
        }
        fun tap(item: Int, letter: String) {
            // Items are laid out in order and each shows A, B, C, D, so the letter's node is item * 4 + position.
            onAllNodesWithText(letter)[item].performClick()
            Snapshot.sendApplyNotifications()
            waitForIdle()
        }

        tap(0, "B")                                             // item 1: A to B
        assertEquals("B", answers[0])
        tap(1, "A")                                             // item 2: B to A, which must not undo item 1
        assertEquals(listOf("B", "A"), answers.take(2), "the first change is still there after changing another item")
        tap(0, "C")                                             // item 1 again: B to C, which must not undo item 2
        assertEquals(listOf("C", "A"), answers.take(2))
        tap(2, "D")
        assertEquals(listOf("C", "A", "D"), answers.take(3))
        assertEquals(3, answers.indices.count { answers[it] != original[it] }, "every change is kept")
        tap(0, "A")                                             // back to what item 1 was: it is no longer a change, the others still are
        assertEquals(2, answers.indices.count { answers[it] != original[it] })
    }

    @Test
    fun aKeyThatTakesUpToTwoAnswersLetsASecondLetterBeTappedOnAnyItem() = runComposeUiTest {
        var answers by mutableStateOf(original)
        setContent {
            OpticTheme {
                KeyAnswersEditor(
                    "Quiz 1", SheetSpec(20, 4), answers, original, 2,
                    onAnswers = { answers = it },
                    onBack = {}, saveEnabled = true, saving = false, onSave = {},
                )
            }
        }
        fun tap(item: Int, letter: String) {
            onAllNodesWithText(letter)[item].performClick()
            Snapshot.sendApplyNotifications()
            waitForIdle()
        }

        tap(0, "B")                                             // item 1 was A: now A and B
        assertEquals("AB", answers[0])
        tap(0, "C")                                             // a third pushes the first out: B and C
        assertEquals("BC", answers[0])
        tap(0, "B")                                             // tapping a chosen letter takes it off
        assertEquals("C", answers[0])
        tap(1, "C")                                             // item 2 was B: now B and C, and item 1 is untouched
        assertEquals(listOf("C", "BC"), answers.take(2))
    }
}
