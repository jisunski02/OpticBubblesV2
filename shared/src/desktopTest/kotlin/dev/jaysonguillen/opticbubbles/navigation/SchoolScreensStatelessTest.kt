package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.network.Capability
import dev.jaysonguillen.opticbubbles.ui.AuditIntent
import dev.jaysonguillen.opticbubbles.ui.AuditScreen
import dev.jaysonguillen.opticbubbles.ui.AuditState
import dev.jaysonguillen.opticbubbles.ui.CalendarIntent
import dev.jaysonguillen.opticbubbles.ui.CalendarScreen
import dev.jaysonguillen.opticbubbles.ui.CalendarState
import dev.jaysonguillen.opticbubbles.ui.Capabilities
import dev.jaysonguillen.opticbubbles.ui.CorrectionsScreen
import dev.jaysonguillen.opticbubbles.ui.CorrectionsState
import dev.jaysonguillen.opticbubbles.ui.PeopleIntent
import dev.jaysonguillen.opticbubbles.ui.PeopleScreen
import dev.jaysonguillen.opticbubbles.ui.PeopleState
import dev.jaysonguillen.opticbubbles.ui.PermissionsIntent
import dev.jaysonguillen.opticbubbles.ui.PermissionsScreen
import dev.jaysonguillen.opticbubbles.ui.PermissionsState
import dev.jaysonguillen.opticbubbles.ui.StudentLinksScreen
import dev.jaysonguillen.opticbubbles.ui.StudentLinksState
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The school screens moved to MVI, each given a hand-made State: what it shows, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class SchoolScreensStatelessTest {
    @Test
    fun peopleOffersToInviteSomeoneAndSaysWhenThereIsNobodyYet() = runComposeUiTest {
        val sent = mutableListOf<PeopleIntent>()
        setContent { OpticTheme { PeopleScreen(PeopleState(users = emptyList(), invitations = emptyList()), "admin", "U", { sent += it }, {}) } }

        onNodeWithText("Invite someone").performClick()

        assertEquals(listOf<PeopleIntent>(PeopleIntent.OpenInvite), sent)
    }

    @Test
    fun anAdminSeesTheRolesMatrixAndFlippingASwitchSendsTheFlip() = runComposeUiTest {
        val sent = mutableListOf<PermissionsIntent>()
        val matrix = mapOf("faculty" to mapOf(Capabilities.RELEASE_NOW to Capability(allowed = true)))
        setContent { OpticTheme { PermissionsScreen(PermissionsState(matrix = matrix), { sent += it }, {}) } }

        onAllNodesWithText("Release results right away")[0].assertExists()
        onAllNodes(isToggleable())[0].performClick()

        assertEquals(1, sent.size)
        // The first switch of the faculty group is "make answer keys", which the matrix does not list, so it is off and flipping it turns it on.
        assertEquals(PermissionsIntent.Flip("faculty", Capabilities.MANAGE_KEYS, true, false), sent.single())
    }

    @Test
    fun theActivityLogOffersTheCheckThatNothingWasChanged() = runComposeUiTest {
        val sent = mutableListOf<AuditIntent>()
        setContent { OpticTheme { AuditScreen(AuditState(loading = false), { sent += it }, {}) } }

        onNodeWithText("Check that nothing was changed").performClick()

        assertEquals(listOf<AuditIntent>(AuditIntent.Verify), sent)
    }

    @Test
    fun theCalendarOffersANewYear() = runComposeUiTest {
        val sent = mutableListOf<CalendarIntent>()
        setContent { OpticTheme { CalendarScreen(CalendarState(loading = false, years = emptyList()), { sent += it }, {}) } }

        onNodeWithText("New school year").performClick()

        assertEquals(listOf<CalendarIntent>(CalendarIntent.AskNewYear), sent)
    }

    @Test
    fun correctionsSaysWhenNothingIsWaiting() = runComposeUiTest {
        setContent { OpticTheme { CorrectionsScreen(CorrectionsState(loading = false, waiting = emptyList()), {}, {}) } }

        onNodeWithText("Nothing is waiting for you.").assertExists()
    }

    @Test
    fun studentLinksShowsItsTitleForAnEmptySchool() = runComposeUiTest {
        setContent { OpticTheme { StudentLinksScreen(StudentLinksState(loading = false, subjects = emptyList()), {}, {}) } }

        onNodeWithText("Student links").assertExists()
    }
}
