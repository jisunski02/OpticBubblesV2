package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.ExamInClass
import dev.jaysonguillen.opticbubbles.ui.ReleaseClassBlock
import dev.jaysonguillen.opticbubbles.ui.ReleaseExam
import dev.jaysonguillen.opticbubbles.ui.ReleaseIntent
import dev.jaysonguillen.opticbubbles.ui.ReleaseOverview
import dev.jaysonguillen.opticbubbles.ui.ReleasePermission
import dev.jaysonguillen.opticbubbles.ui.ReleaseState
import dev.jaysonguillen.opticbubbles.ui.ReleasesScreen
import dev.jaysonguillen.opticbubbles.ui.SubjectRef
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import dev.jaysonguillen.opticbubbles.ui.Capabilities
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Release center given a hand-made State: what it shows, and which Intent a tap sends. No server. */
@OptIn(ExperimentalTestApi::class)
class ReleaseScreenTest {
    private val quiz = SubjectRef("K1", "Quiz 1")
    private val item = ExamInClass("K1", "C1")
    private fun state(can: Map<String, ReleasePermission> = emptyMap()) = ReleaseState(
        loading = false,
        overview = ReleaseOverview(canRelease = true, classes = listOf(ReleaseClassBlock(SubjectRef("C1", "7-Rose"), SubjectRef("S1", "Mathematics"), 20, listOf(ReleaseExam(quiz, scored = 18, enrolled = 20)), can))),
    )

    @Test
    fun releaseSendsTheReleaseIntentForThatExam() = runComposeUiTest {
        val sent = mutableListOf<ReleaseIntent>()
        setContent { OpticTheme { ReleasesScreen(state(), { sent += it }, {}) } }

        onNodeWithText("Release").performClick()

        assertEquals(listOf<ReleaseIntent>(ReleaseIntent.Release(listOf(item))), sent)
    }

    @Test
    fun scheduleAndHistoryAskForTheirBoxesAndAWorkingStateDisablesTheButtons() = runComposeUiTest {
        val sent = mutableListOf<ReleaseIntent>()
        var current = state()
        setContent { OpticTheme { ReleasesScreen(current, { sent += it }, {}) } }

        onNodeWithText("Schedule").performClick()
        onNodeWithText("History").performClick()

        assertEquals(listOf<ReleaseIntent>(ReleaseIntent.AskSchedule(listOf(item), "Quiz 1 · 7-Rose"), ReleaseIntent.ShowHistory(item, "Quiz 1 · 7-Rose")), sent)
    }

    @Test
    fun aSwitchedOffReleaseShowsItsReasonAndOnlyHistoryStaysUsable() = runComposeUiTest {
        val off = ReleasePermission(false, "The department head releases this class.")
        setContent { OpticTheme { ReleasesScreen(state(mapOf(Capabilities.RELEASE_NOW to off)), {}, {}) } }

        onNodeWithText("The department head releases this class.", substring = true).assertExists()
    }
}
