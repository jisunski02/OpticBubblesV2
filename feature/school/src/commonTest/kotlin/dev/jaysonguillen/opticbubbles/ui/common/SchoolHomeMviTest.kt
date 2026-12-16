package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SchoolHomeMviTest {
    @Test
    fun eachRolesHomeHoldsOnlyWhatThatRoleHasAndNothingTwice() {
        val superadmin = SuperadminHomeSpec.groups.flatMap { it.areas }
        val admin = AdminHomeSpec.groups.flatMap { it.areas }
        assertEquals(superadmin.size, superadmin.toSet().size)
        assertEquals(admin.size, admin.toSet().size)
        assertEquals(superadminToolAreas().toSet(), superadmin.toSet(), "the superadmin's home has every tool")
        assertEquals(adminToolAreas().toSet(), admin.toSet(), "the admin's home has every admin tool")
    }

    private val days = listOf(SchoolHomeDay("2026-12-09", 0), SchoolHomeDay("2026-12-10", 4), SchoolHomeDay("2026-12-11", 2))
    private val data = SchoolHomeData(
        people = SchoolHomePeople(superadmin = 1, admin = 2, faculty = 5, invited = 1),
        scans = SchoolHomeScans(total = 10, today = 2, passed = 7, averagePercent = 81, perDay = days),
    )

    @Test
    fun rulesForTheChartsAndTheLines() {
        assertEquals(70, schoolHomePassPercent(data.scans))
        assertEquals(0, schoolHomePassPercent(SchoolHomeScans()), "nothing scanned is 0, not a division by zero")
        assertEquals(4, schoolHomeChartTop(days))
        assertEquals(1, schoolHomeChartTop(emptyList()))
        assertEquals("9", schoolHomeDayLabel("2026-12-09"))
        assertEquals("11", schoolHomeDayLabel("2026-12-11"))
        assertEquals("6 sheets in the last 14 days, 2 today.", schoolHomeActivityLine(data.scans))
        assertEquals("No sheet has been scanned yet.", schoolHomeActivityLine(SchoolHomeScans()))
        assertEquals(8, data.people.active)
        assertEquals(listOf("Superadmin" to 1, "Admins" to 2, "Faculty" to 5), schoolHomePeopleSlices(data.people))
        assertEquals(listOf("Faculty" to 3), schoolHomePeopleSlices(SchoolHomePeople(faculty = 3)), "roles nobody has are left out")
        assertEquals(3, SchoolHomeWaiting(1, 1, 1).total)
    }

    @Test
    fun theReducerKeepsTheNumbersWhileARefreshFails() {
        val loaded = reduceSchoolHome(SchoolHomeState(), SchoolHomeResult.Loaded(data))
        assertEquals(data, loaded.data)
        val failed = reduceSchoolHome(loaded, SchoolHomeResult.Failed("offline"))
        assertEquals(data, failed.data)
        assertEquals("offline", failed.problem)
        assertNull(reduceSchoolHome(failed, SchoolHomeResult.Loaded(data)).problem)
    }

    private class FakeHome(var answer: SchoolHomeData?) : SchoolHomeRepository {
        override suspend fun overview(): SchoolHomeData = answer ?: throw IllegalStateException("down")
    }

    @Test
    fun theStoreLoadsTheOverviewAndShowsAProblemWhenItCannot() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeHome(data)
        val store = SchoolHomeStore(LoadSchoolHome(fake), backgroundScope)
        store.onIntent(SchoolHomeIntent.Start)
        assertEquals(10, store.state.value.data?.scans?.total)

        fake.answer = null
        store.onIntent(SchoolHomeIntent.Start)
        assertNotNull(store.state.value.problem)
        assertEquals(10, store.state.value.data?.scans?.total, "the old numbers stay")
    }
}
