package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A teacher's tools hub given a hand-made State. No server. */
@OptIn(ExperimentalTestApi::class)
class FacultyToolsHubScreenTest {
    @Test
    fun aTeacherSeesOnlyTheResultsToolsAndTappingATileOpensThatArea() = runComposeUiTest {
        val opened = mutableListOf<SchoolArea>()
        val areas = facultyToolAreas { true }
        setContent { OpticTheme { FacultyToolsHubScreen(ToolsHubState(), areas, "Demo School", { opened += it }, {}) } }

        onNodeWithText("Results").assertExists()
        onNodeWithText("Faculty tools").assertExists()
        onNodeWithText("Student links").assertExists()
        onNodeWithText("Recheck requests").assertExists()
        assertTrue(onAllNodesWithText("People").fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("Your school").fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("Control").fetchSemanticsNodes().isEmpty())
        onNodeWithTag("area:Rechecks").performScrollTo().performClick()

        assertEquals(listOf(SchoolArea.Rechecks), opened)
    }

    @Test
    fun whatWaitsIsInTheHeaderAndAChipOpensItsAreaAndTheIdleLineIsTheTeachers() = runComposeUiTest {
        val opened = mutableListOf<SchoolArea>()
        setContent { OpticTheme { FacultyToolsHubScreen(ToolsHubState(mapOf(SchoolArea.Rechecks to 2)), facultyToolAreas { true }, "Demo School", { opened += it }, {}) } }

        onNodeWithText("2 things need your attention.").assertExists()
        onNodeWithTag("attention:Rechecks").performClick()
        assertEquals(listOf(SchoolArea.Rechecks), opened)
    }

    @Test
    fun withNothingWaitingTheHeaderSaysSo() = runComposeUiTest {
        setContent { OpticTheme { FacultyToolsHubScreen(ToolsHubState(), facultyToolAreas { true }, "Demo School", {}, {}) } }

        onNodeWithText("You are all caught up.").assertExists()
        onNodeWithText(FacultyToolsHubSpec.idleLine).assertExists()
    }
}
