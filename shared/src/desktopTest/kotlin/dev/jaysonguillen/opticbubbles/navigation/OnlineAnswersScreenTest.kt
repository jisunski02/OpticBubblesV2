package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.OnlineAnswersScreen
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test

/** An online score lists the student's answers; a wrong one can show and hide its right letter. */
@OptIn(ExperimentalTestApi::class)
class OnlineAnswersScreenTest {
    private val key = AnswerKey(1, 1, "Quiz 1", SheetSpec(20, 4), "ABCD" + "A".repeat(16))

    @Test
    fun aWrongItemShowsItsRightAnswerOnlyWhenToggled() = runComposeUiTest {
        setContent { OpticTheme { OnlineAnswersScreen("Ana · 3/4", "ABD_" + "A".repeat(16), key, onBack = {}) } }

        onNodeWithTag("online-item:3").assertExists()
        onNodeWithTag("online-right:3", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("online-item:3").performClick()
        onNodeWithTag("online-right:3", useUnmergedTree = true).assertExists()
        onNodeWithTag("online-item:3").performClick()
        onNodeWithTag("online-right:3", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("online-toggle:1", useUnmergedTree = true).assertDoesNotExist()          // a right item has nothing to reveal
    }

    @Test
    fun theSwitchLaysTheKeyUnderEveryItemAndTheChipsFilterTheList() = runComposeUiTest {
        setContent { OpticTheme { OnlineAnswersScreen("Ana · 18/20", "ABD_" + "A".repeat(16), key, onBack = {}) } }

        onNodeWithTag("online-right:1", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("online-show-all").performClick()
        onNodeWithTag("online-right:1", useUnmergedTree = true).assertExists()
        onNodeWithTag("online-right:3", useUnmergedTree = true).assertExists()

        onNodeWithTag("online-filter:Wrong").performClick()
        onNodeWithTag("online-item:3").assertExists()
        onNodeWithTag("online-item:1").assertDoesNotExist()
        onNodeWithTag("online-filter:All").performClick()
        onNodeWithTag("online-item:1").assertExists()
    }

    @Test
    fun aFilterWithNothingInItShowsItsMessage() = runComposeUiTest {
        setContent { OpticTheme { OnlineAnswersScreen("Ana · 20/20", "ABCD" + "A".repeat(16), key, onBack = {}) } }

        onNodeWithTag("online-empty").assertDoesNotExist()
        onNodeWithTag("online-filter:Wrong").performClick()
        onNodeWithText("No wrong answer").assertExists()
        onNodeWithTag("online-filter:Blank").performClick()
        onNodeWithText("No blank answer").assertExists()
        onNodeWithTag("online-filter:Correct").performClick()
        onNodeWithTag("online-empty").assertDoesNotExist()
        onNodeWithText("Correct").assertExists()          // the chip and the count both say Correct, not Right
    }
}
