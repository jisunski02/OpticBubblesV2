package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Release center's layers on their own: the reducer, the use cases (through the store, against a fake repository) and the small rules. */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyReleaseMviTest {
    private val rose = SubjectRef("C1", "7-Rose")
    private val math = SubjectRef("S1", "Mathematics")
    private val quiz = SubjectRef("K1", "Quiz 1")
    private fun overview() = ReleaseOverview(
        summary = ReleaseSummary(1, 1, 0, 0, 1, 0), canRelease = true,
        classes = listOf(ReleaseClassBlock(rose, math, 20, listOf(ReleaseExam(quiz, ReleaseExam.NOT_RELEASED, scored = 18, enrolled = 20)))),
    )
    private val item = ExamInClass("K1", "C1")
    private fun held() = ReleaseResult(
        blocked = 1,
        results = listOf(ReleaseOutcome(quiz, rose, "needs_confirmation", listOf(ReleaseWarning("unnamed_sheets", 3, blocking = true)))),
    )

    // ---- The rules -----------------------------------------------------------------------------------------------------

    @Test
    fun flippingAPageOptionKeepsTheOtherTwo() {
        val options = ExamOptions(showMarkedSheet = true, showClassAverage = false, showPassMark = false)

        assertEquals(ExamOptions(false, false, false), PageOption.MarkedSheet.flipped(options))
        assertEquals(ExamOptions(true, true, false), PageOption.ClassAverage.flipped(options))
        assertEquals(ExamOptions(true, false, true), PageOption.PassingMark.flipped(options))
    }

    @Test
    fun aResultHeldBackBecomesAHeldReleaseThatRemembersWhenItWasMeantToHappen() {
        val held = assertNotNull(held().heldFor("2026-12-11T08:00:00Z"))

        assertEquals(listOf(item), held.items)
        assertEquals("2026-12-11T08:00:00Z", held.releaseAt)
        assertEquals(confirmationLines(held().needConfirming), held.lines)
        assertNull(ReleaseResult(released = 1).heldFor(null), "nothing held back, nothing to confirm")
    }

    // ---- The reducer ---------------------------------------------------------------------------------------------------

    @Test
    fun startingAnActionClearsTheOldAnswerAndClosesTheBoxesAndTheAnswerShowsWhatTheSchoolSaid() {
        var state = FacultyReleaseState(message = "old", refused = "old", scheduling = ExamPick(listOf(item), "Quiz 1"), withdrawing = ExamPick(listOf(item), "Quiz 1"))
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.Working)
        assertTrue(state.working && state.message == null && state.refused == null && state.scheduling == null && state.withdrawing == null)

        val result = ReleaseResult(released = 1, denied = 1, results = listOf(ReleaseOutcome(quiz, rose, "not_allowed", reason = "The head releases this class.")))
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.Acted(result, null))

        assertFalse(state.working)
        assertEquals(result.summaryLine(), state.message)
        assertEquals("The head releases this class.", state.refused)
        assertNull(state.held)
    }

    @Test
    fun aHeldBackReleaseIsKeptUntilItIsConfirmedOrCancelled() {
        var state = reduceFacultyRelease(FacultyReleaseState(), FacultyReleaseUpdate.Acted(held(), null))
        assertNotNull(state.held)
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.HeldCancelled)
        assertNull(state.held)
        assertNull(state.message)
    }

    @Test
    fun theFilterAndSubjectNarrowTheClassesShown() {
        var state = reduceFacultyRelease(FacultyReleaseState(), FacultyReleaseUpdate.Loaded(overview()))
        assertEquals(1, state.blocks.size)
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.Filtered(ReleaseFilter.Released))
        assertTrue(state.blocks.isEmpty(), "nothing is released yet")
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.Filtered(ReleaseFilter.All))
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.SubjectPicked("OTHER"))
        assertTrue(state.blocks.isEmpty(), "another subject")
    }

    @Test
    fun theHistoryDialogOpensThenFillsInOrShowsWhyItCouldNot() {
        var state = reduceFacultyRelease(FacultyReleaseState(), FacultyReleaseUpdate.HistoryOpened(FacultyReleaseHistoryView(item, "Quiz 1 · 7-Rose")))
        assertNull(state.history?.events)
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.HistoryLoaded(listOf(ReleaseEvent("released", "2026-12-09T09:00:00Z", "Mia"))))
        assertEquals(1, state.history?.events?.size)
        state = reduceFacultyRelease(state, FacultyReleaseUpdate.HistoryFailed("No connection."))
        assertEquals("No connection.", state.history?.problem)
        assertNull(reduceFacultyRelease(state, FacultyReleaseUpdate.HistoryClosed).history)
    }

    // ---- The store, with the use cases, against a fake repository ---------------------------------------------------------

    private class FakeReleases(var next: ReleaseResult = ReleaseResult(released = 1), var refuse: String? = null) : FacultyReleaseRepository {
        val releases = mutableListOf<Triple<List<ExamInClass>, String?, Boolean>>()
        val withdrawals = mutableListOf<Pair<List<ExamInClass>, String?>>()
        var saved: Triple<String, PageOption, Boolean>? = null
        var overviews = 0
        override suspend fun overview(): ReleaseOverview {
            overviews++
            refuse?.let { throw IllegalStateException(it) }
            return ReleaseOverview(canRelease = true, classes = listOf(ReleaseClassBlock(SubjectRef("C1", "7-Rose"), SubjectRef("S1", "Mathematics"), 20, listOf(ReleaseExam(SubjectRef("K1", "Quiz 1"))))))
        }
        override suspend fun release(items: List<ExamInClass>, releaseAt: String?, confirm: Boolean): ReleaseResult { releases += Triple(items, releaseAt, confirm); return next }
        override suspend fun withdraw(items: List<ExamInClass>, note: String?): ReleaseResult { withdrawals += items to note; return ReleaseResult(withdrawn = 1) }
        override suspend fun history(item: ExamInClass) = listOf(ReleaseEvent("released", "2026-12-09T09:00:00Z", "Mia"))
        override suspend fun saveOption(keyId: String, classId: String, option: PageOption, value: Boolean): ExamOptions { saved = Triple(classId, option, value); return ExamOptions() }
    }

    private fun store(scope: kotlinx.coroutines.CoroutineScope, repository: FacultyReleaseRepository) =
        FacultyReleaseStore(LoadReleaseOverview(repository), ReleaseExams(repository), WithdrawRelease(repository), LoadReleaseHistory(repository), ChooseExamOptions(repository), scope)

    @Test
    fun startingLoadsTheOverviewAndReleasingSendsTheItemsThenReadsItAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReleases()
        val store = store(backgroundScope, fake)
        store.onIntent(FacultyReleaseIntent.Start)
        assertEquals(1, store.state.value.blocks.size)

        store.onIntent(FacultyReleaseIntent.Release(listOf(item)))

        assertEquals(listOf(Triple<List<ExamInClass>, String?, Boolean>(listOf(item), null, false)), fake.releases)
        assertEquals(2, fake.overviews, "read again after the action")
        assertEquals(ReleaseResult(released = 1).summaryLine(), store.state.value.message)
        assertFalse(store.state.value.working)
    }

    @Test
    fun whatTheSchoolHoldsBackIsConfirmedWithTheSameTimeAndTheConfirmFlag() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReleases(next = held())
        val store = store(backgroundScope, fake)
        store.onIntent(FacultyReleaseIntent.Start)
        store.onIntent(FacultyReleaseIntent.AskSchedule(listOf(item), "Quiz 1 · 7-Rose"))
        store.onIntent(FacultyReleaseIntent.ScheduleAt("2026-12-11T08:00:00Z"))
        assertNotNull(store.state.value.held)
        assertNull(store.state.value.scheduling, "the box closed when a time was chosen")

        fake.next = ReleaseResult(scheduled = 1)
        store.onIntent(FacultyReleaseIntent.ConfirmHeld)

        assertEquals(Triple<List<ExamInClass>, String?, Boolean>(listOf(item), "2026-12-11T08:00:00Z", true), fake.releases.last())
        assertNull(store.state.value.held)
    }

    @Test
    fun takingBackSendsTheNoteAndCancelClosesTheBoxWithoutDoingAnything() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReleases()
        val store = store(backgroundScope, fake)
        store.onIntent(FacultyReleaseIntent.Start)
        store.onIntent(FacultyReleaseIntent.AskWithdraw(listOf(item), "Quiz 1"))
        store.onIntent(FacultyReleaseIntent.CancelDialog)
        assertTrue(fake.withdrawals.isEmpty())
        assertNull(store.state.value.withdrawing)

        store.onIntent(FacultyReleaseIntent.AskWithdraw(listOf(item), "Quiz 1"))
        store.onIntent(FacultyReleaseIntent.TakeBack("Checking item 4"))

        assertEquals(listOf<Pair<List<ExamInClass>, String?>>(listOf(item) to "Checking item 4"), fake.withdrawals)
    }

    @Test
    fun choosingAPageOptionSavesTheFlippedOptionsAndReloads() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReleases()
        val store = store(backgroundScope, fake)
        store.onIntent(FacultyReleaseIntent.Start)
        val exam = store.state.value.blocks.single().exams.single()

        store.onIntent(FacultyReleaseIntent.ToggleOption(exam, "C1", PageOption.ClassAverage))

        assertEquals(Triple("C1", PageOption.ClassAverage, true), fake.saved, "only the changed option is sent, to its new value")
        assertEquals(2, fake.overviews)
    }

    @Test
    fun theHistoryIsFetchedForTheExamAndAFailureIsShownNotThrown() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeReleases()
        val store = store(backgroundScope, fake)
        store.onIntent(FacultyReleaseIntent.ShowHistory(item, "Quiz 1 · 7-Rose"))
        assertEquals(1, store.state.value.history?.events?.size)
        store.onIntent(FacultyReleaseIntent.CloseHistory)
        assertNull(store.state.value.history)

        fake.refuse = "down"
        store.onIntent(FacultyReleaseIntent.Start)
        assertNotNull(store.state.value.problem)
        assertFalse(store.state.value.loading)
    }
}
