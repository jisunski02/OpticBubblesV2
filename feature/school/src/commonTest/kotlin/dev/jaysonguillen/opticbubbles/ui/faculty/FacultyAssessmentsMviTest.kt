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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The teacher's online assessments: the rules, the reducer, the use cases and store against a fake repository, and the data layer against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyAssessmentsMviTest {
    private fun item(id: String, status: String, keyId: String = "K1", title: String = "Quiz $id") = FacultyAssessmentsItem(
        id = id, title = title, key = FacultyAssessmentsKeyRef(keyId, "Key $keyId"), schoolClass = FacultyAssessmentsClassRef("C1", "Class A"), status = status,
        timeLimitMinutes = 30, counts = FacultyAssessmentsCounts(enrolled = 20, submitted = 5),
    )

    private fun readyKey(id: String, name: String) = ReadyKey(id, name, SubjectRef("S1", "Math"), 20, 4)

    // ---- Rules --------------------------------------------------------------------------------------------------------

    @Test
    fun filtersKeepTheAssessmentsOfThatStatus() {
        val all = listOf(item("A", "draft"), item("B", "open"), item("C", "closed"), item("D", "draft"))
        assertEquals(listOf("A", "B", "C", "D"), all.under(FacultyAssessmentsFilter.All).map { it.id })
        assertEquals(listOf("A", "D"), all.under(FacultyAssessmentsFilter.Draft).map { it.id })
        assertEquals(listOf("B"), all.under(FacultyAssessmentsFilter.Open).map { it.id })
        assertEquals(listOf("C"), all.under(FacultyAssessmentsFilter.Closed).map { it.id })
    }

    @Test
    fun eachStatusOffersItsOwnActions() {
        val draft = facultyAssessmentsActionsFor("draft")
        assertTrue(draft.writeQuestionnaire && draft.openForStudents && draft.delete)
        assertFalse(draft.openRoom || draft.copyLink || draft.close)
        val open = facultyAssessmentsActionsFor("open")
        assertTrue(open.openRoom && open.copyLink && open.close)
        assertFalse(open.delete || open.openForStudents || open.writeQuestionnaire)
        val closed = facultyAssessmentsActionsFor("closed")
        assertTrue(closed.openRoom)
        assertFalse(closed.close || closed.delete || closed.copyLink)
    }

    @Test
    fun theTimeLimitStepsByFiveAndStaysBetweenOneAndSixHundred() {
        assertEquals(35, facultyAssessmentsStepMinutes(30, +1))
        assertEquals(25, facultyAssessmentsStepMinutes(30, -1))
        assertEquals(30, facultyAssessmentsStepMinutes(28, +1), "lands on a multiple of five")
        assertEquals(25, facultyAssessmentsStepMinutes(28, -1))
        assertEquals(1, facultyAssessmentsStepMinutes(5, -1), "never below 1")
        assertEquals(600, facultyAssessmentsStepMinutes(600, +1), "never above 600")
        assertEquals(1, facultyAssessmentsClampMinutes(-3))
        assertEquals(600, facultyAssessmentsClampMinutes(9999))
    }

    @Test
    fun theWordingForTimesAndModes() {
        assertEquals("45 min", facultyAssessmentsTimeLabel(45))
        assertEquals("1 h", facultyAssessmentsTimeLabel(60))
        assertEquals("1 h 30 min", facultyAssessmentsTimeLabel(90))
        assertEquals("Start together", facultyAssessmentsStartModeLabel("together"))
        assertEquals("Anytime", facultyAssessmentsStartModeLabel("anytime"))
        assertEquals("Off", facultyAssessmentsGiveBackLabel(0))
        assertEquals("10 minutes", facultyAssessmentsGiveBackLabel(10))
        assertEquals("Math · Key K1", facultyAssessmentsSubtitle(item("A", "draft").copy(schoolClass = FacultyAssessmentsClassRef("C1", "Class A", kotlinx.serialization.json.JsonPrimitive("Math")))))
        assertEquals(
            "Math", facultyAssessmentsSubtitle(item("A", "draft").copy(title = "Key K1 quiz", schoolClass = FacultyAssessmentsClassRef("C1", "Class A", kotlinx.serialization.json.JsonPrimitive("Math")))),
            "the key's name is not said again when the title already has it",
        )
        assertEquals("20 enrolled · 5 submitted", facultyAssessmentsCountsLine(FacultyAssessmentsCounts(enrolled = 20, submitted = 5)))
        assertTrue(FACULTY_ASSESSMENTS_LINK_INSTRUCTION.contains("yyyymmdd") && FACULTY_ASSESSMENTS_LINK_INSTRUCTION.contains("last 4 characters"))
    }

    @Test
    fun aDraftReportsItsFirstProblemInOrder() {
        var draft = FacultyAssessmentsDraft()
        assertEquals("Choose a subject.", facultyAssessmentsProblem(draft, null))
        draft = draft.copy(subjectId = "S1")
        assertEquals("Choose an answer key.", facultyAssessmentsProblem(draft, null))
        draft = draft.copy(keyId = "K1")
        assertEquals("Choose at least one class.", facultyAssessmentsProblem(draft, "Midterm"))
        draft = draft.copy(classIds = setOf("C1"))
        assertNull(facultyAssessmentsProblem(draft, "Midterm"), "the title falls back to the key's name")
        assertEquals("Give the assessment a title.", facultyAssessmentsProblem(draft, ""))
        assertEquals("Midterm", draft.titleOr("Midterm"))
        assertEquals("Quiz 1", draft.copy(title = "  Quiz 1 ").titleOr("Midterm"))
        assertEquals("The time limit is between 1 and 600 minutes.", facultyAssessmentsProblem(draft.copy(minutes = 0), "Midterm"))
    }

    @Test
    fun aDraftIsReadyToOpenOnlyWithACompleteQuestionnaire() {
        assertNull(facultyAssessmentsOpenBlock(null), "unknown: the school decides")
        assertNull(facultyAssessmentsOpenBlock(FacultyAssessmentsProgress("K1", 20, 20, true)))
        assertEquals("Write the questionnaire first (7 of 20 written).", facultyAssessmentsOpenBlock(FacultyAssessmentsProgress("K1", 7, 20, false)))
    }

    @Test
    fun theTitleGetsTheClassNameOnlyWhenSeveralClassesAreMade() {
        assertEquals("Quiz 1", facultyAssessmentsClassTitle("Quiz 1", "English 1", severalClasses = false))
        assertEquals("Quiz 1 · English 1", facultyAssessmentsClassTitle("Quiz 1", "English 1", severalClasses = true))
    }

    @Test
    fun onlyClassesWithADraftOrOpenAssessmentOfTheSameKeyAreBlocked() {
        val items = listOf(
            item("A", "draft").copy(schoolClass = FacultyAssessmentsClassRef("C1", "E1")),
            item("B", "open").copy(schoolClass = FacultyAssessmentsClassRef("C2", "E2")),
            item("C", "closed").copy(schoolClass = FacultyAssessmentsClassRef("C3", "E3")),
            item("D", "draft", keyId = "K2").copy(schoolClass = FacultyAssessmentsClassRef("C4", "E4")),
        )
        assertEquals(setOf("C1", "C2"), facultyAssessmentsBlockedClasses(items, "K1"))
        assertEquals(setOf("C4"), facultyAssessmentsBlockedClasses(items, "K2"))
        assertTrue(facultyAssessmentsBlockedClasses(items, null).isEmpty())
    }

    @Test
    fun togglingClassesNeverTicksABlockedOneAndAllClassesTicksOrUnticksTheRest() {
        assertEquals(setOf("C1"), facultyAssessmentsToggleClass(emptySet(), "C1", blocked = setOf("C2")))
        assertEquals(emptySet(), facultyAssessmentsToggleClass(setOf("C1"), "C1", blocked = emptySet()))
        assertEquals(emptySet(), facultyAssessmentsToggleClass(emptySet(), "C2", blocked = setOf("C2")))
        val all = listOf("C1", "C2", "C3")
        assertEquals(setOf("C1", "C3"), facultyAssessmentsToggleAll(all, emptySet(), blocked = setOf("C2")))
        assertEquals(emptySet(), facultyAssessmentsToggleAll(all, setOf("C1", "C3"), blocked = setOf("C2")))
        assertEquals(emptySet(), facultyAssessmentsToggleAll(listOf("C1"), emptySet(), blocked = setOf("C1")))
    }

    @Test
    fun copyAllListsTheClassNameAndLinkOfEachOpenedClassOnly() {
        val rows = listOf(
            FacultyAssessmentsBatchRow("C1", "English 1", "Quiz · English 1", "N1", "https://s.test/oa/1"),
            FacultyAssessmentsBatchRow("C2", "English 2", "Quiz · English 2", "N2", problem = "Write the questionnaire first."),
            FacultyAssessmentsBatchRow("C3", "English 3", "Quiz · English 3", "N3", "https://s.test/oa/3"),
        )
        assertEquals("English 1: https://s.test/oa/1\nEnglish 3: https://s.test/oa/3", facultyAssessmentsCopyAllText(rows))
        assertEquals("Open for students", facultyAssessmentsBatchRowLine(rows[0]))
        assertEquals("Saved as a draft. Write the questionnaire first.", facultyAssessmentsBatchRowLine(rows[1]))
        assertEquals("Not created", facultyAssessmentsBatchRowLine(FacultyAssessmentsBatchRow("C4", "English 4", "t")))
    }

    // ---- Reducer ------------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsFiltersAndKeepsTheListWhenSomethingFails() {
        var state = reduceFacultyAssessments(FacultyAssessmentsState(), FacultyAssessmentsUpdate.Loaded(listOf(item("A", "draft"), item("B", "open"))))
        assertFalse(state.loading)
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.Filtered(FacultyAssessmentsFilter.Open))
        assertEquals(listOf("B"), state.visible.map { it.id })
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.Working("B"))
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.Failed("The questionnaire is not finished."))
        assertEquals("The questionnaire is not finished.", state.problem)
        assertNull(state.working)
        assertEquals(2, state.items?.size, "what was on screen stays")
    }

    @Test
    fun choosingAnotherSubjectClearsTheClassAndKeyAndKeysOfAnOldSubjectAreIgnored() {
        var state = reduceFacultyAssessments(FacultyAssessmentsState(), FacultyAssessmentsUpdate.NewOpened)
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.SubjectPicked("S1"))
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.ClassToggled("C1"))
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.KeysLoaded("S1", listOf(readyKey("K1", "Midterm"))))
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.KeyPicked("K1"))
        assertEquals("Midterm", state.newAssessment?.keyName)

        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.SubjectPicked("S2"))
        assertTrue(state.newAssessment?.draft?.classIds.orEmpty().isEmpty())
        assertNull(state.newAssessment?.draft?.keyId)
        assertNull(state.newAssessment?.keys)
        state = reduceFacultyAssessments(state, FacultyAssessmentsUpdate.KeysLoaded("S1", listOf(readyKey("K1", "Midterm"))))
        assertNull(state.newAssessment?.keys, "the late answer for the first subject is dropped")
    }

    // ---- Use cases and store, against a fake school ---------------------------------------------------------------------

    private class FakeAssessments(var refuseOpen: String? = null, val refuseCreate: Set<String> = emptySet(), val refuseOpenOf: Set<String> = emptySet()) : FacultyAssessmentsRepository {
        val calls = mutableListOf<String>()
        val rows = mutableListOf<FacultyAssessmentsItem>()
        var questionnaireComplete = true
        override suspend fun assessments(): List<FacultyAssessmentsItem> { calls += "list"; return rows.toList() }
        override suspend fun setup() = FacultyAssessmentsSetup(
            listOf(SubjectRef("S1", "Math")),
            listOf(
                ClassEntry("C1", "Class A", SubjectRef("S1", "Math"), YearRef("Y1", "2026")), ClassEntry("C2", "Class B", SubjectRef("S1", "Math"), YearRef("Y1", "2026")),
                ClassEntry("C3", "Class C", SubjectRef("S1", "Math"), YearRef("Y1", "2026")), ClassEntry("C9", "Other", SubjectRef("S2", "Art"), YearRef("Y1", "2026")),
            ),
        )
        override suspend fun keysOf(subjectId: String) = listOf(ReadyKey("K1", "Midterm", SubjectRef(subjectId, "Math"), 20, 4))
        override suspend fun progress(keyId: String) = FacultyAssessmentsProgress(keyId, if (questionnaireComplete) 20 else 7, 20, questionnaireComplete)
        override suspend fun create(draft: FacultyAssessmentsDraft, keyId: String, classIds: List<String>, title: String): FacultyAssessmentsItem {
            val classId = classIds.joinToString(",")
            calls += "create $keyId $classId $title ${draft.minutes} ${draft.startMode} ${draft.giveBackMinutes} ${draft.shuffleChoices}"
            if (classIds.any { it in refuseCreate }) throw IllegalStateException("refused $classId")
            // The first assessment is N1, as a single one always was; later ones are N2, N3...
            return FacultyAssessmentsItem("N${rows.size + 1}", title, FacultyAssessmentsKeyRef(keyId, "Midterm"), FacultyAssessmentsClassRef(classIds.first(), "Class $classId"), "draft").also { rows += it }
        }
        override suspend fun open(assessmentId: String): String {
            refuseOpen?.let { throw IllegalStateException(it) }
            if (rows.firstOrNull { it.id == assessmentId }?.schoolClass?.id in refuseOpenOf) throw IllegalStateException("questionnaire_incomplete")
            calls += "open $assessmentId"
            rows.replaceAll { if (it.id == assessmentId) it.copy(status = "open") else it }
            return "https://school.test/oa/$assessmentId"
        }
        override suspend fun link(assessmentId: String): String { calls += "link $assessmentId"; return "https://school.test/oa/tok" }
        override suspend fun close(assessmentId: String) { calls += "close $assessmentId"; rows.replaceAll { if (it.id == assessmentId) it.copy(status = "closed") else it } }
        override suspend fun delete(assessmentId: String) { calls += "delete $assessmentId"; rows.removeAll { it.id == assessmentId } }
    }

    private fun store(fake: FacultyAssessmentsRepository, scope: CoroutineScope) = FacultyAssessmentsStore(
        LoadFacultyAssessments(fake), LoadFacultyAssessmentsSetup(fake), LoadFacultyAssessmentsKeys(fake), LoadFacultyAssessmentsProgress(fake),
        CreateFacultyAssessments(fake), OpenFacultyAssessment(fake), ShowFacultyAssessmentLink(fake), CloseFacultyAssessment(fake), DeleteFacultyAssessment(fake), scope,
    )

    @Test
    fun theCreateUseCaseTurnsDownAnInvalidDraftWithoutAskingTheSchool() = runTest {
        val fake = FakeAssessments()
        val outcome = CreateFacultyAssessments(fake)(FacultyAssessmentsDraft(subjectId = "S1", keyId = "K1"), "Midterm", emptyList())
        assertEquals(SchoolOutcome.Failure("Choose at least one class."), outcome)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun startingLoadsTheListAndHowMuchOfEachDraftsQuestionnaireIsWritten() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments().apply { rows += item("A", "draft"); rows += item("B", "open", keyId = "K2"); questionnaireComplete = false }
        val store = store(fake, backgroundScope)

        store.onIntent(FacultyAssessmentsIntent.Start)

        assertEquals(2, store.state.value.items?.size)
        assertEquals(setOf("K1"), store.state.value.progress.keys, "only the draft's key is read")
        assertEquals(7, store.state.value.progress["K1"]?.written)
    }

    @Test
    fun aNewAssessmentIsFilledInThenCreatedWithTheKeysNameAsTitle() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)

        store.onIntent(FacultyAssessmentsIntent.OpenNew)
        assertEquals(1, store.state.value.newAssessment?.setup?.subjects?.size)
        store.onIntent(FacultyAssessmentsIntent.PickSubject("S1"))
        assertEquals(listOf("C1", "C2", "C3"), store.state.value.newAssessment?.setup?.classesOf("S1")?.map { it.id }, "only this subject's classes")
        store.onIntent(FacultyAssessmentsIntent.PickKey("K1"))
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C1"))
        assertNull(store.state.value.newAssessment?.blocker)
        store.onIntent(FacultyAssessmentsIntent.SetOpenNow(false))
        store.onIntent(FacultyAssessmentsIntent.StepMinutes(+1))
        store.onIntent(FacultyAssessmentsIntent.PickStartMode("anytime"))
        store.onIntent(FacultyAssessmentsIntent.PickGiveBack(10))
        store.onIntent(FacultyAssessmentsIntent.SetShuffle(true))
        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals("create K1 C1 Midterm 35 anytime 10 true", fake.calls.single { it.startsWith("create") })
        assertTrue(fake.calls.none { it.startsWith("open") }, "the switch is off: only a draft")
        assertNull(store.state.value.newAssessment, "the box closes")
        assertEquals(listOf("N1"), store.state.value.items?.map { it.id })
        assertNull(store.state.value.working)
    }

    private fun TestScope.openedBox(fake: FakeAssessments): FacultyAssessmentsStore {
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)
        store.onIntent(FacultyAssessmentsIntent.OpenNew)
        store.onIntent(FacultyAssessmentsIntent.PickSubject("S1"))
        store.onIntent(FacultyAssessmentsIntent.PickKey("K1"))
        return store
    }

    @Test
    fun severalClassesAreCreatedInOrderWithTheClassNameInTheTitleAndOpenedWithTheirOwnLinks() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleAllClasses)
        store.onIntent(FacultyAssessmentsIntent.SetTitle("Quiz 1"))

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals(
            listOf(
                "create K1 C1 Quiz 1 · Class A 30 together 0 false", "open N1",
                "create K1 C2 Quiz 1 · Class B 30 together 0 false", "open N2",
                "create K1 C3 Quiz 1 · Class C 30 together 0 false", "open N3",
            ),
            fake.calls.filter { it.startsWith("create") || it.startsWith("open") },
        )
        val rows = store.state.value.newAssessment?.results.orEmpty()
        assertEquals(listOf("https://school.test/oa/N1", "https://school.test/oa/N2", "https://school.test/oa/N3"), rows.map { it.link })
        assertEquals(listOf("C1", "C2", "C3"), rows.map { it.classId })
        assertNull(store.state.value.working)
        assertEquals(3, store.state.value.items?.size, "the list is reloaded")
    }

    @Test
    fun aClassThatFailsToBeMadeDoesNotStopTheOthersAndIsNeverOpened() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments(refuseCreate = setOf("C2"))
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleAllClasses)

        store.onIntent(FacultyAssessmentsIntent.Create)

        val rows = store.state.value.newAssessment?.results.orEmpty()
        assertEquals(listOf(true, false, true), rows.map { it.opened })
        assertNull(rows[1].assessmentId)
        assertNotNull(rows[1].problem)
        assertEquals(listOf("open N1", "open N2"), fake.calls.filter { it.startsWith("open") }, "nothing was opened for the failed class")
    }

    @Test
    fun aClassThatCannotBeOpenedStaysADraftWhileTheOthersGetLinks() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments(refuseOpenOf = setOf("C1"))
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C1"))
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C2"))

        store.onIntent(FacultyAssessmentsIntent.Create)

        val rows = store.state.value.newAssessment?.results.orEmpty()
        assertEquals("N1", rows[0].assessmentId)
        assertNull(rows[0].link)
        assertNotNull(rows[0].problem)
        assertTrue(rows[1].opened)
        assertEquals("draft", store.state.value.items?.first { it.id == "N1" }?.status)
    }

    @Test
    fun withTheSwitchOffSeveralClassesBecomeDraftsAndTheBoxCloses() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleAllClasses)
        store.onIntent(FacultyAssessmentsIntent.SetOpenNow(false))

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals(3, fake.calls.count { it.startsWith("create") })
        assertTrue(fake.calls.none { it.startsWith("open") })
        assertNull(store.state.value.newAssessment)
        assertEquals("3 drafts are ready.", store.state.value.message)
    }

    @Test
    fun aSingleClassThatCannotBeMadeKeepsTheFormOpenWithTheReason() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments(refuseCreate = setOf("C1"))
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C1"))

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertNotNull(store.state.value.newAssessment?.problem)
        assertNull(store.state.value.newAssessment?.results)
        assertNull(store.state.value.working)
    }

    @Test
    fun aClassWithADraftOrOpenAssessmentOfTheKeyCannotBeTickedAndIsSkipped() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments().apply { rows += item("A", "draft").copy(schoolClass = FacultyAssessmentsClassRef("C2", "Class B")) }
        val store = openedBox(fake)
        assertEquals(setOf("C2"), store.state.value.blockedClassIds)

        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C2"))
        assertTrue(store.state.value.newAssessment?.draft?.classIds.orEmpty().isEmpty(), "a blocked class cannot be ticked")
        store.onIntent(FacultyAssessmentsIntent.ToggleAllClasses)
        assertEquals(setOf("C1", "C3"), store.state.value.newAssessment?.draft?.classIds)
        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals(listOf("C1", "C3"), fake.calls.filter { it.startsWith("create") }.map { it.split(" ")[2] })
    }

    @Test
    fun aSubjectWithOneClassHasItTickedAndPickingABlockingKeyUnticksIt() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments().apply { rows += item("A", "open").copy(schoolClass = FacultyAssessmentsClassRef("C9", "Other")) }
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)
        store.onIntent(FacultyAssessmentsIntent.OpenNew)

        store.onIntent(FacultyAssessmentsIntent.PickSubject("S2"))
        assertEquals(setOf("C9"), store.state.value.newAssessment?.draft?.classIds)
        store.onIntent(FacultyAssessmentsIntent.PickKey("K1"))
        assertTrue(store.state.value.newAssessment?.draft?.classIds.orEmpty().isEmpty())

        store.onIntent(FacultyAssessmentsIntent.PickSubject("S1"))
        assertTrue(store.state.value.newAssessment?.draft?.classIds.orEmpty().isEmpty(), "three classes: none ticked by default")
    }

    @Test
    fun createDoesNothingUntilTheDraftIsValid() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.OpenNew)

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertTrue(fake.calls.none { it.startsWith("create") })
        assertEquals("Choose a subject.", store.state.value.newAssessment?.problem)
    }

    @Test
    fun openingMakesTheLinkAppearAndTheCardBecomesOpen() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments().apply { rows += item("A", "draft") }
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)

        store.onIntent(FacultyAssessmentsIntent.OpenForStudents("A"))

        assertEquals(FacultyAssessmentsLinkView("Quiz A", "https://school.test/oa/A"), store.state.value.linkView)
        assertEquals("open", store.state.value.items?.single()?.status)
        store.onIntent(FacultyAssessmentsIntent.CloseLink)
        assertNull(store.state.value.linkView)
    }

    @Test
    fun aRefusedOpenShowsAProblemAndKeepsTheList() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments(refuseOpen = "questionnaire_incomplete").apply { rows += item("A", "draft") }
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)

        store.onIntent(FacultyAssessmentsIntent.OpenForStudents("A"))

        assertNotNull(store.state.value.problem)
        assertNull(store.state.value.linkView)
        assertEquals("draft", store.state.value.items?.single()?.status)
        assertNull(store.state.value.working, "the buttons come back")
    }

    @Test
    fun anOpenAssessmentsLinkIsAskedForAndAssessmentsAreClosedAndDeleted() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments().apply { rows += item("A", "open"); rows += item("B", "draft") }
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)

        store.onIntent(FacultyAssessmentsIntent.ShowLink("A"))
        assertEquals("https://school.test/oa/tok", store.state.value.linkView?.url)
        store.onIntent(FacultyAssessmentsIntent.CloseAssessment("A"))
        assertEquals("closed", store.state.value.items?.first { it.id == "A" }?.status)
        store.onIntent(FacultyAssessmentsIntent.Delete("B"))

        assertEquals(listOf("A"), store.state.value.items?.map { it.id })
        assertTrue(fake.calls.containsAll(listOf("link A", "close A", "delete B")))
    }

    @Test
    fun theFilterChoiceIsKept() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments().apply { rows += item("A", "draft"); rows += item("B", "closed") }
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyAssessmentsIntent.Start)

        store.onIntent(FacultyAssessmentsIntent.PickFilter(FacultyAssessmentsFilter.Closed))

        assertEquals(listOf("B"), store.state.value.visible.map { it.id })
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
    private fun requests() = seen.map { "${it.method.value} ${it.url.encodedPath}" }

    @Test
    fun theListIsReadWithItsCountsLinkAndSubjectInEitherShape() = runTest {
        answers["GET /v1/assessments"] = """{"assessments":[
            {"id":"A1","title":"Quiz","key":{"id":"K1","name":"Midterm"},"class":{"id":"C1","name":"Class A","subject":"Math"},"status":"open","start_mode":"anytime","time_limit_minutes":45,
             "connection_give_back_minutes":10,"shuffle_choices":true,"link":{"url":"https://school.test/oa/t"},"counts":{"enrolled":30,"not_here":10,"waiting":0,"ongoing":15,"submitted":5}},
            {"id":"A2","title":"Other","key":{"id":"K2","name":"Final"},"class":{"id":"C2","name":"Class B","subject":{"id":"S1","name":"Science"}},"status":"draft","link":null}]}"""

        val rows = FacultyAssessmentsServerRepository(api()).assessments()

        assertEquals(listOf("GET /v1/assessments"), requests())
        assertEquals("https://school.test/oa/t", rows[0].link?.url)
        assertEquals(30, rows[0].counts.enrolled)
        assertEquals(5, rows[0].counts.submitted)
        assertEquals(10, rows[0].giveBackMinutes)
        assertEquals("anytime", rows[0].startMode)
        assertEquals("Math", rows[0].schoolClass.subjectName)
        assertEquals("Science", rows[1].schoolClass.subjectName)
        assertNull(rows[1].link)
    }

    @Test
    fun createSendsTheDraftAndOpenPostsThenReadsTheLinkAndCloseAndDeleteGoToTheirAddresses() = runTest {
        answers["POST /v1/assessments"] = """{"id":"N1","title":"Midterm","key":{"id":"K1","name":"Midterm"},"class":{"id":"C1","name":"Class A"},"status":"draft"}"""
        answers["GET /v1/assessments/N1/link"] = """{"url":"https://school.test/oa/tok"}"""
        val repository = FacultyAssessmentsServerRepository(api())

        val created = repository.create(FacultyAssessmentsDraft(minutes = 900, startMode = "anytime", giveBackMinutes = 5, shuffleChoices = true), "K1", listOf("C1"), "Midterm")
        val url = repository.open("N1")
        repository.close("N1")
        repository.delete("N1")

        assertEquals("N1", created.id)
        assertEquals("https://school.test/oa/tok", url)
        assertEquals(
            listOf("POST /v1/assessments", "POST /v1/assessments/N1/open", "GET /v1/assessments/N1/link", "POST /v1/assessments/N1/close", "DELETE /v1/assessments/N1"),
            requests(),
        )
        val body = bodyOf(seen[0])
        assertTrue(body.contains(""""answer_key_id":"K1""""), body)
        assertTrue(body.contains(""""class_id":"C1""""), body)
        assertTrue(!body.contains("class_ids"), "one class still sends class_id: $body")
        assertTrue(body.contains(""""title":"Midterm""""), body)
        assertTrue(body.contains(""""time_limit_minutes":600"""), "clamped: $body")
        assertTrue(body.contains(""""start_mode":"anytime""""), body)
        assertTrue(body.contains(""""connection_give_back_minutes":5"""), body)
        assertTrue(body.contains(""""shuffle_choices":true"""), body)
    }

    @Test
    fun severalClassesAreSentAsSeparatePostsInOrderAndOpenIsNeverCalledForAFailedOne() = runTest {
        answers["POST /v1/assessments"] = """{"id":"N1","title":"Quiz","key":{"id":"K1","name":"Midterm"},"class":{"id":"C1","name":"Class A"},"status":"draft"}"""
        answers["GET /v1/assessments/N1/link"] = """{"url":"https://school.test/oa/tok"}"""
        val repository = FacultyAssessmentsServerRepository(api())
        val draft = FacultyAssessmentsDraft(subjectId = "S1", classIds = setOf("C1", "C2"), keyId = "K1", openNow = false)
        val classes = listOf(
            ClassEntry("C1", "Class A", SubjectRef("S1", "Math"), YearRef("Y1", "2026")), ClassEntry("C2", "Class B", SubjectRef("S1", "Math"), YearRef("Y1", "2026")),
        )

        val outcome = CreateFacultyAssessments(repository)(draft, "Quiz", classes)

        assertEquals(listOf("POST /v1/assessments", "POST /v1/assessments"), requests())
        assertTrue(bodyOf(seen[0]).contains(""""class_id":"C1""""), bodyOf(seen[0]))
        assertTrue(bodyOf(seen[0]).contains(""""title":"Quiz · Class A""""), bodyOf(seen[0]))
        assertTrue(bodyOf(seen[1]).contains(""""class_id":"C2""""), bodyOf(seen[1]))
        assertTrue(bodyOf(seen[1]).contains(""""title":"Quiz · Class B""""), bodyOf(seen[1]))
        assertEquals(2, (outcome as SchoolOutcome.Success).value.size)
        seen.clear()

        CreateFacultyAssessments(repository)(draft.copy(openNow = true), "Quiz", classes.take(1))
        assertEquals(listOf("POST /v1/assessments", "POST /v1/assessments/N1/open", "GET /v1/assessments/N1/link"), requests())
        assertTrue(bodyOf(seen[0]).contains(""""title":"Quiz""""), "one class: the title as typed")
        assertTrue(!bodyOf(seen[0]).contains("·"), bodyOf(seen[0]))
    }

    @Test
    fun theQuestionnaireProgressCountsOnlyItemsWithTextAndEveryChoice() = runTest {
        answers["GET /v1/keys/K1/questionnaire"] = """{"key":{"id":"K1","name":"Midterm","questions":3,"choices":2},"complete":false,"items":[
            {"item_no":1,"body":"Q1","image":null,"choices":[{"position":1,"body":"a","image":null},{"position":2,"body":"b","image":null}]},
            {"item_no":2,"body":"Q2","image":null,"choices":[{"position":1,"body":"a","image":null},{"position":2,"body":"","image":{"id":"I1","alt":""}}]},
            {"item_no":3,"body":"","image":null,"choices":[{"position":1,"body":"","image":null},{"position":2,"body":"","image":null}]}]}"""

        val progress = FacultyAssessmentsServerRepository(api()).progress("K1")

        assertEquals(listOf("GET /v1/keys/K1/questionnaire"), requests())
        assertEquals(FacultyAssessmentsProgress("K1", written = 2, total = 3, complete = false), progress)
        assertEquals("2 of 3 written", facultyAssessmentsProgressLine(progress))
    }

    @Test
    fun theSetupReadsSubjectsAndThisYearsClassesAndKeysComeFromTheUsableOnes() = runTest {
        answers["GET /v1/school-years"] = """{"school_years":[{"id":"Y1","label":"2026","is_current":true}]}"""
        answers["GET /v1/subjects"] = """{"subjects":[{"id":"S1","name":"Math"}]}"""
        answers["GET /v1/classes"] = """{"classes":[{"id":"C1","name":"Class A","subject":{"id":"S1","name":"Math"},"school_year":{"id":"Y1","label":"2026"}}]}"""
        answers["GET /v1/subjects/S1/keys"] = """{"keys":[{"id":"K1","name":"Midterm","subject":{"id":"S1","name":"Math"},"questions":20,"choices":4}]}"""
        val repository = FacultyAssessmentsServerRepository(api())

        val setup = repository.setup()
        val keys = repository.keysOf("S1")

        assertEquals(listOf("Math"), setup.subjects.map { it.name })
        assertEquals(listOf("C1"), setup.classesOf("S1").map { it.id })
        assertTrue(keys.all { it.id == "K1" })
        assertTrue(seen.any { it.url.encodedPath == "/v1/classes" && it.url.parameters["school_year"] == "Y1" })
    }

    // ---- One room shared by several classes -------------------------------------------------------------------------------------

    @Test
    fun theRoomChoiceDefaultsToSeparateAndOnlyCountsWithTwoOrMoreClasses() {
        val draft = FacultyAssessmentsDraft()
        assertEquals(FacultyAssessmentsRoomMode.Separate, draft.roomMode)
        assertFalse(draft.sharesRoom(3), "separate is the default")
        val shared = draft.copy(roomMode = FacultyAssessmentsRoomMode.Shared)
        assertTrue(shared.sharesRoom(2))
        assertFalse(shared.sharesRoom(1), "one class has nothing to share")
        assertEquals("English 1 + English 2", facultyAssessmentsClassesLabel(listOf("English 1", "English 2")))
        assertEquals("separate", FacultyAssessmentsRoomMode.Separate.testName)
        assertEquals("shared", FacultyAssessmentsRoomMode.Shared.testName)
    }

    @Test
    fun aSharedRoomTakesAtMostTenClasses() {
        val draft = FacultyAssessmentsDraft(subjectId = "S1", keyId = "K1", roomMode = FacultyAssessmentsRoomMode.Shared, classIds = (1..10).map { "C$it" }.toSet())
        assertNull(facultyAssessmentsProblem(draft, "Midterm"))
        assertEquals("A shared room takes up to 10 classes.", facultyAssessmentsProblem(draft.copy(classIds = (1..11).map { "C$it" }.toSet()), "Midterm"))
        assertNull(facultyAssessmentsProblem(draft.copy(roomMode = FacultyAssessmentsRoomMode.Separate, classIds = (1..11).map { "C$it" }.toSet()), "Midterm"), "separate rooms have no such limit")
    }

    @Test
    fun theCreateBodySendsClassIdForOneClassAndClassIdsForSeveral() {
        val draft = FacultyAssessmentsDraft(minutes = 45)
        val single = facultyAssessmentsCreateBody(draft, "K1", listOf("C1"), "Quiz")
        assertTrue(single.contains(""""class_id":"C1""""), single)
        assertTrue(!single.contains("class_ids"), single)
        val several = facultyAssessmentsCreateBody(draft, "K1", listOf("C1", "C2"), "Quiz")
        assertTrue(several.contains(""""class_ids":["C1","C2"]"""), several)
        assertTrue(!several.contains(""""class_id":"""), several)
        assertTrue(several.contains(""""title":"Quiz""""), "no class suffix: $several")
        assertTrue(several.contains(""""time_limit_minutes":45"""), several)
    }

    @Test
    fun aCardOfASharedRoomSaysHowManyClassesAndASingleClassSaysNothing() {
        val shared = item("A", "open").copy(classes = listOf(FacultyAssessmentsRoomClass("C1", "English 1", 20), FacultyAssessmentsRoomClass("C2", "English 2", 18)))
        assertEquals("2 classes", facultyAssessmentsClassCountLabel(shared))
        assertNull(facultyAssessmentsClassCountLabel(item("A", "open")))
        assertNull(facultyAssessmentsClassCountLabel(item("A", "open").copy(classes = listOf(FacultyAssessmentsRoomClass("C1", "English 1", 20)))))
    }

    @Test
    fun theSharedChoiceMakesOneAssessmentForAllTheClassesTitledAsTyped() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C1"))
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C2"))
        store.onIntent(FacultyAssessmentsIntent.PickRoomMode(FacultyAssessmentsRoomMode.Shared))
        store.onIntent(FacultyAssessmentsIntent.SetTitle("Quiz 1"))

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals(listOf("create K1 C1,C2 Quiz 1 30 together 0 false", "open N1"), fake.calls.filter { it.startsWith("create") || it.startsWith("open") })
        val rows = store.state.value.newAssessment?.results.orEmpty()
        assertEquals(1, rows.size, "one row, one link")
        assertEquals("Class A + Class B", rows.single().className)
        assertEquals("Quiz 1", rows.single().title)
        assertEquals("https://school.test/oa/N1", rows.single().link)
    }

    @Test
    fun theDefaultStillMakesOneAssessmentPerClass() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C1"))
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C2"))

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals(listOf("C1", "C2"), fake.calls.filter { it.startsWith("create") }.map { it.split(" ")[2] })
    }

    @Test
    fun pickingSharedWithOneClassTickedStillMakesAPlainAssessment() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAssessments()
        val store = openedBox(fake)
        store.onIntent(FacultyAssessmentsIntent.ToggleClass("C1"))
        store.onIntent(FacultyAssessmentsIntent.PickRoomMode(FacultyAssessmentsRoomMode.Shared))
        store.onIntent(FacultyAssessmentsIntent.SetTitle("Quiz 1"))

        store.onIntent(FacultyAssessmentsIntent.Create)

        assertEquals("create K1 C1 Quiz 1 30 together 0 false", fake.calls.single { it.startsWith("create") })
    }

    @Test
    fun aSharedRoomIsOnePostWithClassIdsAndTheListReadsItsClasses() = runTest {
        answers["POST /v1/assessments"] = """{"id":"N1","title":"Quiz","key":{"id":"K1","name":"Midterm"},"class":{"id":"C1","name":"English 1 + English 2","subject":"English"},"status":"draft",
            "classes":[{"id":"C1","name":"English 1","enrolled":20},{"id":"C2","name":"English 2","enrolled":18}]}"""
        answers["GET /v1/assessments"] = """{"assessments":[{"id":"N1","title":"Quiz","key":{"id":"K1","name":"Midterm"},"class":{"id":"C1","name":"English 1 + English 2"},"status":"open",
            "classes":[{"id":"C1","name":"English 1","enrolled":20},{"id":"C2","name":"English 2","enrolled":18}]},
            {"id":"N2","title":"Old","key":{"id":"K1","name":"Midterm"},"class":{"id":"C3","name":"English 3"},"status":"open"}]}"""
        val repository = FacultyAssessmentsServerRepository(api())
        val draft = FacultyAssessmentsDraft(subjectId = "S1", classIds = setOf("C1", "C2"), keyId = "K1", openNow = false, roomMode = FacultyAssessmentsRoomMode.Shared)
        val classes = listOf(
            ClassEntry("C1", "English 1", SubjectRef("S1", "English"), YearRef("Y1", "2026")), ClassEntry("C2", "English 2", SubjectRef("S1", "English"), YearRef("Y1", "2026")),
        )

        val outcome = CreateFacultyAssessments(repository)(draft, "Quiz", classes)

        assertEquals(listOf("POST /v1/assessments"), requests(), "one POST for both classes")
        val body = bodyOf(seen[0])
        assertTrue(body.contains(""""class_ids":["C1","C2"]"""), body)
        assertTrue(!body.contains(""""class_id":"""), body)
        assertTrue(body.contains(""""title":"Quiz""""), body)
        assertTrue(!body.contains("·"), body)
        val row = (outcome as SchoolOutcome.Success).value.single()
        assertEquals("English 1 + English 2", row.className)
        seen.clear()

        val listed = repository.assessments()
        assertEquals("English 1 + English 2", listed[0].schoolClass.name)
        assertEquals(listOf("English 1", "English 2"), listed[0].classes.map { it.name })
        assertEquals(18, listed[0].classes[1].enrolled)
        assertTrue(listed[0].sharedRoom)
        assertTrue(listed[1].classes.isEmpty() && !listed[1].sharedRoom, "an older reply without classes reads as one class")
    }

    @Test
    fun eachClassIsItsOwnNameWithAColourThatStaysTheSame() {
        val shared = item("A", "open").copy(classes = listOf(FacultyAssessmentsRoomClass("C1", "7-Tulip", 12), FacultyAssessmentsRoomClass("C2", "7-Sampaguita", 20)), schoolClass = FacultyAssessmentsClassRef("C1", "7-Tulip + 7-Sampaguita"))
        assertEquals(listOf("7-Tulip", "7-Sampaguita"), facultyAssessmentsClassNames(shared), "the joined name from the server is not used")
        assertEquals(listOf("Class A"), facultyAssessmentsClassNames(item("B", "open").copy(schoolClass = FacultyAssessmentsClassRef("C1", "Class A"))))
        assertEquals(facultyAssessmentsClassTone("7-Tulip"), facultyAssessmentsClassTone("7-Tulip"))
        assertTrue(facultyAssessmentsClassTone("7-Tulip") in 0 until 6)
    }
}
