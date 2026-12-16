package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the live room finds out by comparing two reads: who joined, started, handed in, lost signal or came back. */
class FacultyAssessmentRoomMotionTest {
    private fun seat(id: String, state: String, name: String = "Student $id") = FacultyAssessmentRoomSeat(1, FacultyAssessmentRoomStudent(id, name), state)

    private fun before(vararg pairs: Pair<String, FacultyAssessmentRoomSeatState>) = mapOf(*pairs)

    @Test
    fun aStudentComingInIsJoinedAndOneGoingFromTheLobbyToAnsweringIsStarted() {
        val moments = facultyAssessmentRoomMomentsBetween(
            before("1" to FacultyAssessmentRoomSeatState.Empty, "2" to FacultyAssessmentRoomSeatState.Waiting, "3" to FacultyAssessmentRoomSeatState.Waiting),
            listOf(seat("1", "waiting", "Cruz, Ana"), seat("2", "answering", "Diaz, Ben"), seat("3", "waiting")),
            firstKey = 10,
        )
        assertEquals(listOf(FacultyAssessmentRoomMomentKind.Joined, FacultyAssessmentRoomMomentKind.Started), moments.map { it.kind })
        assertEquals(listOf(10L, 11L), moments.map { it.key })
        assertEquals(listOf("1", "2"), moments.map { it.studentId })
    }

    @Test
    fun aHandInIsSubmittedAndAGoneQuietIsDroppedAndComingBackIsBack() {
        val moments = facultyAssessmentRoomMomentsBetween(
            before("1" to FacultyAssessmentRoomSeatState.Answering, "2" to FacultyAssessmentRoomSeatState.Answering, "3" to FacultyAssessmentRoomSeatState.Disconnected, "4" to FacultyAssessmentRoomSeatState.Answering),
            listOf(seat("1", "submitted"), seat("2", "disconnected"), seat("3", "answering"), seat("4", "answering")),
        )
        assertEquals(
            listOf(FacultyAssessmentRoomMomentKind.Submitted, FacultyAssessmentRoomMomentKind.Dropped, FacultyAssessmentRoomMomentKind.Back), moments.map { it.kind },
            "a seat that did not change tells nothing",
        )
    }

    @Test
    fun closingThePageCountsAsDroppedAndGoingFromNoSignalToClosedDoesNot() {
        val moments = facultyAssessmentRoomMomentsBetween(
            before("1" to FacultyAssessmentRoomSeatState.Answering, "2" to FacultyAssessmentRoomSeatState.Disconnected),
            listOf(seat("1", "left"), seat("2", "left")),
        )
        assertEquals(listOf(FacultyAssessmentRoomMomentKind.Dropped), moments.map { it.kind })
    }

    @Test
    fun whenTheLastStudentHandsInEveryoneIsToldOnceAndAStudentNewToTheRoomIsNothing() {
        val last = facultyAssessmentRoomMomentsBetween(
            before("1" to FacultyAssessmentRoomSeatState.Submitted, "2" to FacultyAssessmentRoomSeatState.Answering),
            listOf(seat("1", "submitted"), seat("2", "submitted")),
        )
        assertEquals(listOf(FacultyAssessmentRoomMomentKind.Submitted, FacultyAssessmentRoomMomentKind.Everyone), last.map { it.kind })
        assertEquals(null, last.last().studentId)

        val again = facultyAssessmentRoomMomentsBetween(
            before("1" to FacultyAssessmentRoomSeatState.Submitted, "2" to FacultyAssessmentRoomSeatState.Submitted),
            listOf(seat("1", "submitted"), seat("2", "submitted")),
        )
        assertTrue(again.isEmpty(), "already everyone: nothing new")

        val newcomer = facultyAssessmentRoomMomentsBetween(before("1" to FacultyAssessmentRoomSeatState.Waiting), listOf(seat("1", "waiting"), seat("9", "answering")))
        assertTrue(newcomer.isEmpty(), "a seat that was not in the last read is not a change")
    }

    @Test
    fun theFeedLinesUseTheShortNameAndSayItInAFewWords() {
        val joined = facultyAssessmentRoomMomentsBetween(before("1" to FacultyAssessmentRoomSeatState.Empty), listOf(seat("1", "waiting", "Cruz, Ana"))).single()
        assertEquals("${joined.name} joined", facultyAssessmentRoomMomentLine(joined))
        assertEquals("Everyone has handed in", facultyAssessmentRoomMomentLine(FacultyAssessmentRoomMoment(0, FacultyAssessmentRoomMomentKind.Everyone, null, "")))
        assertEquals("Ana lost signal", facultyAssessmentRoomMomentLine(FacultyAssessmentRoomMoment(0, FacultyAssessmentRoomMomentKind.Dropped, "1", "Ana")))
    }

    @Test
    fun theSpotlightKeepsOnlyTheSeatsInThatStateBrightAndTheChipsAreOnlyForStatesTheCountersDoNotCount() {
        val seats = listOf(seat("1", "answering"), seat("2", "idle"), seat("3", "submitted"), seat("4", "empty"), seat("5", "disconnected"), seat("6", "disconnected"))
        assertTrue(facultyAssessmentRoomSpotlit(seats[0], null), "nothing picked: all bright")
        assertTrue(facultyAssessmentRoomSpotlit(seats[0], FacultyAssessmentRoomSeatState.Answering))
        assertEquals(false, facultyAssessmentRoomSpotlit(seats[2], FacultyAssessmentRoomSeatState.Answering))
        assertEquals(listOf(FacultyAssessmentRoomSeatState.Idle to 1, FacultyAssessmentRoomSeatState.Disconnected to 2), facultyAssessmentRoomSpotlightChips(seats))
        assertTrue(facultyAssessmentRoomSpotlightChips(listOf(seat("1", "answering"), seat("2", "submitted"))).isEmpty(), "a quiet room has no chips")
        assertEquals(FacultyAssessmentRoomSeatState.Waiting, facultyAssessmentRoomCounterState("In lobby"))
        assertEquals(null, facultyAssessmentRoomCounterState("Away"))
    }

    @Test
    fun aClockTimeIsShownTheWayAPhoneShowsIt() {
        assertEquals("8:01AM", facultyAssessmentRoomTimeLabel("08:01:15"))
        assertEquals("10:30AM", facultyAssessmentRoomTimeLabel("10:30:00"))
        assertEquals("2:21PM", facultyAssessmentRoomTimeLabel("14:21:09"))
        assertEquals("12:00PM", facultyAssessmentRoomTimeLabel("12:00:00"))
        assertEquals("12:05AM", facultyAssessmentRoomTimeLabel("00:05"))
        assertEquals("11:59PM", facultyAssessmentRoomTimeLabel("23:59:59"))
        assertEquals("", facultyAssessmentRoomTimeLabel(""))
        assertEquals("soon", facultyAssessmentRoomTimeLabel("soon"))
        assertEquals("25:00", facultyAssessmentRoomTimeLabel("25:00"), "not a time: shown as it came")
    }
}
