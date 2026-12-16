package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.DisputedItem
import dev.jaysonguillen.opticbubbles.ui.RecheckAnswer
import dev.jaysonguillen.opticbubbles.ui.RecheckCounts
import dev.jaysonguillen.opticbubbles.ui.RecheckItem
import dev.jaysonguillen.opticbubbles.ui.RecheckQueue
import dev.jaysonguillen.opticbubbles.ui.RecheckRules
import dev.jaysonguillen.opticbubbles.ui.RecheckStudent
import dev.jaysonguillen.opticbubbles.ui.FacultyRecheckIntent
import dev.jaysonguillen.opticbubbles.ui.FacultyRecheckScreen
import dev.jaysonguillen.opticbubbles.ui.FacultyRecheckState
import dev.jaysonguillen.opticbubbles.ui.SubjectRef
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The recheck queue screen, given a hand-made State: what it shows, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class FacultyRecheckScreenTest {
    private val request = RecheckItem("R1", "open", null, "I shaded B.", RecheckStudent("Ana Cruz"), "Quiz 1", SubjectRef("C1", "7-Rose"), "Mathematics", score = 16, total = 20,
        items = listOf(DisputedItem(3, "A", "C"), DisputedItem(4, "_", "D")))
    private val state = FacultyRecheckState(false, RecheckQueue(RecheckCounts(open = 1), RecheckRules(), listOf(request)), rules = RecheckRules())

    @Test
    fun theQueueShowsWhatTheStudentSaidAndEachAnswerSendsItsIntent() = runComposeUiTest {
        val sent = mutableListOf<FacultyRecheckIntent>()
        setContent { OpticTheme { FacultyRecheckScreen(state, canChangeRules = false, { sent += it }, {}) } }

        onNodeWithText("“I shaded B.”").assertExists()
        onNodeWithText("Item 3: scanned A · key C\nItem 4: scanned no answer · key D").assertExists()
        onNodeWithText("Decline").performClick()

        assertEquals(listOf<FacultyRecheckIntent>(FacultyRecheckIntent.Ask(request, RecheckAnswer.Decline)), sent)
        assertTrue(onAllNodesWithText("Rules for students").fetchSemanticsNodes().isEmpty(), "the rules are the admin's")
    }

    @Test
    fun correctingShowsTheLettersOfEachDisputedItemAndTapOneSendsTheFix() = runComposeUiTest {
        val sent = mutableListOf<FacultyRecheckIntent>()
        val dialog = dev.jaysonguillen.opticbubbles.ui.FacultyRecheckDialog(request, RecheckAnswer.ScoreChanged)
        setContent { OpticTheme { FacultyRecheckScreen(state.copy(dialog = dialog), canChangeRules = false, { sent += it }, {}) } }

        onNodeWithText("Item 3: scanned A · key C", substring = false).assertExists()
        onAllNodesWithText("C")[0].performClick()

        assertEquals(listOf<FacultyRecheckIntent>(FacultyRecheckIntent.Fix(3, "C")), sent)
    }

    @Test
    fun anAdminSeesTheRulesAndChangingOneSendsTheNewRules() = runComposeUiTest {
        val sent = mutableListOf<FacultyRecheckIntent>()
        setContent { OpticTheme { FacultyRecheckScreen(state, canChangeRules = true, { sent += it }, {}) } }

        onNodeWithText("Rules for students").assertExists()
        onAllNodesWithText("+")[0].performClick()

        assertEquals(listOf<FacultyRecheckIntent>(FacultyRecheckIntent.ChangeRules(RecheckRules(8, 3))), sent)
    }
}
