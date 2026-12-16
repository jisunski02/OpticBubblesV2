package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The virtual room given a hand-made State: which Intent a tap sends and that the counters show. No server, and no running clock (`ticking = false`). */
@OptIn(ExperimentalTestApi::class)
class FacultyAssessmentRoomScreenTest {
    private fun seat(id: String, position: Int, state: String, name: String) =
        FacultyAssessmentRoomSeat(position, FacultyAssessmentRoomStudent(id, name, "NO-$id"), state, answered = 4, total = 10, arrivalRank = position, secondsLeft = 600)

    private val room = FacultyAssessmentRoomView(
        FacultyAssessmentRoomInfo(
            id = "A1", title = "Quiz 1", status = "open", startMode = "together", timeLimitMinutes = 45, seatColumns = 3,
            link = FacultyAssessmentRoomLink("http://s/oa/tok"), counts = FacultyAssessmentRoomCounts(enrolled = 4, notHere = 1, waiting = 2, ongoing = 3, submitted = 1),
        ),
        listOf(seat("S1", 1, "waiting", "Ana Cruz"), seat("S2", 2, "answering", "Ben Diaz"), seat("S3", 3, "disconnected", "Cara Lim"), seat("S4", 4, "empty", "Dan Uy")),
    )

    @Test
    fun tappingASeatSendsOpenSeatForThatStudent() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentRoomIntent>()
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room), { sent += it }, {}, ticking = false) } }

        onNodeWithTag("seat:S1").performClick()

        assertEquals(listOf<FacultyAssessmentRoomIntent>(FacultyAssessmentRoomIntent.OpenSeat("S1")), sent)
    }

    @Test
    fun theStartButtonSendsStartAssessmentWhileTheRoomHasNotStarted() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentRoomIntent>()
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room), { sent += it }, {}, ticking = false) } }

        onNodeWithTag("room:start").performClick()

        assertEquals(listOf<FacultyAssessmentRoomIntent>(FacultyAssessmentRoomIntent.StartAssessment), sent)
    }

    @Test
    fun theCountersShowHowManyAreNotHereInTheLobbyAnsweringAndSubmitted() = runComposeUiTest {
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room), {}, {}, ticking = false) } }

        onNodeWithTag("room:count:Not here", useUnmergedTree = true).assertTextEquals("1")
        onNodeWithTag("room:count:In lobby", useUnmergedTree = true).assertTextEquals("2")
        onNodeWithTag("room:count:Answering", useUnmergedTree = true).assertTextEquals("3")
        onNodeWithTag("room:count:Submitted", useUnmergedTree = true).assertTextEquals("1")
    }

    private fun classSeat(id: String, position: Int, classId: String) =
        seat(id, position, "empty", "Student $id").copy(schoolClass = FacultyAssessmentRoomClassRef(classId, "English $classId"))

    private val sharedRoom = FacultyAssessmentRoomView(
        room.assessment.copy(classes = listOf(FacultyAssessmentRoomClassInfo("1", "English 1", 2), FacultyAssessmentRoomClassInfo("2", "English 2", 1))),
        listOf(classSeat("P", 1, "1"), classSeat("Q", 2, "2"), classSeat("R", 3, "1")),
    )

    @Test
    fun aSharedRoomShowsAChipAndAHeadingPerClassAndPickingAChipSendsTheIntent() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentRoomIntent>()
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = sharedRoom), { sent += it }, {}, ticking = false) } }

        onNodeWithTag("room:class:all").assertExists()
        onNodeWithTag("room:group:1").assertExists()
        onNodeWithTag("room:group:2").assertExists()
        onNodeWithTag("room:class:2").performClick()

        assertEquals(listOf<FacultyAssessmentRoomIntent>(FacultyAssessmentRoomIntent.PickClass("2")), sent)
    }

    @Test
    fun theClassFilterLeavesOnlyThatClassesHeadingOnScreen() = runComposeUiTest {
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = sharedRoom, classFilter = "2"), {}, {}, ticking = false) } }

        onNodeWithTag("room:group:2").assertExists()
        onNodeWithTag("room:group:1").assertDoesNotExist()
    }

    @Test
    fun aRoomOfOneClassHasNoChipsAndNoHeadings() = runComposeUiTest {
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room), {}, {}, ticking = false) } }

        onNodeWithTag("room:class:all").assertDoesNotExist()
        onNodeWithTag("room:group:1").assertDoesNotExist()
    }

    @Test
    fun theLiveFeedShowsWhoJoinedAndHandedInWhenTheRoomIsReadAgain() = runComposeUiTest {
        var state by androidx.compose.runtime.mutableStateOf(FacultyAssessmentRoomState(loading = false, room = room))
        setContent { OpticTheme { FacultyAssessmentRoomScreen(state, {}, {}, ticking = false) } }

        onNodeWithTag("room:moment:Joined").assertDoesNotExist()           // the first read tells nothing
        val later = room.copy(seats = listOf(seat("S1", 1, "submitted", "Ana Cruz"), seat("S2", 2, "answering", "Ben Diaz"), seat("S3", 3, "disconnected", "Cara Lim"), seat("S4", 4, "waiting", "Dan Uy")))
        state = state.copy(room = later)
        waitForIdle()

        onNodeWithTag("room:moment:Submitted").assertExists()
        onNodeWithTag("room:moment:Joined").assertExists()
    }

    @Test
    fun tappingACounterSpotlightsItsSeatsAndAnySeatCanStillBeOpened() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentRoomIntent>()
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room), { sent += it }, {}, ticking = false) } }

        onNodeWithTag("room:count:Answering", useUnmergedTree = true).performClick()          // the counter itself spotlights its seats
        onNodeWithTag("seat:S2").assertExists()
        onNodeWithTag("seat:S1").performClick()          // a dimmed seat can still be opened

        assertEquals(listOf<FacultyAssessmentRoomIntent>(FacultyAssessmentRoomIntent.OpenSeat("S1")), sent)
    }

    private fun seatWith(id: String, position: Int, state: String, name: String, arrival: Int?, finish: Int?, joined: String?) =
        FacultyAssessmentRoomSeat(position, FacultyAssessmentRoomStudent(id, name, "NO-$id"), state, answered = 8, total = 10, joinedAt = joined, arrivalRank = arrival, finishRank = finish)

    @Test
    fun theOrdersAreNotUnderTheSeatsAnyMoreButBehindOneIconThatOpensThemWithTimesLikeAPhone() = runComposeUiTest {
        val seats = listOf(
            seatWith("S1", 1, "submitted", "Ana Cruz", arrival = 2, finish = 2, joined = "2026-12-11T14:21:09Z"),
            seatWith("S2", 2, "submitted", "Ben Diaz", arrival = 1, finish = 1, joined = "2026-12-11T10:30:00Z"),
            seatWith("S3", 3, "waiting", "Cara Lim", arrival = null, finish = null, joined = null),
        )
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room.copy(seats = seats)), {}, {}, ticking = false) } }

        onNodeWithText("Order of arrival").assertDoesNotExist()
        onNodeWithTag("room:podium").assertDoesNotExist()
        onNodeWithTag("room:orders").performClick()
        onNodeWithTag("room:podium").assertExists()          // opens on who finished
        onNodeWithTag("room:podium:1").assertExists()
        onNode(hasText("Ben D.") and hasAnyAncestor(hasTestTag("room:podium"))).assertExists()

        onNodeWithTag("room:orders:arrival").performClick()
        onNodeWithTag("room:timeline").assertExists()
        onNodeWithText("10:30AM").assertExists()
        onNodeWithText("2:21PM").assertExists()
        onNodeWithTag("room:orders:done").performClick()
        onNodeWithTag("room:timeline").assertDoesNotExist()
    }

    @Test
    fun openingASeatShowsTheAnswersAndGivingTimeSendsTheMinutes() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentRoomIntent>()
        val session = FacultyAssessmentRoomSession(
            FacultyAssessmentRoomStudent("S2", "Ben Diaz", "NO-S2"), state = "answering", answers = "AB_D", total = 4, secondsLeft = 600,
            events = listOf(FacultyAssessmentRoomEvent("joined", at = "2026-12-11T14:21:09Z")),
        )
        setContent {
            OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room, openSeat = "S2", session = session), { sent += it }, {}, ticking = false) }
        }

        onNodeWithTag("seat:answers").assertExists()
        onNodeWithTag("seat:answered").assertExists()
        onNodeWithText("2:21PM").assertExists()          // when it happened
        onNodeWithTag("seat:addtime:10").performClick()
        onNodeWithTag("seat:timer-pause").performClick()
        onNodeWithTag("seat:submit").performClick()

        assertEquals(
            listOf<FacultyAssessmentRoomIntent>(FacultyAssessmentRoomIntent.AddTime(10), FacultyAssessmentRoomIntent.PauseTimer, FacultyAssessmentRoomIntent.AskSubmit), sent,
        )
    }

    @Test
    fun theBannerDoesNotRepeatTheAssessmentsNameAndTheChipsAppearOnlyForStatesTheCountersDoNotCount() = runComposeUiTest {
        setContent { OpticTheme { FacultyAssessmentRoomScreen(FacultyAssessmentRoomState(loading = false, room = room), {}, {}, title = "Quiz 1", ticking = false) } }

        onAllNodesWithText("Quiz 1").assertCountEquals(1)          // only the screen's header says it
        onNodeWithTag("room:spot:disconnected").assertExists()    // somebody has no signal, which no counter counts
        onNodeWithTag("room:spot:answering").assertDoesNotExist()
    }
}
