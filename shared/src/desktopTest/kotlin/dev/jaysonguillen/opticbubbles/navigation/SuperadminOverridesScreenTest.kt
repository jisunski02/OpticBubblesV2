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

/** The Exceptions screen given a hand-made State: what it shows, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class SuperadminOverridesScreenTest {
    private val entries = listOf(
        SuperadminOverridesEntry("O1", "scan_sheets", SuperadminOverridesScope("class", "C1", "Math · 7-Rose"), false, "Exam week", "Sue", "2026-12-01T08:00:00Z"),
        SuperadminOverridesEntry("O2", "board_exams", SuperadminOverridesScope("user", "U1", "Mia"), true, null, "Sue", "2026-12-02T08:00:00Z"),
    )

    @Test
    fun theCardsShowTheExceptionsAndTheButtonsSendTheirIntents() = runComposeUiTest {
        val sent = mutableListOf<SuperadminOverridesIntent>()
        setContent { OpticTheme { SuperadminOverridesScreen(SuperadminOverridesState(loading = false, entries = entries), { sent += it }, {}) } }

        onNodeWithTag("override:O1").assertExists()
        onNodeWithText("Scanning sheets is off for class Math · 7-Rose").assertExists()
        onNodeWithTag("override:O1:remove").performClick()
        onNodeWithTag("override:filter:People").performClick()
        onNodeWithTag("override:add").performClick()

        assertEquals(
            listOf(SuperadminOverridesIntent.Remove("O1"), SuperadminOverridesIntent.PickFilter(SuperadminOverridesFilter.People), SuperadminOverridesIntent.OpenAdd),
            sent,
        )
    }

    @Test
    fun theDialogSendsTheDraftIntentsAndSaveSendsOnceTheDraftIsComplete() = runComposeUiTest {
        val sent = mutableListOf<SuperadminOverridesIntent>()
        val target = SuperadminOverridesTarget(SuperadminOverridesScopeType.Class, "C1", "Math · 7-Rose")
        val draft = SuperadminOverridesDraft(Capabilities.SCAN_SHEETS, SuperadminOverridesScopeType.Class, target)
        val choices = SuperadminOverridesChoices(emptyList(), listOf(target), emptyList())
        setContent { OpticTheme { SuperadminOverridesScreen(SuperadminOverridesState(loading = false, entries = entries, draft = draft, choices = choices), { sent += it }, {}) } }

        onNodeWithTag("override:setting:on").performClick()
        onNodeWithTag("override:save").performClick()

        assertEquals(listOf<SuperadminOverridesIntent>(SuperadminOverridesIntent.ChangeDraft(draft.copy(allowed = true)), SuperadminOverridesIntent.SaveDraft), sent)
    }
}
