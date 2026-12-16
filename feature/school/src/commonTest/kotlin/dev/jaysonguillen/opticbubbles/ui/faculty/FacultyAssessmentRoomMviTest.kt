package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The virtual room's layers: the rules, the reducer, the use cases and store against a fake repository, and the data layer against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyAssessmentRoomMviTest {
    private fun student(id: String, name: String = "Student $id") = FacultyAssessmentRoomStudent(id, name, "NO-$id")
    private fun seat(
        id: String, position: Int, state: String = "empty", name: String = "Student $id", answered: Int = 0, total: Int = 10,
        arrival: Int? = null, finish: Int? = null, secondsLeft: Int? = null, offline: Int? = null, classId: String? = null,
    ) = FacultyAssessmentRoomSeat(
        position, student(id, name), state, answered, total, arrivalRank = arrival, finishRank = finish, secondsLeft = secondsLeft, offlineSeconds = offline,
        joinedAt = arrival?.let { "2026-12-11T08:0$it:15Z" }, schoolClass = classId?.let { FacultyAssessmentRoomClassRef(it, "English $it") },
    )
    private fun info(
        status: String = "open", startMode: String = "together", started: Boolean = false, paused: Boolean = false, link: Boolean = true,
        counts: FacultyAssessmentRoomCounts = FacultyAssessmentRoomCounts(enrolled = 4),
    ) = FacultyAssessmentRoomInfo("A1", "Quiz 1", status, startMode, 45, 2, if (started) "2026-12-11T08:10:00Z" else null, paused, if (link) FacultyAssessmentRoomLink("http://s/oa/tok") else null, counts)

    // ---- Rules --------------------------------------------------------------------------------------------------------

    @Test
    fun aSeatStateHasItsLabelAndColourAndAnUnknownWordIsNotHere() {
        assertEquals(FacultyAssessmentRoomTone.Grey, FacultyAssessmentRoomSeatState.Empty.tone)
        assertEquals(FacultyAssessmentRoomTone.Amber, FacultyAssessmentRoomSeatState.fromCode("waiting").tone)
        assertEquals(FacultyAssessmentRoomTone.Blue, FacultyAssessmentRoomSeatState.fromCode("answering").tone)
        assertEquals(FacultyAssessmentRoomTone.Orange, FacultyAssessmentRoomSeatState.fromCode("idle").tone)
        assertEquals(FacultyAssessmentRoomTone.Red, FacultyAssessmentRoomSeatState.fromCode("disconnected").tone)
        assertEquals(FacultyAssessmentRoomTone.Green, FacultyAssessmentRoomSeatState.fromCode("submitted").tone)
        assertEquals(FacultyAssessmentRoomSeatState.Empty, FacultyAssessmentRoomSeatState.fromCode("something new"))
        assertEquals(listOf(false, false, true, true, true, false, false), FacultyAssessmentRoomSeatState.entries.map { it.ongoing }, "a seat that left is not counted down")
    }

    @Test
    fun theProgressIsHandedInOverEnrolledAndARingIsAnsweredOverTotal() {
        assertEquals(0.5f, facultyAssessmentRoomProgress(FacultyAssessmentRoomCounts(enrolled = 4, submitted = 2)))
        assertEquals(0f, facultyAssessmentRoomProgress(FacultyAssessmentRoomCounts(enrolled = 0, submitted = 0)))
        assertEquals(1f, facultyAssessmentRoomProgress(FacultyAssessmentRoomCounts(enrolled = 2, submitted = 5)), "never past full")
        assertEquals(0.25f, facultyAssessmentRoomSeatProgress(5, 20))
        assertEquals(0f, facultyAssessmentRoomSeatProgress(3, 0))
        assertEquals(listOf("Not here" to 1, "In lobby" to 2, "Answering" to 3, "Submitted" to 4), facultyAssessmentRoomCounters(FacultyAssessmentRoomCounts(10, 1, 2, 3, 4)))
    }

    @Test
    fun theClockShowsMinutesAndSecondsAndSaysWhenTimeIsUp() {
        assertEquals("12:05", facultyAssessmentRoomClock(725))
        assertEquals("00:09", facultyAssessmentRoomClock(9))
        assertEquals("120:00", facultyAssessmentRoomClock(7200))
        assertEquals("time is up", facultyAssessmentRoomClock(0))
        assertEquals("time is up", facultyAssessmentRoomClock(-3))
        assertEquals("--:--", facultyAssessmentRoomClock(null))
        assertEquals("no signal 1:20", facultyAssessmentRoomOfflineLabel(80))
        assertEquals("no signal 0:05", facultyAssessmentRoomOfflineLabel(5))
    }

    @Test
    fun theSecondsCountDownOnlyWhileTheRoomRunsAndNeverGoBelowZero() {
        assertEquals(95, facultyAssessmentRoomSecondsNow(100, 5, ticking = true))
        assertEquals(0, facultyAssessmentRoomSecondsNow(3, 10, ticking = true))
        assertEquals(100, facultyAssessmentRoomSecondsNow(100, 5, ticking = false), "a paused room keeps the server's number")
        assertNull(facultyAssessmentRoomSecondsNow(null, 5, ticking = true))
    }

    @Test
    fun aShortNameFitsASeatFromEitherNameOrder() {
        assertEquals("Ana C.", facultyAssessmentRoomShortName("Ana Cruz"))
        assertEquals("Ana C.", facultyAssessmentRoomShortName("Cruz, Ana"))
        assertEquals("Maria C.", facultyAssessmentRoomShortName("Maria Santos Dela Cruz"), "the last word is the surname")
        assertEquals("Madonna", facultyAssessmentRoomShortName("Madonna"))
        assertEquals("-", facultyAssessmentRoomShortName("  "))
        assertEquals("ana C.", facultyAssessmentRoomShortName("  ana   cruz "), "spacing is tidied, capitals are left as typed")
    }

    @Test
    fun theTimeOfDayComesOutOfTheServersStamp() {
        assertEquals("08:02:15", facultyAssessmentRoomTimeOfDay("2026-12-11T08:02:15Z"))
        assertEquals("08:02:15", facultyAssessmentRoomTimeOfDay("2026-12-11 08:02:15"))
        assertEquals("08:02:15", facultyAssessmentRoomTimeOfDay("2026-12-11T08:02:15.123+08:00"))
        assertEquals("", facultyAssessmentRoomTimeOfDay(null))
    }

    @Test
    fun theButtonsFitWhereTheRoomStands() {
        val none = FacultyAssessmentRoomCounts(enrolled = 4)
        val someDone = none.copy(submitted = 2)
        assertEquals(listOf(FacultyAssessmentRoomButton.Start, FacultyAssessmentRoomButton.Close, FacultyAssessmentRoomButton.CopyLink, FacultyAssessmentRoomButton.MonitorLink), facultyAssessmentRoomButtons(info()))
        assertEquals(listOf(FacultyAssessmentRoomButton.Pause, FacultyAssessmentRoomButton.Close, FacultyAssessmentRoomButton.CopyLink, FacultyAssessmentRoomButton.MonitorLink), facultyAssessmentRoomButtons(info(started = true)))
        assertEquals(
            listOf(FacultyAssessmentRoomButton.Pause, FacultyAssessmentRoomButton.Close, FacultyAssessmentRoomButton.CopyLink, FacultyAssessmentRoomButton.MonitorLink),
            facultyAssessmentRoomButtons(info(startMode = "anytime")), "an anytime room has nothing to start",
        )
        assertEquals(
            listOf(FacultyAssessmentRoomButton.Resume, FacultyAssessmentRoomButton.Close, FacultyAssessmentRoomButton.Score, FacultyAssessmentRoomButton.CopyLink, FacultyAssessmentRoomButton.MonitorLink),
            facultyAssessmentRoomButtons(info(started = true, paused = true, counts = someDone)),
        )
        assertEquals(listOf(FacultyAssessmentRoomButton.Score), facultyAssessmentRoomButtons(info(status = "closed", counts = someDone)))
        assertEquals(emptyList(), facultyAssessmentRoomButtons(info(status = "closed", counts = none)))
        assertEquals(emptyList(), facultyAssessmentRoomButtons(info(status = "draft", link = false, counts = someDone)))
        assertEquals(listOf(FacultyAssessmentRoomButton.Start, FacultyAssessmentRoomButton.Close, FacultyAssessmentRoomButton.MonitorLink), facultyAssessmentRoomButtons(info(link = false)))
    }

    @Test
    fun theStatusChipAndTheLimitAndTheHintHaveTheirWords() {
        assertEquals("Open", facultyAssessmentRoomStatusLabel(info()))
        assertEquals("Paused", facultyAssessmentRoomStatusLabel(info(paused = true)))
        assertEquals("Closed", facultyAssessmentRoomStatusLabel(info(status = "closed")))
        assertEquals("Draft", facultyAssessmentRoomStatusLabel(info(status = "draft")))
        assertEquals("45 min", facultyAssessmentRoomLimitLabel(45))
        assertEquals("1 h", facultyAssessmentRoomLimitLabel(60))
        assertEquals("1 h 30 min", facultyAssessmentRoomLimitLabel(90))
        assertEquals("No time limit", facultyAssessmentRoomLimitLabel(0))
        assertTrue(facultyAssessmentRoomHint(info())!!.startsWith("Share the link"))
        assertTrue(facultyAssessmentRoomHint(info(counts = FacultyAssessmentRoomCounts(enrolled = 4, waiting = 3)))!!.startsWith("3 in the lobby"))
        assertTrue(facultyAssessmentRoomHint(info(started = true, paused = true))!!.startsWith("The room is paused"))
        assertNull(facultyAssessmentRoomHint(info(started = true, counts = FacultyAssessmentRoomCounts(enrolled = 4, ongoing = 2))))
    }

    @Test
    fun arrivalAndFinishingListsAreInOrderOfRank() {
        val seats = listOf(
            seat("A", 1, "submitted", "Ana Cruz", answered = 10, arrival = 2, finish = 2),
            seat("B", 2, "submitted", "Ben Diaz", answered = 8, arrival = 3, finish = 1),
            seat("C", 3, "answering", "Cara Lim", arrival = 1),
            seat("D", 4),
        )
        assertEquals(listOf("Cara L.", "Ana C.", "Ben D."), facultyAssessmentRoomArrivals(seats).map { it.name })
        assertEquals(listOf(1, 2, 3), facultyAssessmentRoomArrivals(seats).map { it.rank })
        assertEquals("08:01:15", facultyAssessmentRoomArrivals(seats).first().detail)
        assertEquals(listOf("Ben D.", "Ana C."), facultyAssessmentRoomFinishers(seats).map { it.name })
        assertEquals("8 of 10 answered", facultyAssessmentRoomFinishers(seats).first().detail)
    }

    @Test
    fun twoSeatsSwapAndANonsenseSwapChangesNothing() {
        val order = listOf("A", "B", "C", "D")
        assertEquals(listOf("D", "B", "C", "A"), facultyAssessmentRoomSwap(order, "A", "D"))
        assertEquals(order, facultyAssessmentRoomSwap(order, "A", "A"))
        assertEquals(order, facultyAssessmentRoomSwap(order, "A", "Z"))
    }

    @Test
    fun aPlanSurvivesStudentsComingAndGoingAndSeatsFollowThePlan() {
        val seats = listOf(seat("A", 1), seat("B", 2), seat("C", 3))
        assertEquals(listOf("A", "B", "C"), facultyAssessmentRoomOrderOf(seats.reversed()))
        assertEquals(listOf("C", "A", "B"), facultyAssessmentRoomReconcileOrder(listOf("C", "X", "A"), seats))
        assertEquals(listOf("C", "A", "B"), facultyAssessmentRoomSeatsByPlan(seats, listOf("C", "A")).map { it.student.id })
        assertEquals(listOf("A", "B", "C"), facultyAssessmentRoomSeatsByPlan(seats, null).map { it.student.id })
    }

    @Test
    fun theAnswerGridNumbersEveryItemAndLeavesBlanksEmpty() {
        val cells = facultyAssessmentRoomAnswerCells("AB_D", total = 6)
        assertEquals(6, cells.size)
        assertEquals(listOf("A", "B", null, "D", null, null), cells.map { it.letter })
        assertEquals(listOf(1, 2, 3, 4, 5, 6), cells.map { it.itemNo })
    }

    @Test
    fun anEventHasWordsAndItsDetailIfThereIsOne() {
        assertEquals("No signal", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent("disconnected")))
        assertEquals("Teacher added time (5)", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent("time_added", JsonPrimitive(5))))
        assertEquals("Something odd", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent("something_odd")))
    }

    @Test
    fun onlyAStudentWhoIsStillAnsweringCanBeGivenTimeOrHandedIn() {
        fun session(state: String) = FacultyAssessmentRoomSession(student("A"), state)
        assertTrue(facultyAssessmentRoomCanAct(session("answering")))
        assertTrue(facultyAssessmentRoomCanAct(session("disconnected")))
        assertFalse(facultyAssessmentRoomCanAct(session("submitted")))
        assertFalse(facultyAssessmentRoomCanAct(session("waiting")))
        assertFalse(facultyAssessmentRoomCanAct(null))
        assertEquals(5, facultyAssessmentRoomMinutes(" 5 "))
        assertEquals(FACULTY_ASSESSMENT_ROOM_MAX_ADD_MINUTES, facultyAssessmentRoomMinutes("9999"))
        assertNull(facultyAssessmentRoomMinutes("abc"))
    }

    // ---- Reducer ------------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsOpensASeatDropsAStaleSessionAndSwapsWhileArranging() {
        val room = FacultyAssessmentRoomView(info(), listOf(seat("A", 1), seat("B", 2), seat("C", 3)))
        var state = reduceFacultyAssessmentRoom(FacultyAssessmentRoomState(), FacultyAssessmentRoomResult.Loaded(room))
        assertTrue(!state.loading && state.room == room)

        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.SeatOpened("A"))
        assertTrue(state.sessionLoading)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.SessionLoaded("B", FacultyAssessmentRoomSession(student("B"))))
        assertNull(state.session, "an answer for another seat is dropped")
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.SessionLoaded("A", FacultyAssessmentRoomSession(student("A"))))
        assertNotNull(state.session)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.SeatClosed)
        assertNull(state.openSeat)

        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeStarted(listOf("A", "B", "C")))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("A"))
        assertEquals("A", state.arrangePick)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("A"))
        assertNull(state.arrangePick, "tapping the same seat again lets go of it")
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("A"))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("C"))
        assertEquals(listOf("C", "B", "A"), state.arrangeOrder)
        assertNull(state.arrangePick)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeEnded)
        assertNull(state.arrangeOrder)
    }

    @Test
    fun aFailedActionKeepsTheRoomAndAFailedReadIsAProblemOfItsOwn() {
        val room = FacultyAssessmentRoomView(info(), listOf(seat("A", 1)))
        var state = reduceFacultyAssessmentRoom(FacultyAssessmentRoomState(), FacultyAssessmentRoomResult.Loaded(room))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.Working("start"))
        assertEquals("start", state.working)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.Failed("Not allowed."))
        assertEquals("Not allowed.", state.problem)
        assertNull(state.working)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.Loaded(room))
        assertEquals("Not allowed.", state.problem, "a read does not wipe the reason an action was refused")
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.Working("pause"))
        assertNull(state.problem)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.RefreshFailed("offline"))
        assertEquals("offline", state.refreshProblem)
        assertNotNull(state.room)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.Loaded(room))
        assertNull(state.refreshProblem)
    }

    @Test
    fun arrangingKeepsItsPlanThroughARefreshThatBringsAStudent() {
        val before = FacultyAssessmentRoomView(info(), listOf(seat("A", 1), seat("B", 2)))
        val after = FacultyAssessmentRoomView(info(), listOf(seat("A", 1), seat("B", 2), seat("C", 3)))
        var state = reduceFacultyAssessmentRoom(FacultyAssessmentRoomState(room = before), FacultyAssessmentRoomResult.ArrangeStarted(listOf("B", "A")))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.Loaded(after))
        assertEquals(listOf("B", "A", "C"), state.arrangeOrder)
    }

    // ---- Use cases and store, against a fake school -----------------------------------------------------------------------

    private inner class FakeRoom(var refuse: String? = null) : FacultyAssessmentRoomRepository {
        val calls = mutableListOf<String>()
        var roomLoads = 0
        var view = FacultyAssessmentRoomView(
            info(counts = FacultyAssessmentRoomCounts(enrolled = 3, notHere = 1, waiting = 1, ongoing = 1)),
            listOf(seat("A", 1, "answering", "Ana Cruz", answered = 4, arrival = 1, secondsLeft = 600), seat("B", 2, "waiting", "Ben Diaz", arrival = 2), seat("C", 3)),
        )
        private fun refuseIfTold() { refuse?.let { throw IllegalStateException(it) } }
        override suspend fun room(): FacultyAssessmentRoomView { roomLoads++; return view }
        override suspend fun session(studentId: String): FacultyAssessmentRoomSession { calls += "session $studentId"; return FacultyAssessmentRoomSession(student(studentId), "answering", "AB_D", 10, 590) }
        override suspend fun start() { refuseIfTold(); calls += "start" }
        override suspend fun pause() { refuseIfTold(); calls += "pause" }
        override suspend fun resume() { refuseIfTold(); calls += "resume" }
        override suspend fun close() { refuseIfTold(); calls += "close" }
        override suspend fun score(): Int { refuseIfTold(); calls += "score"; return 2 }
        override suspend fun addTime(studentId: String, minutes: Int) { refuseIfTold(); calls += "add-time $studentId $minutes" }
        override suspend fun submit(studentId: String) { refuseIfTold(); calls += "submit $studentId" }
        override suspend fun saveSeats(order: List<String>) { refuseIfTold(); calls += "seats ${order.joinToString(",")}" }
        override suspend fun pauseTimer(studentId: String) { calls += "pause-timer $studentId" }
        override suspend fun resumeTimer(studentId: String) { calls += "resume-timer $studentId" }
        override suspend fun link(): String { calls += "link"; return "http://s/oa/tok" }
        override suspend fun monitorLink(): String { calls += "monitor-link"; return "http://s/room/mon" }
    }

    private fun store(fake: FacultyAssessmentRoomRepository, scope: CoroutineScope) = FacultyAssessmentRoomStore(FacultyAssessmentRoomUseCases(fake), scope)

    @Test
    fun theUseCasesClampTheMinutesAndPassTheRest() = runTest {
        val fake = FakeRoom()
        FacultyAssessmentRoomAddTime(fake)("A", 0)
        FacultyAssessmentRoomAddTime(fake)("A", 9999)
        FacultyAssessmentRoomSubmit(fake)("A")
        FacultyAssessmentRoomSaveSeats(fake)(listOf("B", "A"))
        assertEquals(listOf("add-time A 1", "add-time A $FACULTY_ASSESSMENT_ROOM_MAX_ADD_MINUTES", "submit A", "seats B,A"), fake.calls)
        assertEquals(2, (FacultyAssessmentRoomScore(fake)() as SchoolOutcome.Success<*>).value)
        assertTrue(FacultyAssessmentRoomStart(FakeRoom("no"))() is SchoolOutcome.Failure)
    }

    @Test
    fun startingAndRefreshingReadTheRoomAndKeepItWhileTheNextReadFails() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)
        assertEquals(3, store.state.value.room?.seats?.size)
        assertFalse(store.state.value.loading)

        fake.view = fake.view.copy(seats = fake.view.seats.map { if (it.student.id == "C") seat("C", 3, "submitted", finish = 1, arrival = 3, answered = 10) else it })
        store.onIntent(FacultyAssessmentRoomIntent.Refresh)
        assertEquals("submitted", store.state.value.room!!.seats.last().state)
        assertEquals(2, fake.roomLoads)
    }

    @Test
    fun startPauseResumeCloseAndScoreEachSendOnceAndReloadTheRoom() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.StartAssessment)
        store.onIntent(FacultyAssessmentRoomIntent.Pause)
        store.onIntent(FacultyAssessmentRoomIntent.Resume)
        store.onIntent(FacultyAssessmentRoomIntent.Close)
        store.onIntent(FacultyAssessmentRoomIntent.Score)

        assertEquals(listOf("start", "pause", "resume", "close", "score"), fake.calls)
        assertEquals(6, fake.roomLoads, "one read to open, one after each action")
        assertNull(store.state.value.working)
        assertEquals("Scored 2 sheets. Their scores are now on the seats and in the class results.", store.state.value.notice)
    }

    @Test
    fun aRefusedActionShowsAProblemAndReadsTheRoomAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom(refuse = "The room is already closed.")
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.StartAssessment)

        assertNotNull(store.state.value.problem)
        assertNull(store.state.value.working)
        assertNull(store.state.value.notice)
        assertEquals(2, fake.roomLoads, "it read again after the refusal")
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun openingASeatReadsThatStudentAndARefreshKeepsItFresh() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.OpenSeat("A"))
        assertEquals("A", store.state.value.openSeat)
        assertEquals("AB_D", store.state.value.session?.answers)
        store.onIntent(FacultyAssessmentRoomIntent.Refresh)
        assertEquals(listOf("session A", "session A"), fake.calls, "the open student is read again with the room")

        store.onIntent(FacultyAssessmentRoomIntent.CloseSeat)
        store.onIntent(FacultyAssessmentRoomIntent.Refresh)
        assertEquals(2, fake.calls.size, "a closed seat is not read")
    }

    @Test
    fun addingTimeAndHandingInSendForTheOpenStudentAndHandingInAsksFirst() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)
        store.onIntent(FacultyAssessmentRoomIntent.OpenSeat("A"))

        store.onIntent(FacultyAssessmentRoomIntent.AddTime(5))
        store.onIntent(FacultyAssessmentRoomIntent.AskSubmit)
        assertTrue(store.state.value.confirmSubmit)
        assertFalse(fake.calls.any { it.startsWith("submit") }, "nothing is sent until it is confirmed")
        store.onIntent(FacultyAssessmentRoomIntent.CancelSubmit)
        assertFalse(store.state.value.confirmSubmit)
        store.onIntent(FacultyAssessmentRoomIntent.AskSubmit)
        store.onIntent(FacultyAssessmentRoomIntent.ConfirmSubmit)

        assertTrue("add-time A 5" in fake.calls)
        assertTrue("submit A" in fake.calls)
        assertFalse(store.state.value.confirmSubmit)
    }

    @Test
    fun addingTimeWithNoSeatOpenDoesNothing() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)
        store.onIntent(FacultyAssessmentRoomIntent.AddTime(5))
        store.onIntent(FacultyAssessmentRoomIntent.ConfirmSubmit)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun seatsAreSwappedWhileArrangingAndOnlySentWhenSaved() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.ArrangeSeats)
        assertEquals(listOf("A", "B", "C"), store.state.value.arrangeOrder)
        store.onIntent(FacultyAssessmentRoomIntent.OpenSeat("A"))
        assertNull(store.state.value.openSeat, "while arranging a tap is not an open")
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("A"))
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("C"))
        assertEquals(listOf("C", "B", "A"), store.state.value.arrangeOrder)
        assertTrue(fake.calls.isEmpty())

        store.onIntent(FacultyAssessmentRoomIntent.SaveSeats)

        assertEquals(listOf("seats C,B,A"), fake.calls)
        assertNull(store.state.value.arrangeOrder, "arranging ends when the plan is saved")
        assertEquals("Seats saved.", store.state.value.notice)
    }

    @Test
    fun aRefusedSeatPlanStaysOnScreenToTryAgainAndCancelDropsIt() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom(refuse = "Not allowed.")
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeSeats)
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("A"))
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("B"))

        store.onIntent(FacultyAssessmentRoomIntent.SaveSeats)

        assertNotNull(store.state.value.problem)
        assertEquals(listOf("B", "A", "C"), store.state.value.arrangeOrder)
        store.onIntent(FacultyAssessmentRoomIntent.CancelArrange)
        assertNull(store.state.value.arrangeOrder)
    }

    @Test
    fun copyingTheLinkAsksTheServerAndSendsAnEffect() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        val effects = mutableListOf<FacultyAssessmentRoomEffect>()
        backgroundScope.launchCollecting(store, effects)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.CopyLink)

        assertEquals(listOf<FacultyAssessmentRoomEffect>(FacultyAssessmentRoomEffect.CopyToClipboard("http://s/oa/tok")), effects)
        assertEquals("Link copied.", store.state.value.notice)
    }

    @Test
    fun theMonitorLinkIsCopiedForAnotherFacultyMemberToWatchTheRoom() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        val effects = mutableListOf<FacultyAssessmentRoomEffect>()
        backgroundScope.launchCollecting(store, effects)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.CopyMonitorLink)

        assertEquals(listOf<FacultyAssessmentRoomEffect>(FacultyAssessmentRoomEffect.CopyToClipboard("http://s/room/mon")), effects)
        assertTrue(store.state.value.notice!!.startsWith("Monitor link copied"))
    }

    private fun CoroutineScope.launchCollecting(store: FacultyAssessmentRoomStore, into: MutableList<FacultyAssessmentRoomEffect>) {
        launch(start = CoroutineStart.UNDISPATCHED) { store.effects.collect { into += it } }
    }

    // ---- The data layer against a mock server -------------------------------------------------------------------------------

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val seen = mutableListOf<HttpRequestData>()
    private val answers = mutableMapOf<String, String>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                val key = "${request.method.value} ${request.url.encodedPath}"
                respond(if (key == "POST /v1/auth/login") login else answers[key] ?: "{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }

    private fun bodyOf(request: HttpRequestData) = (request.body as TextContent).text
    private fun requestLines() = seen.map { "${it.method.value} ${it.url.encodedPath}" }

    @Test
    fun aRoomReplyWithEveryStateIsRead() = runTest {
        answers["GET /v1/assessments/A1/room"] = """{
            "assessment":{"id":"A1","title":"Quiz 1","key":{"id":"K","name":"Key"},"class":{"id":"C","name":"7-A","subject":"Math"},"status":"open","start_mode":"together",
              "time_limit_minutes":45,"connection_give_back_minutes":3,"shuffle_choices":true,"seat_columns":3,"started_at":"2026-12-11T08:10:00Z","paused":false,"closes_at":null,
              "closed_at":null,"scored_at":null,"link":{"url":"http://s/oa/tok"},"counts":{"enrolled":6,"not_here":1,"waiting":1,"ongoing":3,"submitted":1}},
            "seats":[
              {"position":1,"student":{"id":"S1","name":"Ana Cruz","student_no":"001"},"state":"empty","answered":0,"total":10,"joined_at":null,"arrival_rank":null,"finish_rank":null,"started_at":null,"last_seen_at":null,"seconds_left":null,"synced_late":false,"offline_seconds":null},
              {"position":2,"student":{"id":"S2","name":"Ben Diaz","student_no":"002"},"state":"waiting","answered":0,"total":10,"joined_at":"2026-12-11T08:01:00Z","arrival_rank":2,"finish_rank":null,"started_at":null,"last_seen_at":"2026-12-11T08:09:00Z","seconds_left":null,"synced_late":false,"offline_seconds":null},
              {"position":3,"student":{"id":"S3","name":"Cara Lim","student_no":"003"},"state":"answering","answered":4,"total":10,"joined_at":"2026-12-11T08:00:00Z","arrival_rank":1,"finish_rank":null,"started_at":"2026-12-11T08:10:00Z","last_seen_at":"2026-12-11T08:12:00Z","seconds_left":1500,"synced_late":false,"offline_seconds":0},
              {"position":4,"student":{"id":"S4","name":"Dan Uy","student_no":"004"},"state":"idle","answered":2,"total":10,"joined_at":"2026-12-11T08:02:00Z","arrival_rank":3,"finish_rank":null,"started_at":"2026-12-11T08:10:00Z","last_seen_at":"2026-12-11T08:12:00Z","seconds_left":1400,"synced_late":false,"offline_seconds":0},
              {"position":5,"student":{"id":"S5","name":"Eli Vo","student_no":"005"},"state":"disconnected","answered":3,"total":10,"joined_at":"2026-12-11T08:03:00Z","arrival_rank":4,"finish_rank":null,"started_at":"2026-12-11T08:10:00Z","last_seen_at":"2026-12-11T08:11:00Z","seconds_left":1300,"synced_late":false,"offline_seconds":80},
              {"position":6,"student":{"id":"S6","name":"Fay Wu","student_no":"006"},"state":"submitted","answered":10,"total":10,"joined_at":"2026-12-11T08:04:00Z","arrival_rank":5,"finish_rank":1,"started_at":"2026-12-11T08:10:00Z","last_seen_at":"2026-12-11T08:20:00Z","seconds_left":0,"synced_late":true,"offline_seconds":0}
            ],
            "server_time":"2026-12-11T08:12:30Z"}"""
        val repository = FacultyAssessmentRoomServerRepository(api(), "A1")

        val view = repository.room()

        assertEquals(listOf("empty", "waiting", "answering", "idle", "disconnected", "submitted"), view.seats.map { it.state })
        assertEquals(FacultyAssessmentRoomSeatState.entries.filter { it != FacultyAssessmentRoomSeatState.Left }, view.seats.map { it.seatState })
        assertEquals("Quiz 1", view.assessment.title)
        assertEquals(3, view.assessment.seatColumns)
        assertEquals(FacultyAssessmentRoomStatus.Open, view.assessment.roomStatus)
        assertTrue(view.assessment.started)
        assertEquals("http://s/oa/tok", view.assessment.link?.url)
        assertEquals(FacultyAssessmentRoomCounts(6, 1, 1, 3, 1), view.assessment.counts)
        assertEquals(1500, view.seats[2].secondsLeft)
        assertEquals(80, view.seats[4].offlineSeconds)
        assertTrue(view.seats[5].syncedLate)
        assertEquals("001", view.seats[0].student.studentNo)
        assertEquals("2026-12-11T08:12:30Z", view.serverTime)
        assertEquals(listOf("GET /v1/assessments/A1/room"), requestLines())
    }

    @Test
    fun aSessionReplyIsReadWithItsEvents() = runTest {
        answers["GET /v1/assessments/A1/sessions/S3"] = """{"student":{"id":"S3","name":"Cara Lim","student_no":"003"},"state":"answering","answers":"AB_D","total":10,"seconds_left":1500,
            "joined_at":"2026-12-11T08:00:00Z","started_at":"2026-12-11T08:10:00Z","submitted_at":null,"submit_reason":null,"synced_late":false,
            "events":[{"kind":"joined","detail":null,"at":"2026-12-11T08:00:00Z"},{"kind":"time_added","detail":"5 min","at":"2026-12-11T08:15:00Z"},{"kind":"disconnected","detail":{"seconds":40},"at":"2026-12-11T08:16:00Z"}]}"""
        val repository = FacultyAssessmentRoomServerRepository(api(), "A1")

        val session = repository.session("S3")

        assertEquals("AB_D", session.answers)
        assertEquals(1500, session.secondsLeft)
        assertEquals(listOf("joined", "time_added", "disconnected"), session.events.map { it.kind })
        assertEquals("Teacher added time (5 min)", facultyAssessmentRoomEventLabel(session.events[1]))
        assertEquals("No signal", facultyAssessmentRoomEventLabel(session.events[2]), "an object as detail does not break reading")
        assertEquals(listOf("GET /v1/assessments/A1/sessions/S3"), requestLines())
    }

    @Test
    fun everyTeacherActionGoesToItsOwnAddressWithItsBody() = runTest {
        answers["POST /v1/assessments/A1/score"] = """{"scored":3}"""
        answers["GET /v1/assessments/A1/link"] = """{"url":"http://s/oa/tok"}"""
        val repository = FacultyAssessmentRoomServerRepository(api(), "A1")

        repository.start()
        repository.pause()
        repository.resume()
        repository.close()
        val scored = repository.score()
        repository.addTime("S3", 5)
        repository.submit("S3")
        repository.saveSeats(listOf("S2", "S1", "S3"))
        val link = repository.link()

        assertEquals(3, scored)
        assertEquals("http://s/oa/tok", link)
        assertEquals(
            listOf(
                "POST /v1/assessments/A1/start", "POST /v1/assessments/A1/pause", "POST /v1/assessments/A1/resume", "POST /v1/assessments/A1/close", "POST /v1/assessments/A1/score",
                "POST /v1/assessments/A1/sessions/S3/add-time", "POST /v1/assessments/A1/sessions/S3/submit", "PUT /v1/assessments/A1/seats", "GET /v1/assessments/A1/link",
            ),
            requestLines(),
        )
        assertEquals("""{"minutes":5}""", bodyOf(seen[5]))
        assertEquals("""{"order":["S2","S1","S3"]}""", bodyOf(seen[7]))
    }

    @Test
    fun aClosedPageIsLeftAndASilentOneIsNoSignalAndNeitherSaysOffline() {
        assertEquals("Left", FacultyAssessmentRoomSeatState.fromCode("left").label)
        assertEquals("No signal", FacultyAssessmentRoomSeatState.fromCode("disconnected").label)
        assertEquals("Closed the page", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent(kind = "page_closed")))
        assertEquals("Came back", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent(kind = "page_reopened")))
    }

    // ---- Students who leave the page -----------------------------------------------------------------------------------------------

    @Test
    fun theTabEventsStillReadPlainlyOnTheTimelineButNoCountOfLeavesIsShown() {
        assertEquals("Left the assessment page", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent(kind = "tab_left")))
        assertEquals("Came back to the page", facultyAssessmentRoomEventLabel(FacultyAssessmentRoomEvent(kind = "tab_returned")))
    }

    @Test
    fun aLeftPageCounterAppearsOnlyWhileSomeoneIsAway() {
        assertEquals(4, facultyAssessmentRoomCounters(FacultyAssessmentRoomCounts(ongoing = 3)).size)
        val counters = facultyAssessmentRoomCounters(FacultyAssessmentRoomCounts(ongoing = 3, away = 2))
        assertEquals("Away" to 2, counters.last())
    }

    @Test
    fun aClockIsCountedDownOnScreenOnlyForAStudentWhoIsAnsweringAndNotPaused() {
        assertTrue(facultyAssessmentRoomTicks(FacultyAssessmentRoomSeatState.Answering, timerPaused = false))
        assertTrue(facultyAssessmentRoomTicks(FacultyAssessmentRoomSeatState.Idle, timerPaused = false))
        assertFalse(facultyAssessmentRoomTicks(FacultyAssessmentRoomSeatState.Answering, timerPaused = true), "the teacher paused it")
        assertFalse(facultyAssessmentRoomTicks(FacultyAssessmentRoomSeatState.Left, timerPaused = false), "the server holds a closed page's clock still")
        assertFalse(facultyAssessmentRoomTicks(FacultyAssessmentRoomSeatState.Disconnected, timerPaused = false), "and one with no signal")
        assertFalse(facultyAssessmentRoomTicks(FacultyAssessmentRoomSeatState.Submitted, timerPaused = false))
    }

    @Test
    fun theTeacherPausesAndResumesOneStudentsTimerFromTheirSeat() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)
        store.onIntent(FacultyAssessmentRoomIntent.OpenSeat("A"))

        store.onIntent(FacultyAssessmentRoomIntent.PauseTimer)
        store.onIntent(FacultyAssessmentRoomIntent.ResumeTimer)

        assertTrue("pause-timer A" in fake.calls && "resume-timer A" in fake.calls, fake.calls.toString())
    }

    // ---- One room shared by several classes -------------------------------------------------------------------------------------

    private val classInfos = listOf(
        FacultyAssessmentRoomClassInfo("1", "English 1", counts = FacultyAssessmentRoomCounts(enrolled = 3, notHere = 1, waiting = 0, ongoing = 1, submitted = 1)),
        FacultyAssessmentRoomClassInfo("2", "English 2", counts = FacultyAssessmentRoomCounts(enrolled = 2, notHere = 2)),
    )

    /** Five seats in server order that interleave the two classes, so grouping has something to do. */
    private fun sharedRoom() = FacultyAssessmentRoomView(
        info(counts = FacultyAssessmentRoomCounts(enrolled = 5)).copy(classes = classInfos.map { FacultyAssessmentRoomClassInfo(it.id, it.name, it.enrolledCount) }),
        listOf(
            seat("A", 1, "answering", classId = "1", arrival = 1), seat("X", 2, classId = "2"), seat("B", 3, "submitted", classId = "1", arrival = 2, finish = 1),
            seat("Y", 4, classId = "2"), seat("C", 5, classId = "1"),
        ),
        classes = classInfos,
    )

    @Test
    fun aRoomOfOneClassHasNoGroupsAndIsNotShared() {
        val single = FacultyAssessmentRoomView(info(), listOf(seat("A", 1), seat("B", 2)))
        assertFalse(facultyAssessmentRoomIsShared(single))
        assertTrue(facultyAssessmentRoomClassGroups(single).isEmpty())
        val oneClass = single.copy(classes = listOf(FacultyAssessmentRoomClassInfo("1", "English 1", counts = FacultyAssessmentRoomCounts(enrolled = 2))))
        assertFalse(facultyAssessmentRoomIsShared(oneClass), "a single entry in classes is still one class")
        assertTrue(facultyAssessmentRoomClassGroups(oneClass).isEmpty())
    }

    @Test
    fun seatsAreGroupedUnderTheirClassInTheSchoolsClassOrderKeepingSeatOrder() {
        val room = sharedRoom()
        val groups = facultyAssessmentRoomClassGroups(room)
        assertEquals(listOf("1", "2"), groups.map { it.id })
        assertEquals(listOf("A", "B", "C"), groups[0].seats.map { it.student.id })
        assertEquals(listOf("X", "Y"), groups[1].seats.map { it.student.id })
        assertEquals(classInfos[0].counts, groups[0].counts, "the school's own counters are used")
        assertEquals("English 1 · 3", facultyAssessmentRoomClassChipLabel(groups[0]))
        assertEquals("2 here · 1 answering · 1 submitted of 3", facultyAssessmentRoomGroupLine(groups[0].counts))
        assertEquals("0 here · 0 answering · 0 submitted of 2", facultyAssessmentRoomGroupLine(groups[1].counts))
    }

    @Test
    fun whenTheRoomSendsNoClassCountersTheyAreWorkedOutFromTheSeats() {
        val room = sharedRoom().copy(classes = emptyList())
        val groups = facultyAssessmentRoomClassGroups(room)
        assertEquals(listOf("English 1", "English 2"), groups.map { it.name }, "the assessment's own list of classes is used")
        assertEquals(FacultyAssessmentRoomCounts(enrolled = 3, notHere = 1, waiting = 0, ongoing = 1, submitted = 1), groups[0].counts)
        assertEquals(2, groups[1].counts.notHere)
    }

    @Test
    fun aStudentWithNoKnownClassGetsAGroupOfTheirOwnInsteadOfVanishing() {
        val room = sharedRoom().let { it.copy(seats = it.seats + seat("Z", 6, classId = "9")) }
        val groups = facultyAssessmentRoomClassGroups(room)
        assertEquals(listOf("1", "2", ""), groups.map { it.id })
        assertEquals(listOf("Z"), groups.last().seats.map { it.student.id })
    }

    @Test
    fun theFilterShowsOneClassAndAnUnknownOrNoFilterShowsAll() {
        val groups = facultyAssessmentRoomClassGroups(sharedRoom())
        assertEquals(listOf("2"), facultyAssessmentRoomVisibleGroups(groups, "2").map { it.id })
        assertEquals(listOf("1", "2"), facultyAssessmentRoomVisibleGroups(groups, null).map { it.id })
        assertEquals(listOf("1", "2"), facultyAssessmentRoomVisibleGroups(groups, "gone").map { it.id })
    }

    @Test
    fun theOrderListsNameTheClassOnlyWhenAskedAndCutAVeryLongName() {
        val seats = listOf(seat("A", 1, "submitted", "Ana Cruz", answered = 10, arrival = 1, finish = 1, classId = "1"))
        assertEquals("", facultyAssessmentRoomArrivals(seats).single().classLabel)
        assertEquals("English 1", facultyAssessmentRoomArrivals(seats, withClass = true).single().classLabel)
        assertEquals("English 1", facultyAssessmentRoomFinishers(seats, withClass = true).single().classLabel)
        assertEquals("English 1", facultyAssessmentRoomShortClass(" English 1 "))
        assertEquals("Advanced Placem…", facultyAssessmentRoomShortClass("Advanced Placement English"))
        assertEquals(16, facultyAssessmentRoomShortClass("Advanced Placement English").length)
    }

    @Test
    fun swappingIsAllowedOnlyInsideTheSameClassAndAnOldRoomWithNoClassesStillSwaps() {
        val seats = sharedRoom().seats
        assertTrue(facultyAssessmentRoomCanSwap(seats, "A", "B"))
        assertFalse(facultyAssessmentRoomCanSwap(seats, "A", "X"))
        assertTrue(facultyAssessmentRoomCanSwap(listOf(seat("P", 1), seat("Q", 2)), "P", "Q"))
    }

    @Test
    fun theOrderSentKeepsEveryClassTogetherInGroupOrder() {
        val room = sharedRoom()
        // A plan that, after a refresh, has a late student at the end and has swapped A and C.
        val plan = listOf("C", "X", "B", "Y", "A")
        assertEquals(listOf("C", "B", "A", "X", "Y"), facultyAssessmentRoomGroupedOrder(room, plan))
        val single = FacultyAssessmentRoomView(info(), listOf(seat("A", 1), seat("B", 2)))
        assertEquals(listOf("B", "A"), facultyAssessmentRoomGroupedOrder(single, listOf("B", "A")), "one class: the plan as it is")
    }

    @Test
    fun theReducerKeepsTheClassFilterAndATapOnAnotherClassOnlyChangesThePick() {
        val room = sharedRoom()
        var state = reduceFacultyAssessmentRoom(FacultyAssessmentRoomState(), FacultyAssessmentRoomResult.Loaded(room))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ClassPicked("2"))
        assertEquals("2", state.classFilter)
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ClassPicked(null))
        assertNull(state.classFilter)

        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeStarted(listOf("A", "B", "C", "X", "Y")))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("A"))
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("X"))
        assertEquals("X", state.arrangePick, "another class: the pick moves")
        assertEquals(listOf("A", "B", "C", "X", "Y"), state.arrangeOrder, "nothing was swapped")
        state = reduceFacultyAssessmentRoom(state, FacultyAssessmentRoomResult.ArrangeTapped("Y"))
        assertEquals(listOf("A", "B", "C", "Y", "X"), state.arrangeOrder)
        assertNull(state.arrangePick)
    }

    @Test
    fun theStorePicksAClassSwapsOnlyWithinItAndSavesTheFullOrderInGroupOrder() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRoom().apply { view = sharedRoom() }
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentRoomIntent.Load)

        store.onIntent(FacultyAssessmentRoomIntent.PickClass("1"))
        assertEquals("1", store.state.value.classFilter)
        store.onIntent(FacultyAssessmentRoomIntent.PickClass(null))
        assertNull(store.state.value.classFilter)

        store.onIntent(FacultyAssessmentRoomIntent.ArrangeSeats)
        assertEquals(listOf("A", "B", "C", "X", "Y"), store.state.value.arrangeOrder, "arranging starts class by class")
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("A"))
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("Y"))
        assertEquals("Y", store.state.value.arrangePick)
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("X"))
        assertEquals(listOf("A", "B", "C", "Y", "X"), store.state.value.arrangeOrder)
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("A"))
        store.onIntent(FacultyAssessmentRoomIntent.ArrangeTap("C"))

        store.onIntent(FacultyAssessmentRoomIntent.SaveSeats)

        assertEquals(listOf("seats C,B,A,Y,X"), fake.calls)
    }

    @Test
    fun theRoomReplyReadsClassesWithCountersAndEverySeatsClass() = runTest {
        answers["GET /v1/assessments/A1/room"] = """{
            "assessment":{"id":"A1","title":"Quiz","status":"open","start_mode":"together","time_limit_minutes":45,"seat_columns":3,
              "class":{"id":"1","name":"English 1 + English 2","subject":"English"},"classes":[{"id":"1","name":"English 1","enrolled":2},{"id":"2","name":"English 2","enrolled":1}],
              "counts":{"enrolled":3,"not_here":1,"waiting":0,"ongoing":1,"submitted":1}},
            "classes":[{"id":"1","name":"English 1","counts":{"enrolled":2,"not_here":0,"waiting":0,"ongoing":1,"submitted":1,"away":0,"left":0}},
                       {"id":"2","name":"English 2","counts":{"enrolled":1,"not_here":1,"waiting":0,"ongoing":0,"submitted":0,"away":0,"left":2}}],
            "seats":[{"position":1,"student":{"id":"S1","name":"Ana Cruz"},"state":"answering","class":{"id":"1","name":"English 1"}},
                     {"position":2,"student":{"id":"S2","name":"Ben Diaz"},"state":"submitted","class":{"id":"1","name":"English 1"}},
                     {"position":3,"student":{"id":"S3","name":"Cara Lim"},"state":"empty","class":{"id":"2","name":"English 2"}},
                     {"position":4,"student":{"id":"S4","name":"Old Seat"},"state":"empty"}],
            "server_time":"2026-12-11T08:12:30Z"}"""
        answers["GET /v1/assessments/A1/sessions/S3"] = """{"student":{"id":"S3","name":"Cara Lim"},"state":"empty","class":{"id":"2","name":"English 2"}}"""
        val repository = FacultyAssessmentRoomServerRepository(api(), "A1")

        val view = repository.room()

        assertEquals(listOf("1", "2"), view.classes.map { it.id })
        assertEquals(2, view.classes[1].counts?.left)
        assertEquals(2, view.classes[0].enrolledCount)
        assertEquals(listOf("English 1", "English 2"), view.assessment.classes.map { it.name }, "the assessment's own list has enrolled only")
        assertNull(view.assessment.classes[0].counts)
        assertEquals(listOf("1", "1", "2", null), view.seats.map { it.schoolClass?.id })
        assertEquals("English 2", view.seats[2].schoolClass?.name)
        assertTrue(facultyAssessmentRoomIsShared(view))
        assertEquals("English 2", repository.session("S3").schoolClass?.name)
        // An older reply with no classes at all reads as a room of one class.
        answers["GET /v1/assessments/A1/room"] = """{"assessment":{"id":"A1"},"seats":[{"position":1,"student":{"id":"S1"},"state":"empty"}]}"""
        val old = repository.room()
        assertFalse(facultyAssessmentRoomIsShared(old))
        assertNull(old.seats.single().schoolClass)
    }
}
