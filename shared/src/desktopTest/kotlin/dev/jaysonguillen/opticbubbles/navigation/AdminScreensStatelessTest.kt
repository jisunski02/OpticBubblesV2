package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The admin-level screens given a hand-made State: what they show, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class AdminScreensStatelessTest {
    @Test
    fun peopleOffersToInviteSomeone() = runComposeUiTest {
        val sent = mutableListOf<AdminPeopleIntent>()
        setContent { OpticTheme { AdminPeopleScreen(AdminPeopleState(users = emptyList(), invitations = emptyList()), "admin", "U", { sent += it }, {}) } }

        onNodeWithText("Invite someone").performClick()

        assertEquals(listOf<AdminPeopleIntent>(AdminPeopleIntent.OpenInvite), sent)
    }

    @Test
    fun correctionsSaysWhenNothingIsWaiting() = runComposeUiTest {
        setContent { OpticTheme { AdminCorrectionsScreen(AdminCorrectionsState(loading = false, waiting = emptyList()), {}, {}) } }

        onNodeWithText("Nothing is waiting for you.").assertExists()
    }

    @Test
    fun facultyFeaturesShowsTheBoardSwitchTheScanningSwitchAndOneForEachTeacherAndTheyAreHeldOffWhenScanningIsOffForAll() = runComposeUiTest {
        val sent = mutableListOf<AdminFacultyFeaturesIntent>()
        val teacher = AdminScanningTeacher("T1", "Mr. Reyes", "reyes@school.test")
        val data = AdminFacultyFeaturesData(
            listOf(AdminFacultyFeature(Capabilities.BOARD_EXAMS, "Board exams", true), AdminFacultyFeature(Capabilities.SCAN_SHEETS, "Scanning sheets", true)), listOf(teacher),
        )
        var state = AdminFacultyFeaturesState(loading = false, data = data)
        setContent { OpticTheme { AdminFacultyFeaturesScreen(state, { sent += it }, {}) } }

        onNodeWithText("Board exams").assertExists()
        onNodeWithText("Mr. Reyes").assertExists()
        onNodeWithTag("feature:board_exams").performClick()
        onNodeWithTag("teacher:T1").performClick()

        assertEquals(
            listOf<AdminFacultyFeaturesIntent>(AdminFacultyFeaturesIntent.ToggleFeature(Capabilities.BOARD_EXAMS, false), AdminFacultyFeaturesIntent.ToggleTeacher("T1", false)), sent,
        )
    }

    @Test
    fun withScanningOffForAllTheTeachersSwitchesAreDisabledAndSayWhy() = runComposeUiTest {
        val data = AdminFacultyFeaturesData(
            listOf(AdminFacultyFeature(Capabilities.SCAN_SHEETS, "Scanning sheets", false)), listOf(AdminScanningTeacher("T1", "Mr. Reyes", "reyes@school.test")),
        )
        setContent { OpticTheme { AdminFacultyFeaturesScreen(AdminFacultyFeaturesState(loading = false, data = data), {}, {}) } }

        onNodeWithText("Off for all faculty").assertExists()
        onNodeWithTag("teacher:T1").assertIsNotEnabled()
    }
}
