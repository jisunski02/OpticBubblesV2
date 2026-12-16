package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Student links list: the pure visibility rule, the reducer, and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyStudentLinksMviTest {
    private val math = SubjectRef("SUB1", "Mathematics")
    private val science = SubjectRef("SUB2", "Science")
    private val year = YearRef("Y1", "2026-2027")
    private fun student(id: String, name: String, number: String?) = StudentResultsRow(StudentEntry(id, name, number), emptyList())
    private fun classOf(id: String, name: String, subject: SubjectRef, vararg rows: StudentResultsRow) =
        ClassResults(ClassEntry(id, name, subject, year), rows.toList(), exams = emptyList(), unnamedSheets = 0)

    private val ana = student("ST1", "Ana Cruz", "2026-001")
    private val ben = student("ST2", "Ben Reyes", null)
    private val cy = student("ST3", "Cy Dela Cruz", "2026-003")
    private val subjects = listOf(
        SubjectResults(math, listOf(classOf("C1", "7-Rose", math, ana, ben), classOf("C2", "7-Tulip", math, cy))),
        SubjectResults(science, listOf(classOf("C3", "8-Oak", science, ben))),
    )

    private class FakeResults(var subjects: List<SubjectResults>, var failure: Exception? = null) : FacultyStudentResultsRepository {
        override suspend fun subjects(): List<SubjectResults> = failure?.let { throw it } ?: subjects
    }

    private fun store(fake: FakeResults, scope: kotlinx.coroutines.CoroutineScope) = FacultyStudentLinksStore(LoadStudentResults(fake), scope)

    // ---- The visibility rule ----------------------------------------------------------------------------------------

    @Test
    fun everythingStartsClosedAndOnlyTheSubjectsShow() {
        val visible = studentLinksVisible(subjects, "", emptySet())

        assertEquals(listOf("SUB1", "SUB2"), visible.map { it.results.subject.id })
        assertTrue(visible.none { it.open })
        assertTrue(visible.all { it.classes.isEmpty() })
    }

    @Test
    fun anOpenSubjectShowsItsClassesAndAnOpenClassItsStudents() {
        val visible = studentLinksVisible(subjects, "", setOf("SUB1", "C1"))

        val classes = visible.first().classes
        assertEquals(listOf("C1", "C2"), classes.map { it.results.schoolClass.id })
        assertEquals(listOf(true, false), classes.map { it.open })
        assertEquals(2, classes.first().rows.size)
    }

    @Test
    fun aSearchOpensEveryMatchAndHidesWhatHasNone() {
        val visible = studentLinksVisible(subjects, "cruz", emptySet())

        assertEquals(listOf("SUB1"), visible.map { it.results.subject.id }, "Science has no Cruz")
        assertTrue(visible.single().open)
        assertEquals(listOf("Ana Cruz"), visible.single().classes[0].rows.map { it.student.name })
        assertEquals(listOf("Cy Dela Cruz"), visible.single().classes[1].rows.map { it.student.name })
        assertTrue(visible.single().classes.all { it.open })
    }

    @Test
    fun aSearchMatchesTheIdNumberToo() {
        val visible = studentLinksVisible(subjects, " 2026-003 ", emptySet())

        assertEquals(listOf("C2"), visible.single().classes.map { it.results.schoolClass.id })
    }

    // ---- The reducer ------------------------------------------------------------------------------------------------

    @Test
    fun togglingAnIdOpensAndClosesItAndKeepsTheOthers() {
        var state = FacultyStudentLinksState()
        state = reduceFacultyStudentLinks(state, FacultyStudentLinksResult.Toggled("SUB1"))
        state = reduceFacultyStudentLinks(state, FacultyStudentLinksResult.Toggled("C1"))
        assertEquals(setOf("SUB1", "C1"), state.opened)

        state = reduceFacultyStudentLinks(state, FacultyStudentLinksResult.Toggled("SUB1"))
        assertEquals(setOf("C1"), state.opened)
    }

    @Test
    fun loadingAndFailingChangeWhatTheScreenSays() {
        var state = reduceFacultyStudentLinks(FacultyStudentLinksState(), FacultyStudentLinksResult.Loaded(subjects))
        assertFalse(state.loading)
        assertEquals(subjects, state.subjects)

        state = reduceFacultyStudentLinks(FacultyStudentLinksState(), FacultyStudentLinksResult.Failed("No connection"))
        assertFalse(state.loading)
        assertNull(state.subjects)
        assertEquals("No connection", state.problem)
    }

    @Test
    fun theDialogOpensAndClosesAndNothingElseChanges() {
        val picked = StudentLinksPicked(ana, "7-Rose", "Mathematics")
        var state = reduceFacultyStudentLinks(FacultyStudentLinksState(search = "an", opened = setOf("SUB1")), FacultyStudentLinksResult.DialogOpened(FacultyStudentLinksDialog.StudentLink(picked)))
        assertEquals(FacultyStudentLinksDialog.StudentLink(picked), state.dialog)

        state = reduceFacultyStudentLinks(state, FacultyStudentLinksResult.DialogClosed)
        assertNull(state.dialog)
        assertEquals("an", state.search)
        assertEquals(setOf("SUB1"), state.opened)
    }

    // ---- The store ------------------------------------------------------------------------------------------------------

    @Test
    fun startLoadsTheSubjects() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeResults(subjects), backgroundScope)

        store.onIntent(FacultyStudentLinksIntent.Start)

        assertEquals(subjects, store.state.value.subjects)
        assertFalse(store.state.value.loading)
    }

    @Test
    fun aFailedLoadShowsTheProblem() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeResults(subjects, failure = IllegalStateException("boom")), backgroundScope)

        store.onIntent(FacultyStudentLinksIntent.Start)

        assertNull(store.state.value.subjects)
        assertTrue(store.state.value.problem != null)
        assertFalse(store.state.value.loading)
    }

    @Test
    fun openedIdsSurviveASearchAndTheListFollowsTheSearch() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeResults(subjects), backgroundScope)
        store.onIntent(FacultyStudentLinksIntent.Start)
        store.onIntent(FacultyStudentLinksIntent.ToggleSubject("SUB2"))
        store.onIntent(FacultyStudentLinksIntent.Search("cy"))

        assertEquals(listOf("SUB1"), store.state.value.visible.map { it.results.subject.id })
        assertTrue(store.state.value.visible.single().open)

        store.onIntent(FacultyStudentLinksIntent.Search(""))
        assertEquals(setOf("SUB2"), store.state.value.opened)
        assertEquals(listOf(false, true), store.state.value.visible.map { it.open })
    }

    @Test
    fun theButtonsOpenTheirDialogsAndCloseDialogClosesThem() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeResults(subjects), backgroundScope)
        val picked = StudentLinksPicked(ben, "7-Rose", "Mathematics")

        store.onIntent(FacultyStudentLinksIntent.ViewScores(picked))
        assertEquals(FacultyStudentLinksDialog.Scores(picked), store.state.value.dialog)
        store.onIntent(FacultyStudentLinksIntent.OpenStudentLink(picked))
        assertEquals(FacultyStudentLinksDialog.StudentLink(picked), store.state.value.dialog)
        store.onIntent(FacultyStudentLinksIntent.OpenSubjectLink(math))
        assertEquals(FacultyStudentLinksDialog.SubjectLink(math), store.state.value.dialog)
        store.onIntent(FacultyStudentLinksIntent.CloseDialog)
        assertNull(store.state.value.dialog)
    }

    // ---- The link dialogs --------------------------------------------------------------------------------------------

    /** A link that is live or not, like the server's: copying a live one hands it over, copying a dead one makes a new one. */
    private class FakeLink(var live: Boolean = true, var failure: Exception? = null) : FacultyStudentLinkRepository {
        var made = 0
        var takenBack = 0
        override suspend fun status(): StudentLinkView {
            failure?.let { throw it }
            return if (live) StudentLinkView("Valid.", true, "https://s/l/$made", "1234") else StudentLinkView("No link yet.", false, null, null)
        }

        override suspend fun copy(): StudentLinkCopy {
            failure?.let { throw it }
            if (live) return StudentLinkCopy("https://s/l/$made", madeNew = false)
            made++
            live = true
            return StudentLinkCopy("https://s/l/$made", madeNew = true)
        }

        override suspend fun takeBack() { takenBack++; live = false }
    }

    private fun dialogStore(fake: FakeLink, scope: kotlinx.coroutines.CoroutineScope) =
        FacultyStudentLinkDialogStore(LoadStudentLinkStatus(fake), CopyStudentLink(fake), TakeBackStudentLink(fake), scope)

    @Test
    fun copyingALiveLinkSendsItToTheClipboardAndSaysCopied() = runTest(UnconfinedTestDispatcher()) {
        val store = dialogStore(FakeLink(live = true), backgroundScope)
        store.onIntent(FacultyStudentLinkDialogIntent.Start)
        assertEquals("Valid.", store.state.value.view?.line)

        store.onIntent(FacultyStudentLinkDialogIntent.Copy)

        assertEquals(FacultyStudentLinkDialogEffect.CopyToClipboard("https://s/l/0"), store.effects.first())
        assertEquals("Copied.", store.state.value.message)
        assertFalse(store.state.value.working)
    }

    @Test
    fun copyingWhenThereIsNoLiveLinkMakesANewOneCopiesItAndShowsIt() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLink(live = false)
        val store = dialogStore(fake, backgroundScope)
        store.onIntent(FacultyStudentLinkDialogIntent.Start)
        assertNull(store.state.value.view?.url)

        store.onIntent(FacultyStudentLinkDialogIntent.Copy)

        assertEquals(FacultyStudentLinkDialogEffect.CopyToClipboard("https://s/l/1"), store.effects.first())
        assertEquals("New link made and copied.", store.state.value.message)
        assertEquals("https://s/l/1", store.state.value.view?.url, "the status was read again")
        assertEquals(1, fake.made)
    }

    @Test
    fun noCopyEffectIsSentWhenCopyingFails() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLink(live = true)
        val store = dialogStore(fake, backgroundScope)
        store.onIntent(FacultyStudentLinkDialogIntent.Start)
        fake.failure = IllegalStateException("offline")

        store.onIntent(FacultyStudentLinkDialogIntent.Copy)

        assertNull(withTimeoutOrNull(100) { store.effects.first() })
        assertTrue(store.state.value.problem != null)
        assertFalse(store.state.value.working)
        assertEquals("Valid.", store.state.value.view?.line, "the link on screen is kept")
    }

    @Test
    fun takingTheLinkBackRevokesItAndShowsNoLink() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLink(live = true)
        val store = dialogStore(fake, backgroundScope)
        store.onIntent(FacultyStudentLinkDialogIntent.Start)

        store.onIntent(FacultyStudentLinkDialogIntent.TakeBack)

        assertEquals(1, fake.takenBack)
        assertEquals(false, store.state.value.view?.active)
        assertEquals("No link yet.", store.state.value.view?.line)
        assertFalse(store.state.value.working)
    }

    @Test
    fun copyingThePinSendsOnlyThePinAndAStatusThatCantBeReadGoesBackToChecking() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLink(live = true)
        val store = dialogStore(fake, backgroundScope)
        store.onIntent(FacultyStudentLinkDialogIntent.Start)

        store.onIntent(FacultyStudentLinkDialogIntent.CopyPin)
        assertEquals(FacultyStudentLinkDialogEffect.CopyToClipboard("1234"), store.effects.first())
        assertEquals("PIN copied.", store.state.value.message)

        fake.failure = IllegalStateException("offline")
        store.onIntent(FacultyStudentLinkDialogIntent.Start)
        assertNull(store.state.value.view)
        assertTrue(store.state.value.problem != null)
    }

    @Test
    fun theReducerClearsTheMessageWhenWorkStartsAndKeepsItAfterwards() {
        var state = FacultyStudentLinkDialogState(message = "old", problem = "p")
        state = reduceFacultyStudentLinkDialog(state, FacultyStudentLinkDialogResult.Working)
        assertTrue(state.working)
        assertNull(state.message)

        state = reduceFacultyStudentLinkDialog(state, FacultyStudentLinkDialogResult.Done("Copied."))
        assertEquals("Copied.", state.message)
        assertNull(state.problem)
        assertFalse(state.working)
    }
}
