package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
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

/** The superadmin's tools hub given a hand-made State. No server. */
@OptIn(ExperimentalTestApi::class)
class SuperadminToolsHubScreenTest {
    @Test
    fun theSuperadminSeesAllThreeGroupsAndTappingAControlOpensIt() = runComposeUiTest {
        val opened = mutableListOf<SchoolArea>()
        setContent { OpticTheme { SuperadminToolsHubScreen(ToolsHubState(), superadminToolAreas(), "Demo School", { opened += it }, {}) } }

        onNodeWithText("Superadmin tools").assertExists()
        onNodeWithText("Results").assertExists()
        onNodeWithText("Your school").assertExists()
        onNodeWithText("Control").assertExists()
        onNodeWithTag("area:Permissions").performScrollTo().performClick()

        assertEquals(listOf(SchoolArea.Permissions), opened)
        onNodeWithText("You are all caught up.").assertExists()
    }
}
