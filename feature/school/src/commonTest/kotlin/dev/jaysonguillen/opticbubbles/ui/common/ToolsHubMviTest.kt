package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shared part of every role's tools hub: how areas are worded, the counts, the reducer and the store. The role-specific parts are in the Faculty, Admin and Superadmin hub tests. */
@OptIn(ExperimentalCoroutinesApi::class)
class ToolsHubMviTest {
    private val everyArea = SchoolArea.entries.toList()

    @Test
    fun everyAreaHasItsNameAndLineAndAnAdminAndAFacultyMemberReadThePeopleLineTheirOwnWay() {
        for (area in everyArea) assertTrue(toolsHubCopy(area, "admin").let { it.title.isNotBlank() && it.text.isNotBlank() }, area.name)
        assertEquals("Release results", toolsHubCopy(SchoolArea.Releases, "faculty").title)
        assertEquals("Invite admins and faculty, switch accounts off or on, and sign people out.", toolsHubCopy(SchoolArea.People, "superadmin").text)
        assertEquals("Invite faculty and see who is in your school.", toolsHubCopy(SchoolArea.People, "admin").text)
    }

    @Test
    fun onlyThreeAreasHaveACountAndItsWordsAgreeWithTheNumber() {
        assertEquals("exam waiting to be released", SchoolArea.Releases.countLabel(1))
        assertEquals("exams waiting to be released", SchoolArea.Releases.countLabel(4))
        assertEquals("recheck request waiting", SchoolArea.Rechecks.countLabel(1))
        assertEquals("corrections to approve", SchoolArea.Corrections.countLabel(2))
        assertNull(SchoolArea.People.countLabel(3))
        assertNull(SchoolArea.StudentLinks.countLabel(3))
        assertEquals("You are all caught up.", toolsHubAttentionLine(0))
        assertEquals("1 thing needs your attention.", toolsHubAttentionLine(1))
        assertEquals("5 things need your attention.", toolsHubAttentionLine(5))
    }

    @Test
    fun theStateTotalsOnlyWhatWaitsAndIgnoresZerosAndAreasWithoutACount() {
        val state = ToolsHubState(mapOf(SchoolArea.Releases to 3, SchoolArea.Rechecks to 0, SchoolArea.Corrections to 2, SchoolArea.People to 9))

        assertEquals(listOf(SchoolArea.Releases to 3, SchoolArea.Corrections to 2), state.attention)
        assertEquals(5, state.total)
        assertEquals(0, ToolsHubState().total)
    }

    @Test
    fun aCountThatCouldNotBeReadThisTimeKeepsTheNumberItHad() {
        var state = reduceToolsHub(ToolsHubState(), ToolsHubResult.Counted(mapOf(SchoolArea.Releases to 3, SchoolArea.Rechecks to 1)))
        state = reduceToolsHub(state, ToolsHubResult.Counted(mapOf(SchoolArea.Rechecks to 0)))

        assertEquals(mapOf(SchoolArea.Releases to 3, SchoolArea.Rechecks to 0), state.counts)
    }

    private class FakeHub(val failing: Set<SchoolArea> = emptySet()) : ToolsHubCountsRepository {
        val asked = mutableListOf<SchoolArea>()
        private fun read(area: SchoolArea, value: Int): Int {
            asked += area
            if (area in failing) throw IllegalStateException("down")
            return value
        }
        override suspend fun examsWaitingToRelease() = read(SchoolArea.Releases, 4)
        override suspend fun rechecksWaiting() = read(SchoolArea.Rechecks, 2)
        override suspend fun correctionsWaiting() = read(SchoolArea.Corrections, 1)
    }

    @Test
    fun countsAreAskedForOnlyForTheAreasThePersonHasAndOneFailureLeavesTheOthers() = runTest {
        val fake = FakeHub(failing = setOf(SchoolArea.Rechecks))

        val counts = LoadToolsHubCounts(fake)(listOf(SchoolArea.Releases, SchoolArea.Rechecks, SchoolArea.StudentLinks))

        assertEquals(mapOf(SchoolArea.Releases to 4), counts, "Rechecks could not be read, Corrections is not theirs")
        assertEquals(listOf(SchoolArea.Releases, SchoolArea.Rechecks), fake.asked, "corrections were never asked for")
    }

    @Test
    fun theStoreReadsTheCountsOnStartAndAgainWhenTheHubIsShownAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeHub()
        val store = ToolsHubStore(LoadToolsHubCounts(fake), everyArea, backgroundScope)

        store.onIntent(ToolsHubIntent.Start)
        assertEquals(7, store.state.value.total)
        store.onIntent(ToolsHubIntent.Start)

        assertEquals(6, fake.asked.size, "asked for again, quietly: the numbers stayed on screen")
        assertEquals(7, store.state.value.total)
    }
}
