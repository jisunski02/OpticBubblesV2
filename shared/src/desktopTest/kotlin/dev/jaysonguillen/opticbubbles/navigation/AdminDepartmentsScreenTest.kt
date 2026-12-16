package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Departments screen given a hand-made State: what each role is offered and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class AdminDepartmentsScreenTest {
    private val ana = AdminDepartmentMember("F1", "Ana Cruz", "ana@s.test", online = true, classes = 3)
    private val engineering = AdminDepartment("D1", "College of Engineering", AdminDepartmentPerson("A1", "Dean Reyes"), faculty = 1, active = 1)
    private val business = AdminDepartment("D2", "College of Business Administration")
    private val listState = AdminDepartmentsState(loading = false, departments = listOf(engineering, business))
    private val openState = listState.copy(opened = AdminDepartmentDetail("D1", "College of Engineering", AdminDepartmentPerson("A1", "Dean Reyes"), listOf(ana)))

    @Test
    fun theListShowsEachDepartmentAndTappingOneOpensIt() = runComposeUiTest {
        val sent = mutableListOf<AdminDepartmentsIntent>()
        setContent { OpticTheme { AdminDepartmentsScreen(listState, canEdit = false, { sent += it }, {}) } }

        onNodeWithTag("department:D1").assertExists()
        onNodeWithTag("department:D2").assertExists()
        onNodeWithTag("departments:make").assertDoesNotExist()          // only the superadmin makes departments
        onNodeWithTag("department:D1").performClick()

        assertEquals(listOf<AdminDepartmentsIntent>(AdminDepartmentsIntent.Open("D1")), sent)
    }

    @Test
    fun theSuperadminIsOfferedNewDepartment() = runComposeUiTest {
        val sent = mutableListOf<AdminDepartmentsIntent>()
        setContent { OpticTheme { AdminDepartmentsScreen(listState, canEdit = true, { sent += it }, {}) } }

        onNodeWithTag("departments:make").performClick()

        assertEquals(listOf<AdminDepartmentsIntent>(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Make)), sent)
    }

    @Test
    fun anAdminOpeningADepartmentIsOfferedNoRenameHeadOrArchive() = runComposeUiTest {
        setContent { OpticTheme { AdminDepartmentsScreen(openState, canEdit = false, {}, {}) } }

        onNodeWithTag("department:rename").assertDoesNotExist()
        onNodeWithTag("department:head").assertDoesNotExist()
        onNodeWithTag("department:archive").assertDoesNotExist()
    }

    @Test
    fun theSuperadminOpeningADepartmentIsOfferedRenameHeadAndArchive() = runComposeUiTest {
        val sent = mutableListOf<AdminDepartmentsIntent>()
        setContent { OpticTheme { AdminDepartmentsScreen(openState, canEdit = true, { sent += it }, {}) } }

        onNodeWithTag("department:rename").performClick()
        onNodeWithTag("department:archive").performClick()

        assertEquals(
            listOf<AdminDepartmentsIntent>(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Rename), AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Archive)), sent,
        )
    }

    @Test
    fun anOpenedDepartmentShowsItsFacultyAndAMoveAsksWhereTo() = runComposeUiTest {
        val sent = mutableListOf<AdminDepartmentsIntent>()
        setContent { OpticTheme { AdminDepartmentsScreen(openState, canEdit = false, { sent += it }, {}) } }

        onNodeWithTag("member:F1").assertExists()
        onNodeWithTag("member:move:F1").performClick()

        assertEquals(listOf<AdminDepartmentsIntent>(AdminDepartmentsIntent.Ask(AdminDepartmentsDialog.Move(ana))), sent)
    }

    @Test
    fun theMoveBoxListsTheOtherDepartmentsAndTappingOneMovesThem() = runComposeUiTest {
        val sent = mutableListOf<AdminDepartmentsIntent>()
        setContent { OpticTheme { AdminDepartmentsScreen(openState.copy(dialog = AdminDepartmentsDialog.Move(ana)), canEdit = false, { sent += it }, {}) } }

        onNodeWithTag("move-to:D1").assertDoesNotExist()          // not the one they are in
        onNodeWithTag("move-to:D2").performClick()

        assertEquals(listOf<AdminDepartmentsIntent>(AdminDepartmentsIntent.Move("F1", "D2")), sent)
    }
}
