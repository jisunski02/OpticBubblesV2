package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Questionnaire screen given a hand-made State: what it shows, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class FacultyQuestionnaireScreenTest {
    private fun writtenItem(itemNo: Int) = FacultyQuestionnaireItem(itemNo, "Question $itemNo", null, (1..4).map { FacultyQuestionnaireChoice(it, "Choice $it") })

    private val questionnaire = FacultyQuestionnaire(
        FacultyQuestionnaireKey("K1", "Midterm", 3, 4),
        listOf(writtenItem(1), writtenItem(2), facultyQuestionnaireBlankItem(3, 4)),
        false,
    )

    @Test
    fun tappingAnItemSendsOpenItem() = runComposeUiTest {
        val sent = mutableListOf<FacultyQuestionnaireIntent>()
        setContent { OpticTheme { FacultyQuestionnaireScreen(FacultyQuestionnaireState(loading = false, questionnaire = questionnaire), { sent += it }, {}) } }

        onNodeWithTag("q:item:2").performClick()

        assertEquals(listOf<FacultyQuestionnaireIntent>(FacultyQuestionnaireIntent.OpenItem(2)), sent)
    }

    @Test
    fun saveWaitsUntilTheDraftIsValidAndThenSends() = runComposeUiTest {
        val sent = mutableListOf<FacultyQuestionnaireIntent>()
        val empty = facultyQuestionnaireDraftOf(facultyQuestionnaireBlankItem(3, 4), 4)
        val draft = androidx.compose.runtime.mutableStateOf(empty)
        setContent {
            OpticTheme { FacultyQuestionnaireScreen(FacultyQuestionnaireState(loading = false, questionnaire = questionnaire, draft = draft.value), { sent += it }, {}) }
        }

        onNodeWithTag("q:save").assertIsNotEnabled()

        draft.value = facultyQuestionnaireDraftOf(writtenItem(3), 4)
        waitForIdle()
        onNodeWithTag("q:save").assertIsEnabled().performClick()

        assertEquals(listOf<FacultyQuestionnaireIntent>(FacultyQuestionnaireIntent.Save), sent)
    }

    @Test
    fun theProgressSaysHowManyItemsAreWritten() = runComposeUiTest {
        setContent { OpticTheme { FacultyQuestionnaireScreen(FacultyQuestionnaireState(loading = false, questionnaire = questionnaire), {}, {}) } }

        onNodeWithTag("q:progress").assertTextContains("2 of 3 items written")
        onNodeWithTag("q:ready", useUnmergedTree = true).assertExists()
        onNodeWithText("Not complete yet").assertExists()
    }
}
