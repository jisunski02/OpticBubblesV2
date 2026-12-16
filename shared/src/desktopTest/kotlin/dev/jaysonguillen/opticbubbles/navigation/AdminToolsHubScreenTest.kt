package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** An admin's tools hub given a hand-made State. No server. */
@OptIn(ExperimentalTestApi::class)
class AdminToolsHubScreenTest {
    @Test
    fun anAdminSeesResultsAndYourSchoolButNoControlsAndCountsBecomeBadgesAndChips() = runComposeUiTest {
        val opened = mutableListOf<SchoolArea>()
        val state = ToolsHubState(mapOf(SchoolArea.Releases to 3, SchoolArea.Rechecks to 1, SchoolArea.Corrections to 0))
        setContent { OpticTheme { AdminToolsHubScreen(state, adminToolAreas(), "Demo School", { opened += it }, {}) } }

        onNodeWithText("Admin tools").assertExists()
        onNodeWithText("Results").assertExists()
        onNodeWithText("Your school").assertExists()
        assertTrue(onAllNodesWithText("Control").fetchSemanticsNodes().isEmpty())
        onNodeWithText("4 things need your attention.").assertExists()
        onNodeWithText("3 exams waiting to be released").assertExists()
        assertTrue(onAllNodesWithText("0 corrections to approve").fetchSemanticsNodes().isEmpty(), "nothing waiting, no chip")
        onNodeWithTag("attention:Releases").performClick()

        assertEquals(listOf(SchoolArea.Releases), opened)
    }
}
