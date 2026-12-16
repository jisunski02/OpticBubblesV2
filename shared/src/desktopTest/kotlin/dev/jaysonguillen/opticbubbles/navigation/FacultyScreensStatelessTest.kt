package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The faculty-level screens given a hand-made State: what they show. (The Release center and Recheck requests have their own tests.) No server. */
@OptIn(ExperimentalTestApi::class)
class FacultyScreensStatelessTest {
    @Test
    fun studentLinksShowsItsTitleForAnEmptySchool() = runComposeUiTest {
        setContent { OpticTheme { FacultyStudentLinksScreen(FacultyStudentLinksState(loading = false, subjects = emptyList()), {}, {}) } }

        onNodeWithText("Student links").assertExists()
    }
}
