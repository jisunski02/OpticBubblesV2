package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The Calendar screen: the term-position rule, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class SuperadminCalendarMviTest {
    private fun year(id: String, current: Boolean = false, terms: List<TermEntry> = emptyList()) = YearEntry(id, "Year $id", "2026-06-01", "2027-03-31", current, terms)

    private class FakeCalendar : SuperadminCalendarRepository {
        val calls = mutableListOf<String>()
        var years = mutableListOf(YearEntry("Y1", "2026-2027", isCurrent = true, terms = listOf(TermEntry("T1", "1st", 1, true), TermEntry("T2", "2nd", 2))))
        override suspend fun years() = years.toList()
        override suspend fun createYear(label: String, startsOn: String, endsOn: String) { calls += "year $label $startsOn $endsOn"; years += YearEntry("Y2", label) }
        override suspend fun createTerm(yearId: String, name: String, position: Int, startsOn: String, endsOn: String) { calls += "term $yearId $name $position" }
        override suspend fun makeTermCurrent(termId: String) { calls += "current term $termId" }
        override suspend fun makeYearCurrent(yearId: String) { calls += "current year $yearId" }
    }

    @Test
    fun aNewTermGoesAfterTheLastOne() {
        assertEquals(1, nextTermPosition(year("Y")))
        assertEquals(4, nextTermPosition(year("Y", terms = listOf(TermEntry("a", "A", 3), TermEntry("b", "B", 1)))))
    }

    @Test
    fun theReducerLoadsOpensAndClosesBoxes() {
        var state = reduceSuperadminCalendar(SuperadminCalendarState(), SuperadminCalendarResult.Loaded(listOf(year("Y1"))))
        assertEquals(1, state.years?.size)
        state = reduceSuperadminCalendar(state, SuperadminCalendarResult.Asked(SuperadminCalendarDialog.NewTerm(year("Y1"))))
        assertEquals(SuperadminCalendarDialog.NewTerm(year("Y1")), state.dialog)
        state = reduceSuperadminCalendar(state, SuperadminCalendarResult.Dismissed)
        assertNull(state.dialog)
        assertEquals("Offline", reduceSuperadminCalendar(state, SuperadminCalendarResult.Failed("Offline")).problem)
    }

    @Test
    fun theStoreSendsEachChangeAndReloadsTheYears() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeCalendar()
        val store = SuperadminCalendarStore(LoadCalendar(fake), CreateSchoolYear(fake), AddSchoolTerm(fake), MakeTermCurrent(fake), MakeYearCurrent(fake), backgroundScope)
        store.onIntent(SuperadminCalendarIntent.Start)
        assertEquals(1, store.state.value.years?.size)

        store.onIntent(SuperadminCalendarIntent.AskNewYear)
        store.onIntent(SuperadminCalendarIntent.CreateYear("2027-2028", "2027-06-01", "2028-03-31"))
        assertEquals(2, store.state.value.years?.size)
        assertNull(store.state.value.dialog)

        store.onIntent(SuperadminCalendarIntent.CreateTerm(fake.years.first(), "3rd", "2026-12-01", "2027-01-31"))
        store.onIntent(SuperadminCalendarIntent.MakeTermCurrent("T2"))
        store.onIntent(SuperadminCalendarIntent.MakeYearCurrent("Y2"))

        assertEquals(listOf("year 2027-2028 2027-06-01 2028-03-31", "term Y1 3rd 3", "current term T2", "current year Y2"), fake.calls)
    }
}
