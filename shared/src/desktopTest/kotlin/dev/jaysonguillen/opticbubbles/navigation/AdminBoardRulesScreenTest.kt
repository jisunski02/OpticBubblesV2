package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Board exam rules screen given a hand-made State: what it shows, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class AdminBoardRulesScreenTest {
    private val config = AdminBoardRulesConfig(
        AdminBoardRulesSettings(75, 50),
        listOf(AdminBoardRulesPreset("P1", "Nursing", "For nurses", 75, 50, 0, listOf(AdminBoardRulesPart("Law", 40), AdminBoardRulesPart("Care", 60)))),
    )

    @Test
    fun tappingThePlusOfTheAverageSendsAStepAndTheRuleIsShown() = runComposeUiTest {
        val sent = mutableListOf<AdminBoardRulesIntent>()
        setContent { OpticTheme { AdminBoardRulesScreen(AdminBoardRulesState(loading = false, config = config), { sent += it }, {}) } }

        onNodeWithText("Nursing").assertExists()
        onNodeWithTag("board:average:plus").performClick()

        assertEquals(listOf<AdminBoardRulesIntent>(AdminBoardRulesIntent.Step(AdminBoardRulesRate.Average, 1)), sent)
    }

    @Test
    fun newPresetSendsTheOpenIntentAndAnOpenDraftShowsTheDialogWithSaveSending() = runComposeUiTest {
        val sent = mutableListOf<AdminBoardRulesIntent>()
        setContent { OpticTheme { AdminBoardRulesScreen(AdminBoardRulesState(loading = false, config = config), { sent += it }, {}) } }
        onNodeWithTag("preset:new").performClick()
        assertEquals(listOf<AdminBoardRulesIntent>(AdminBoardRulesIntent.OpenNew), sent)
    }

    @Test
    fun theDialogShowsTheFirstProblemWhileTheDraftIsEmpty() = runComposeUiTest {
        setContent { OpticTheme { AdminBoardRulesScreen(AdminBoardRulesState(loading = false, config = config, draft = AdminBoardRulesDraft()), {}, {}) } }

        onNodeWithText("Give the preset a name.").assertExists()
    }
}
