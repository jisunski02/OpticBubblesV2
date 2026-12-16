package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.jaysonguillen.opticbubbles.network.Capability
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The superadmin-only screens given a hand-made State: what they show, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class SuperadminScreensStatelessTest {
    @Test
    fun theRolesMatrixShowsTheSwitchesAndFlippingOneSendsTheFlip() = runComposeUiTest {
        val sent = mutableListOf<SuperadminPermissionsIntent>()
        val matrix = mapOf("faculty" to mapOf(Capabilities.RELEASE_NOW to Capability(allowed = true)))
        setContent { OpticTheme { SuperadminPermissionsScreen(SuperadminPermissionsState(matrix = matrix), { sent += it }, {}) } }

        onAllNodesWithText("Release results right away")[0].assertExists()
        onAllNodes(isToggleable())[0].performClick()

        assertEquals(1, sent.size)
        // The first switch of the faculty group is "make answer keys", which the matrix does not list, so it is off and flipping it turns it on.
        assertEquals(SuperadminPermissionsIntent.Flip("faculty", Capabilities.MANAGE_KEYS, true, false), sent.single())
    }

    @Test
    fun theActivityLogOffersTheCheckThatNothingWasChanged() = runComposeUiTest {
        val sent = mutableListOf<SuperadminAuditIntent>()
        setContent { OpticTheme { SuperadminAuditScreen(SuperadminAuditState(loading = false), { sent += it }, {}) } }

        onNodeWithText("Check that nothing was changed").performClick()

        assertEquals(listOf<SuperadminAuditIntent>(SuperadminAuditIntent.Verify), sent)
    }

    @Test
    fun theCalendarOffersANewYear() = runComposeUiTest {
        val sent = mutableListOf<SuperadminCalendarIntent>()
        setContent { OpticTheme { SuperadminCalendarScreen(SuperadminCalendarState(loading = false, years = emptyList()), { sent += it }, {}) } }

        onNodeWithText("New school year").performClick()

        assertEquals(listOf<SuperadminCalendarIntent>(SuperadminCalendarIntent.AskNewYear), sent)
    }
}
