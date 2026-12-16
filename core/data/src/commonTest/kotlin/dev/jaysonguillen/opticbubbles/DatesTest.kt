package dev.jaysonguillen.opticbubbles

import dev.jaysonguillen.opticbubbles.data.Dates
import kotlin.test.Test
import kotlin.test.assertEquals

class DatesTest {
    private val hour = 3_600_000L
    private val minute = 60_000L

    /** 2026-12-09 00:00 on the clock being read. */
    private val midnight = 1_796_774_400_000L

    @Test
    fun theTimeIsOnATwelveHourClockWithAmOrPm() {
        assertEquals("Dec 9, 2026 12:00 AM", Dates.shortWithTime(midnight, 0), "midnight is 12 AM, not 0")
        assertEquals("Dec 9, 2026 12:05 AM", Dates.shortWithTime(midnight + 5 * minute, 0))
        assertEquals("Dec 9, 2026 1:00 AM", Dates.shortWithTime(midnight + hour, 0))
        assertEquals("Dec 9, 2026 11:59 AM", Dates.shortWithTime(midnight + 11 * hour + 59 * minute, 0))
        assertEquals("Dec 9, 2026 12:00 PM", Dates.shortWithTime(midnight + 12 * hour, 0), "noon is 12 PM")
        assertEquals("Dec 9, 2026 12:30 PM", Dates.shortWithTime(midnight + 12 * hour + 30 * minute, 0))
        assertEquals("Dec 9, 2026 1:00 PM", Dates.shortWithTime(midnight + 13 * hour, 0))
        assertEquals("Dec 9, 2026 11:59 PM", Dates.shortWithTime(midnight + 23 * hour + 59 * minute, 0))
    }

    @Test
    fun theShortDayIsTheMonthAndDayOnly() {
        assertEquals("Dec 9", Dates.shortDay(midnight, 0))
        assertEquals("Dec 8", Dates.shortDay(midnight, -hour))
    }

    @Test
    fun minutesAreAlwaysTwoDigits() {
        assertEquals("Dec 9, 2026 3:07 PM", Dates.shortWithTime(midnight + 15 * hour + 7 * minute, 0))
    }

    @Test
    fun theTimeZoneMovesBothTheTimeAndTheDate() {
        val lateEveningUtc = midnight + 22 * hour          // 10:00 PM on Dec 9 in UTC
        assertEquals("Dec 9, 2026 10:00 PM", Dates.shortWithTime(lateEveningUtc, 0))
        assertEquals("Dec 10, 2026 6:00 AM", Dates.shortWithTime(lateEveningUtc, 8 * hour), "eight hours ahead is already the next morning")
        assertEquals("Dec 9, 2026 5:00 PM", Dates.shortWithTime(lateEveningUtc, -5 * hour), "five hours behind is still the same afternoon")
    }

    @Test
    fun aMomentBeforeTheEpochStillReadsCorrectly() {
        assertEquals("Dec 31, 1969 11:00 PM", Dates.shortWithTime(-hour, 0))
    }
}
