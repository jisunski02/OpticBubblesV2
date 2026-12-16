package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The questionnaire library given a hand-made State: what a key card shows, what the open button calls, and which Intent a filter chip sends. No server. */
@OptIn(ExperimentalTestApi::class)
class FacultyQuestionnairesScreenTest {
    private val math = SubjectRef("S1", "Mathematics")
    private val state = FacultyQuestionnairesState(
        loading = false, loaded = true, subjects = listOf(math),
        keys = listOf(
            FacultyQuestionnairesKey("K1", "Quiz 1", math, 10, 4, FacultyAssessmentsProgress("K1", 3, 10, false)),
            FacultyQuestionnairesKey("K2", "Quiz 2", math, 20, 4, FacultyAssessmentsProgress("K2", 20, 20, true)),
        ),
    )

    @Test
    fun aKeyCardShowsItsProgressAndItsStatus() = runComposeUiTest {
        setContent { OpticTheme { FacultyQuestionnairesScreen(state, {}, { _, _ -> }, {}) } }

        onNodeWithTag("qlib:key:K1").assertExists()
        onNodeWithText("3 of 10 written").assertExists()
        onNodeWithText("20 of 20 written").assertExists()
        // Both keys have something written, so both cards say Edit.
        onAllNodesWithText("Edit questions").assertCountEquals(2)
    }

    @Test
    fun tappingTheOpenButtonCallsTheEditorWithTheKey() = runComposeUiTest {
        val opened = mutableListOf<Pair<String, String>>()
        setContent { OpticTheme { FacultyQuestionnairesScreen(state, {}, { keyId, keyName -> opened += keyId to keyName }, {}) } }

        onNodeWithTag("qlib:key:K1:open").performClick()

        assertEquals(listOf("K1" to "Quiz 1"), opened)
    }

    @Test
    fun theFilterChipsAndTheSubjectHeadingSendIntents() = runComposeUiTest {
        val sent = mutableListOf<FacultyQuestionnairesIntent>()
        setContent { OpticTheme { FacultyQuestionnairesScreen(state, { sent += it }, { _, _ -> }, {}) } }

        onNodeWithTag("qlib:filter:Ready").performClick()
        onNodeWithTag("qlib:filter:ToFinish").performClick()
        onNodeWithTag("qlib:subject:S1").performClick()

        assertEquals(
            listOf<FacultyQuestionnairesIntent>(
                FacultyQuestionnairesIntent.PickFilter(FacultyQuestionnairesFilter.Ready),
                FacultyQuestionnairesIntent.PickFilter(FacultyQuestionnairesFilter.ToFinish),
                FacultyQuestionnairesIntent.ToggleSubject("S1"),
            ),
            sent,
        )
    }
}
