package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The questionnaire library's layers: the rules, the reducer, the store against a fake repository, and the data layer against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyQuestionnairesMviTest {
    private val math = SubjectRef("S1", "Mathematics")
    private val science = SubjectRef("S2", "Science")

    private fun key(id: String, name: String, subject: SubjectRef = math, written: Int? = null, total: Int = 10, complete: Boolean = false, unreadable: Boolean = false) =
        FacultyQuestionnairesKey(id, name, subject, total, 4, written?.let { FacultyAssessmentsProgress(id, it, total, complete) }, unreadable)

    // ---- Rules --------------------------------------------------------------------------------------------------------

    @Test
    fun theReadyRuleComesFromTheCompleteFlagAndTheFiltersSeparateReadyFromToFinish() {
        val ready = key("A", "Quiz 1", written = 10, complete = true)
        val unfinished = key("B", "Quiz 2", written = 3)
        val reading = key("C", "Quiz 3")
        val unreadable = key("D", "Quiz 4", unreadable = true)
        val all = listOf(ready, unfinished, reading, unreadable)

        assertEquals(listOf("A"), all.filter { FacultyQuestionnairesFilter.Ready.matches(it) }.map { it.id })
        assertEquals(listOf("B"), all.filter { FacultyQuestionnairesFilter.ToFinish.matches(it) }.map { it.id })
        assertEquals(4, all.count { FacultyQuestionnairesFilter.All.matches(it) })
        assertEquals(FacultyQuestionnairesCounts(keys = 4, ready = 1, toFinish = 1), facultyQuestionnairesCounts(all))
    }

    @Test
    fun searchIgnoresCaseAndSpacesAndLooksAtTheSubjectAndTheKeyName() {
        val quiz = key("A", "Midterm Quiz", math)
        assertTrue(facultyQuestionnairesMatchesSearch(quiz, ""))
        assertTrue(facultyQuestionnairesMatchesSearch(quiz, "  MIDTERMquiz "))
        assertTrue(facultyQuestionnairesMatchesSearch(quiz, "mathe matics"))
        assertTrue(!facultyQuestionnairesMatchesSearch(quiz, "science"))
    }

    @Test
    fun groupsFollowTheSubjectOrderKeepTheKeyOrderAndLeaveOutSubjectsWithNothingToShow() {
        val keys = listOf(key("A", "Alpha", science, written = 1), key("B", "Beta", math, written = 10, complete = true), key("C", "Gamma", science, written = 0))
        val subjects = listOf(math, science)

        val everything = facultyQuestionnairesGroups(subjects, keys, FacultyQuestionnairesFilter.All, "")
        assertEquals(listOf("S1", "S2"), everything.map { it.subject.id })
        assertEquals(listOf("A", "C"), everything[1].keys.map { it.id })

        val ready = facultyQuestionnairesGroups(subjects, keys, FacultyQuestionnairesFilter.Ready, "")
        assertEquals(listOf("S1"), ready.map { it.subject.id })
        assertTrue(facultyQuestionnairesGroups(subjects, keys, FacultyQuestionnairesFilter.All, "zzz").isEmpty())
    }

    @Test
    fun theWordingSaysHowMuchIsWrittenAndWhetherToWriteOrEdit() {
        assertEquals("10 items · 4 choices", facultyQuestionnairesSizeLine(key("A", "Quiz")))
        assertEquals("3 of 10 written", facultyQuestionnairesProgressLine(key("A", "Quiz", written = 3)))
        assertEquals("Reading…", facultyQuestionnairesProgressLine(key("A", "Quiz")))
        assertEquals("Could not read", facultyQuestionnairesProgressLine(key("A", "Quiz", unreadable = true)))
        assertEquals("Write questions", facultyQuestionnairesActionLabel(key("A", "Quiz", written = 0)))
        assertEquals("Write questions", facultyQuestionnairesActionLabel(key("A", "Quiz")))
        assertEquals("Edit questions", facultyQuestionnairesActionLabel(key("A", "Quiz", written = 1)))
        assertEquals(0.3f, facultyQuestionnairesFraction(key("A", "Quiz", written = 3)))
        assertEquals(0f, facultyQuestionnairesFraction(key("A", "Quiz")))
    }

    // ---- Reducer ------------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsKeepsWhatWasReadOnRefreshAndMarksAnUnreadableKey() {
        val library = FacultyQuestionnairesLibrary(listOf(math), listOf(key("A", "Quiz 1"), key("B", "Quiz 2")))
        var state = reduceFacultyQuestionnaires(FacultyQuestionnairesState(), FacultyQuestionnairesResult.Loaded(library))
        assertTrue(state.loaded && !state.loading)
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.ProgressRead(FacultyAssessmentsProgress("A", 4, 10, false)))
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Unreadable("B"))
        assertEquals(4, state.keys[0].progress?.written)
        assertTrue(state.keys[1].unreadable)

        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Loaded(library))
        assertEquals(4, state.keys[0].progress?.written, "a refresh keeps the count until the new one arrives")
        assertTrue(state.keys[1].unreadable)

        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.ProgressRead(FacultyAssessmentsProgress("B", 10, 10, true)))
        assertTrue(!state.keys[1].unreadable && state.keys[1].ready)
    }

    @Test
    fun theReducerFiltersSearchesFoldsAndAFailureKeepsTheList() {
        val library = FacultyQuestionnairesLibrary(listOf(math), listOf(key("A", "Quiz 1")))
        var state = reduceFacultyQuestionnaires(FacultyQuestionnairesState(), FacultyQuestionnairesResult.Loaded(library))
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Toggled("S1"))
        assertTrue(!state.isOpen("S1"))
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Searched("quiz"))
        assertTrue(state.isOpen("S1"), "a search shows every match whatever is folded")
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Searched(""))
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Toggled("S1"))
        assertTrue(state.isOpen("S1"))
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Filtered(FacultyQuestionnairesFilter.Ready))
        assertEquals(FacultyQuestionnairesFilter.Ready, state.filter)
        assertTrue(state.groups.isEmpty())
        state = reduceFacultyQuestionnaires(state, FacultyQuestionnairesResult.Failed("Offline"))
        assertEquals("Offline", state.problem)
        assertEquals(1, state.keys.size)
    }

    // ---- Use cases and store against a fake repository ---------------------------------------------------------------------

    private class FakeLibrary : FacultyQuestionnairesRepository {
        val subjects = listOf(SubjectRef("S1", "Mathematics"), SubjectRef("S2", "Science"))
        val keysBySubject = mapOf(
            "S1" to listOf(ReadyKey("K1", "Quiz 1", SubjectRef("S1", "Mathematics"), 10, 4), ReadyKey("K2", "Quiz 2", SubjectRef("S1", "Mathematics"), 10, 4)),
            "S2" to listOf(ReadyKey("K3", "Lab", SubjectRef("S2", "Science"), 20, 5)),
        )
        val written = mutableMapOf("K1" to 10, "K2" to 4, "K3" to 0)
        val failing = mutableSetOf<String>()
        val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
        var subjectsFail = false

        override suspend fun subjects(): List<SubjectRef> = if (subjectsFail) throw IllegalStateException("down") else subjects
        override suspend fun keysOf(subjectId: String): List<ReadyKey> = keysBySubject.getValue(subjectId)
        override suspend fun progress(keyId: String): FacultyAssessmentsProgress {
            gates[keyId]?.await()
            if (keyId in failing) throw IllegalStateException("cannot read")
            val total = if (keyId == "K3") 20 else 10
            return FacultyAssessmentsProgress(keyId, written.getValue(keyId), total, written.getValue(keyId) == total)
        }
    }

    private fun store(fake: FakeLibrary, scope: CoroutineScope) =
        FacultyQuestionnairesStore(LoadFacultyQuestionnairesLibrary(fake), ReadFacultyQuestionnairesProgress(fake), scope)

    @Test
    fun startLoadsTheKeysByTheirSubjectAndReadsEachCount() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeLibrary(), backgroundScope)
        store.onIntent(FacultyQuestionnairesIntent.Start)

        val state = store.state.value
        assertEquals(listOf("K1", "K2", "K3"), state.keys.map { it.id })
        assertEquals(listOf("S1", "S1", "S2"), state.keys.map { it.subject.id })
        assertEquals(FacultyQuestionnairesCounts(keys = 3, ready = 1, toFinish = 2), state.counts)
        assertEquals(listOf("Mathematics", "Science"), state.groups.map { it.subject.name })
    }

    @Test
    fun theKeysAreShownAtOnceAndEachCountAppearsWhenItArrives() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLibrary()
        fake.gates["K2"] = CompletableDeferred()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnairesIntent.Start)

        assertEquals(3, store.state.value.keys.size)
        assertNotNull(store.state.value.keys.first { it.id == "K1" }.progress)
        assertNull(store.state.value.keys.first { it.id == "K2" }.progress, "K2 is still being read")

        fake.gates.getValue("K2").complete(Unit)
        assertEquals(4, store.state.value.keys.first { it.id == "K2" }.progress?.written)
    }

    @Test
    fun aKeyThatCannotBeReadSaysSoAndTheOthersStillShowAndRetryReadsItAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLibrary()
        fake.failing += "K2"
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnairesIntent.Start)

        assertTrue(store.state.value.keys.first { it.id == "K2" }.unreadable)
        assertNotNull(store.state.value.keys.first { it.id == "K1" }.progress)
        assertNotNull(store.state.value.keys.first { it.id == "K3" }.progress)

        fake.failing.clear()
        store.onIntent(FacultyQuestionnairesIntent.Retry("K2"))
        assertTrue(!store.state.value.keys.first { it.id == "K2" }.unreadable)
        assertEquals(4, store.state.value.keys.first { it.id == "K2" }.progress?.written)
    }

    @Test
    fun aRefreshKeepsTheListAndTheOldCountsUntilTheNewOnesArrive() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLibrary()
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnairesIntent.Start)

        fake.written["K2"] = 9
        fake.gates["K2"] = CompletableDeferred()
        store.onIntent(FacultyQuestionnairesIntent.Start)
        assertEquals(3, store.state.value.keys.size)
        assertEquals(4, store.state.value.keys.first { it.id == "K2" }.progress?.written, "the old count stays while it is read again")

        fake.gates.getValue("K2").complete(Unit)
        assertEquals(9, store.state.value.keys.first { it.id == "K2" }.progress?.written)
    }

    @Test
    fun aFailedLoadShowsAProblemAndALaterStartRecovers() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeLibrary()
        fake.subjectsFail = true
        val store = store(fake, backgroundScope)
        store.onIntent(FacultyQuestionnairesIntent.Start)
        assertNotNull(store.state.value.problem)
        assertTrue(!store.state.value.loading && !store.state.value.loaded)

        fake.subjectsFail = false
        store.onIntent(FacultyQuestionnairesIntent.Start)
        assertNull(store.state.value.problem)
        assertEquals(3, store.state.value.keys.size)
    }

    @Test
    fun filterSearchAndFoldingChangeWhatIsShown() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeLibrary(), backgroundScope)
        store.onIntent(FacultyQuestionnairesIntent.Start)

        store.onIntent(FacultyQuestionnairesIntent.PickFilter(FacultyQuestionnairesFilter.ToFinish))
        assertEquals(listOf("K2", "K3"), store.state.value.groups.flatMap { it.keys }.map { it.id })
        store.onIntent(FacultyQuestionnairesIntent.PickFilter(FacultyQuestionnairesFilter.Ready))
        assertEquals(listOf("K1"), store.state.value.groups.flatMap { it.keys }.map { it.id })

        store.onIntent(FacultyQuestionnairesIntent.PickFilter(FacultyQuestionnairesFilter.All))
        store.onIntent(FacultyQuestionnairesIntent.Search("sci ence"))
        assertEquals(listOf("K3"), store.state.value.groups.flatMap { it.keys }.map { it.id })

        store.onIntent(FacultyQuestionnairesIntent.Search(""))
        store.onIntent(FacultyQuestionnairesIntent.ToggleSubject("S1"))
        assertTrue(!store.state.value.isOpen("S1"))
    }

    // ---- The data layer against a mock server -------------------------------------------------------------------------------

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val seen = mutableListOf<HttpRequestData>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                val path = request.url.encodedPath
                val status = request.url.parameters["status"]
                val body = when {
                    request.method.value == "POST" && path == "/v1/auth/login" -> login
                    path == "/v1/subjects" -> """{"subjects":[{"id":"S1","name":"Mathematics"}]}"""
                    path == "/v1/subjects/S1/keys" && status == "approved" -> """{"keys":[{"id":"K1","name":"Quiz 1","subject":{"id":"S1","name":"Mathematics"},"questions":2,"choices":2}]}"""
                    path == "/v1/subjects/S1/keys" -> """{"keys":[]}"""
                    path == "/v1/keys/K1/questionnaire" ->
                        """{"key":{"questions":2,"choices":2},"items":[{"body":"Q1","choices":[{"body":"a"},{"body":"b"}]},{"body":"","choices":[]}],"complete":false}"""
                    else -> "{}"
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }

    @Test
    fun theLibraryIsReadFromTheSubjectKeyAndQuestionnaireAddresses() = runTest {
        val repository = FacultyQuestionnairesServerRepository(api())

        val library = LoadFacultyQuestionnairesLibrary(repository)().let { (it as SchoolOutcome.Success).value }
        val progress = (ReadFacultyQuestionnairesProgress(repository)("K1") as SchoolOutcome.Success).value

        assertEquals(listOf("S1"), library.subjects.map { it.id })
        assertEquals(listOf("K1"), library.keys.map { it.id })
        assertEquals("Mathematics", library.keys.single().subject.name)
        assertEquals(FacultyAssessmentsProgress("K1", 1, 2, false), progress)
        val paths = seen.map { it.url.encodedPath }
        assertEquals(listOf("/v1/subjects", "/v1/subjects/S1/keys", "/v1/subjects/S1/keys", "/v1/keys/K1/questionnaire"), paths)
    }
}
