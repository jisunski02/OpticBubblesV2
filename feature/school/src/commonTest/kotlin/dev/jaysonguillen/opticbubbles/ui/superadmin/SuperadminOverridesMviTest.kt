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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Exceptions screen's layers: the rules, the reducer, the use cases and store against a fake repository, and the server calls against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class SuperadminOverridesMviTest {
    private fun entry(id: String, capability: String, type: String, name: String, allowed: Boolean = false, reason: String? = null, at: String = "2026-12-01T08:00:00Z") =
        SuperadminOverridesEntry(id, capability, SuperadminOverridesScope(type, "S-$id", name), allowed, reason, "Super", at)

    private val roseClass = SuperadminOverridesTarget(SuperadminOverridesScopeType.Class, "C1", "Math · 7-Rose")
    private val validDraft = SuperadminOverridesDraft(Capabilities.SCAN_SHEETS, SuperadminOverridesScopeType.Class, roseClass, false, " Exam week ")

    // ---- Rules --------------------------------------------------------------------------------------------------------

    @Test
    fun theFilterKeepsOnlyTheChosenKindOfScope() {
        val entries = listOf(entry("1", "scan_sheets", "subject", "Math"), entry("2", "scan_sheets", "class", "7-Rose"), entry("3", "manage_keys", "user", "Mia"))
        assertEquals(listOf("1", "2", "3"), superadminOverridesFiltered(entries, SuperadminOverridesFilter.All).map { it.id })
        assertEquals(listOf("1"), superadminOverridesFiltered(entries, SuperadminOverridesFilter.Subjects).map { it.id })
        assertEquals(listOf("2"), superadminOverridesFiltered(entries, SuperadminOverridesFilter.Classes).map { it.id })
        assertEquals(listOf("3"), superadminOverridesFiltered(entries, SuperadminOverridesFilter.People).map { it.id })
    }

    @Test
    fun theNewestChangeIsFirstAndTiesKeepASteadyOrder() {
        val ordered = superadminOverridesInOrder(listOf(
            entry("old", "scan_sheets", "class", "B", at = "2026-11-01T00:00:00Z"),
            entry("tieB", "scan_sheets", "class", "B"), entry("tieA", "manage_keys", "class", "A"), entry("new", "scan_sheets", "class", "C", at = "2026-12-05T00:00:00Z"),
        ))
        assertEquals(listOf("new", "tieA", "tieB", "old"), ordered.map { it.id })
    }

    @Test
    fun anExceptionReadsAsASentence() {
        assertEquals("Scanning sheets is off for class 7-Rose", superadminOverridesSentence(entry("1", "scan_sheets", "class", "7-Rose")))
        assertEquals("Board exams is on for subject Math", superadminOverridesSentence(entry("2", "board_exams", "subject", "Math", allowed = true)))
        assertEquals("Making answer keys is off for Mia", superadminOverridesSentence(entry("3", "manage_keys", "user", "Mia")))
        assertEquals("Scanning sheets is off for class (removed)", superadminOverridesSentence("scan_sheets", false, SuperadminOverridesScopeType.Class, null))
    }

    @Test
    fun aDraftNeedsASwitchAndATargetOfTheRightKind() {
        assertEquals("Choose what to switch.", superadminOverridesProblem(SuperadminOverridesDraft()))
        assertEquals("Choose the class this is for.", superadminOverridesProblem(SuperadminOverridesDraft(capability = Capabilities.SCAN_SHEETS)))
        assertEquals("Choose the teacher this is for.", superadminOverridesProblem(validDraft.copy(scopeType = SuperadminOverridesScopeType.User)), "a class pick does not fit a person")
        assertTrue("255" in superadminOverridesProblem(validDraft.copy(reason = "x".repeat(256)))!!)
        assertNull(superadminOverridesProblem(validDraft))
        assertNull(superadminOverridesInputOf(SuperadminOverridesDraft()))
    }

    @Test
    fun theInputKeepsATrimmedReasonOnlyForAnOffSwitch() {
        assertEquals(SuperadminOverridesInput("scan_sheets", SuperadminOverridesScopeType.Class, "C1", false, "Exam week"), superadminOverridesInputOf(validDraft))
        assertNull(superadminOverridesInputOf(validDraft.copy(allowed = true))!!.reason)
        assertNull(superadminOverridesInputOf(validDraft.copy(reason = "  "))!!.reason)
    }

    // ---- Reducer ------------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsFiltersAndOpensAndClosesTheDialog() {
        var state = reduceSuperadminOverrides(SuperadminOverridesState(), SuperadminOverridesResult.Loaded(listOf(entry("1", "scan_sheets", "subject", "Math"), entry("2", "scan_sheets", "class", "7-Rose"))))
        assertTrue(!state.loading)
        assertEquals(2, state.visible.size)
        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.FilterPicked(SuperadminOverridesFilter.Classes))
        assertEquals(listOf("2"), state.visible.map { it.id })

        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.DraftOpened(SuperadminOverridesDraft()))
        assertNotNull(state.draft)
        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.DraftRefused("Not allowed."))
        assertEquals("Not allowed.", state.draftProblem)
        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.DraftChanged(validDraft))
        assertNull(state.draftProblem, "typing clears what the server said")
        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.DraftClosed)
        assertNull(state.draft)
    }

    @Test
    fun aFailureKeepsTheListAndANoticeReplacesTheProblem() {
        var state = reduceSuperadminOverrides(SuperadminOverridesState(), SuperadminOverridesResult.Loaded(listOf(entry("1", "scan_sheets", "subject", "Math"))))
        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.Failed("No."))
        assertEquals("No.", state.problem)
        assertEquals(1, state.entries?.size)
        state = reduceSuperadminOverrides(state, SuperadminOverridesResult.Told("Done."))
        assertEquals("Done.", state.notice)
        assertNull(state.problem)
    }

    // ---- The store against a fake repository --------------------------------------------------------------------------

    private class FakeOverrides : SuperadminOverridesRepository {
        val entries = mutableListOf(SuperadminOverridesEntry("E1", "scan_sheets", SuperadminOverridesScope("subject", "SUB", "Math"), false, "Quiet", null, "2026-12-01T00:00:00Z"))
        val calls = mutableListOf<String>()
        var refuse: String? = null
        var choiceReads = 0
        override suspend fun list() = entries.toList()
        override suspend fun choices(): SuperadminOverridesChoices {
            choiceReads++
            return SuperadminOverridesChoices(emptyList(), listOf(SuperadminOverridesTarget(SuperadminOverridesScopeType.Class, "C1", "Math · 7-Rose")), emptyList())
        }
        override suspend fun set(input: SuperadminOverridesInput) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "set ${input.capability} ${input.scopeType.wire} ${input.scopeId} ${input.allowed} ${input.reason}"
            entries += SuperadminOverridesEntry("N${entries.size}", input.capability, SuperadminOverridesScope(input.scopeType.wire, input.scopeId, "Math · 7-Rose"), input.allowed, input.reason, null, "2026-12-10T00:00:00Z")
        }
        override suspend fun remove(id: String) {
            refuse?.let { throw IllegalStateException(it) }
            calls += "remove $id"; entries.removeAll { it.id == id }
        }
    }

    private fun store(fake: SuperadminOverridesRepository, scope: CoroutineScope) =
        SuperadminOverridesStore(SuperadminOverridesLoad(fake), SuperadminOverridesLoadChoices(fake), SuperadminOverridesSave(fake), SuperadminOverridesRemove(fake), scope)

    @Test
    fun startReadsTheList() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeOverrides(), backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)
        assertEquals(listOf("E1"), store.state.value.visible.map { it.id })
        assertFalse(store.state.value.loading)
    }

    @Test
    fun pickingAFilterChangesWhatIsVisible() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeOverrides(), backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)
        store.onIntent(SuperadminOverridesIntent.PickFilter(SuperadminOverridesFilter.People))
        assertTrue(store.state.value.visible.isEmpty())
        store.onIntent(SuperadminOverridesIntent.PickFilter(SuperadminOverridesFilter.Subjects))
        assertEquals(1, store.state.value.visible.size)
    }

    @Test
    fun addingOpensTheDialogReadsTheChoicesOnceSavesAndReloads() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeOverrides()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)

        store.onIntent(SuperadminOverridesIntent.OpenAdd)
        assertNotNull(store.state.value.draft)
        assertEquals(1, store.state.value.choices?.classes?.size)
        store.onIntent(SuperadminOverridesIntent.ChangeDraft(validDraft))
        store.onIntent(SuperadminOverridesIntent.SaveDraft)

        assertEquals(listOf("set scan_sheets class C1 false Exam week"), fake.calls)
        assertNull(store.state.value.draft)
        assertEquals(2, store.state.value.entries?.size, "the list is read again")
        assertEquals("N1", store.state.value.visible.first().id, "newest first")
        assertTrue("Scanning sheets is off for class Math · 7-Rose" in store.state.value.notice!!)

        store.onIntent(SuperadminOverridesIntent.OpenAdd)
        assertEquals(1, fake.choiceReads, "the lists are kept for the next time")
    }

    @Test
    fun aDraftWithAProblemIsNeverSentAndKeepsTheDialog() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeOverrides()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)
        store.onIntent(SuperadminOverridesIntent.OpenAdd)

        store.onIntent(SuperadminOverridesIntent.SaveDraft)

        assertTrue(fake.calls.isEmpty())
        assertEquals("Choose what to switch.", store.state.value.draftProblem)
        assertNotNull(store.state.value.draft)
    }

    @Test
    fun aRefusedChangeKeepsTheDialogAndShowsAProblem() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeOverrides()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)
        store.onIntent(SuperadminOverridesIntent.OpenAdd)
        store.onIntent(SuperadminOverridesIntent.ChangeDraft(validDraft))
        fake.refuse = "Only the superadmin can do that."

        store.onIntent(SuperadminOverridesIntent.SaveDraft)

        assertNotNull(store.state.value.draft, "the dialog stays so nothing typed is lost")
        assertNotNull(store.state.value.draftProblem, "the refusal is shown (the wording of a plain failure is the app's own)")
        assertFalse(store.state.value.working)
        assertEquals(1, store.state.value.entries?.size)
    }

    @Test
    fun removingSendsTheDeleteAndReloads() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeOverrides()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)

        store.onIntent(SuperadminOverridesIntent.Remove("E1"))

        assertEquals(listOf("remove E1"), fake.calls)
        assertTrue(store.state.value.entries!!.isEmpty())
        assertNotNull(store.state.value.notice)
    }

    @Test
    fun aRefusedRemoveShowsAProblemAndTheListComesBackAsItWas() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeOverrides()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminOverridesIntent.Start)
        fake.refuse = "No."

        store.onIntent(SuperadminOverridesIntent.Remove("E1"))

        assertNotNull(store.state.value.problem)
        assertEquals(1, store.state.value.entries?.size)
        assertFalse(store.state.value.working)
    }

    // ---- The data layer against a mock server -------------------------------------------------------------------------

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Sue","email":"s@s.test","role":"superadmin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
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
        session.signIn("http://localhost:8080", "demo", "s@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }

    private fun bodyOf(request: HttpRequestData) = (request.body as TextContent).text

    @Test
    fun theListIsReadAndEachChangeGoesToItsOwnAddress() = runTest {
        answers["GET /v1/capability-overrides"] = """{"overrides":[{"id":"O1","capability":"scan_sheets","scope":{"type":"class","id":"C1","name":"Math · 7-Rose"},"allowed":false,"reason":"Exam week","updated_by":"Sue","updated_at":"2026-12-01T08:00:00Z"},
            {"id":"O2","capability":"board_exams","scope":{"type":"user","id":"U9","name":"Mia"},"allowed":true,"reason":null,"updated_by":null,"updated_at":"2026-12-02T08:00:00Z"}]}"""
        val repository = SuperadminOverridesServerRepository(api())

        val entries = repository.list()
        repository.set(SuperadminOverridesInput("scan_sheets", SuperadminOverridesScopeType.Class, "C1", false, "Exam week"))
        repository.set(SuperadminOverridesInput("board_exams", SuperadminOverridesScopeType.User, "U9", true, null))
        repository.remove("O1")

        assertEquals(listOf("O1", "O2"), entries.map { it.id })
        assertEquals(SuperadminOverridesScopeType.Class, entries[0].scopeType)
        assertEquals("Math · 7-Rose", entries[0].scope.name)
        assertEquals("Exam week", entries[0].reason)
        assertNull(entries[1].reason)
        assertTrue(entries[1].allowed)
        assertEquals(
            listOf("GET /v1/capability-overrides", "PUT /v1/capability-overrides", "PUT /v1/capability-overrides", "DELETE /v1/capability-overrides/O1"),
            seen.map { "${it.method.value} ${it.url.encodedPath}" },
        )
        assertEquals("""{"capability":"scan_sheets","scope_type":"class","scope_id":"C1","allowed":false,"reason":"Exam week"}""", bodyOf(seen[1]))
        assertEquals("""{"capability":"board_exams","scope_type":"user","scope_id":"U9","allowed":true}""", bodyOf(seen[2]))
    }

    @Test
    fun theChoicesAreTheSubjectsTheCurrentYearsClassesAndTheActiveTeachers() = runTest {
        answers["GET /v1/subjects"] = """{"subjects":[{"id":"SUB2","name":"Science"},{"id":"SUB1","name":"Math"}]}"""
        answers["GET /v1/school-years"] = """{"school_years":[{"id":"Y1","label":"2026-2027","is_current":true}]}"""
        answers["GET /v1/classes"] = """{"classes":[{"id":"C1","name":"7-Rose","subject":{"id":"SUB1","name":"Math"},"school_year":{"id":"Y1","label":"2026-2027"}}]}"""
        answers["GET /v1/users"] = """{"users":[{"id":"T1","name":"Mia","email":"m@s.test","role":"faculty","status":"active"},{"id":"T2","name":"Old","email":"o@s.test","role":"faculty","status":"disabled"},{"id":"A1","name":"Ann","email":"a@s.test","role":"admin","status":"active"}]}"""

        val choices = SuperadminOverridesServerRepository(api()).choices()

        assertEquals(listOf("Math", "Science"), choices.subjects.map { it.name })
        assertEquals(listOf("Math · 7-Rose"), choices.classes.map { it.name })
        assertEquals(listOf("Mia"), choices.people.map { it.name })
        assertEquals(SuperadminOverridesScopeType.Class, choices.of(SuperadminOverridesScopeType.Class).single().type)
    }
}
