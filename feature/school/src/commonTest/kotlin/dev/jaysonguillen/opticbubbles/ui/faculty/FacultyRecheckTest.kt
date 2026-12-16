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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Recheck requests: the domain rules, the reducers, the stores (against fake repositories) and the data layer (against a mock server). */
@OptIn(ExperimentalCoroutinesApi::class)
class FacultyRecheckTest {

    private fun request(id: String, status: String = "open", outcome: String? = null) =
        RecheckItem(id, status, outcome, "Item 3", RecheckStudent("Ana"), "Quiz 1", SubjectRef("C1", "7-Rose"))

    @Test
    fun anAnsweredRequestSaysWhatBecameOfIt() {
        assertNull(request("a").answerLine)
        assertEquals("The score changed", request("a", "resolved", "score_changed").answerLine)
        assertEquals("The score stays", request("a", "resolved", "no_change").answerLine)
        assertEquals("Declined", request("a", "declined").answerLine)
        assertFalse(RecheckAnswer.ScoreChanged.needsNote)
        assertTrue(RecheckAnswer.NoChange.needsNote && RecheckAnswer.Decline.needsNote)
    }

    @Test
    fun theRechecksReducerStartsOnWhatIsWaitingAndKeepsTheRulesTheAdminChanged() {
        val queue = RecheckQueue(RecheckCounts(open = 1, resolved = 1), RecheckRules(7, 3), listOf(request("a"), request("b", "resolved", "no_change")))
        var state = reduceFacultyRecheck(FacultyRecheckState(), FacultyRecheckResult.Loaded(queue))
        assertEquals(listOf("a"), state.requests.map { it.id })
        state = reduceFacultyRecheck(state, FacultyRecheckResult.Filtered(null))
        assertEquals(2, state.requests.size)
        state = reduceFacultyRecheck(state, FacultyRecheckResult.RulesSaved(RecheckRules(3, 1)))
        state = reduceFacultyRecheck(state, FacultyRecheckResult.Loaded(queue))
        assertEquals(RecheckRules(3, 1), state.rules, "a reload does not undo what was just saved")
    }

    private class FakeRechecks : FacultyRecheckRepository {
        var open = true
        val answers = mutableListOf<Triple<String, RecheckAnswer, String?>>()
        var rules = RecheckRules()
        override suspend fun queue(status: RecheckStatus?) = RecheckQueue(settings = rules, requests = listOf(RecheckItem("a", if (open) "open" else "declined", null, "Item 3", RecheckStudent("Ana"), "Quiz 1", SubjectRef("C1", "7-Rose"))))
        var lastFixes: Map<Int, String> = emptyMap()
        override suspend fun answer(requestId: String, answer: RecheckAnswer, note: String?, fixes: Map<Int, String>) { answers += Triple(requestId, answer, note); lastFixes = fixes; open = false }
        override suspend fun saveRules(rules: RecheckRules): RecheckRules { this.rules = rules; return rules }
    }

    private val disputed = listOf(DisputedItem(3, "A", "C"), DisputedItem(4, "A", "D"))
    private fun withItems() = RecheckItem("a", "open", null, "", RecheckStudent("Ana"), "Quiz 1", SubjectRef("C1", "7-Rose"), items = disputed)

    @Test
    fun correctingNeedsAFixAndChoosingTheScannedLetterTakesItBack() {
        val dialog = FacultyRecheckDialog(withItems(), RecheckAnswer.ScoreChanged)
        assertFalse(dialog.canConfirm, "nothing fixed yet")
        var state = reduceFacultyRecheck(FacultyRecheckState(dialog = dialog), FacultyRecheckResult.Fixed(3, "C"))
        assertEquals(mapOf(3 to "C"), state.dialog?.fixes)
        assertTrue(state.dialog!!.canConfirm)
        state = reduceFacultyRecheck(state, FacultyRecheckResult.Fixed(3, "A"))
        assertTrue(state.dialog!!.fixes.isEmpty(), "A is what was scanned, so it is no fix")
        assertEquals(listOf("A", "B", "C", "D"), withItems().letters)
    }

    @Test
    fun theStoreSendsTheFixesAndSaysTheSheetWasCorrected() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRechecks()
        val repository: FacultyRecheckRepository = fake
        val store = FacultyRecheckStore(LoadRechecks(repository), AnswerRecheck(repository), ChangeRecheckRules(repository), backgroundScope)
        store.onIntent(FacultyRecheckIntent.Start)
        store.onIntent(FacultyRecheckIntent.Ask(withItems(), RecheckAnswer.ScoreChanged))
        store.onIntent(FacultyRecheckIntent.Fix(3, "C"))
        store.onIntent(FacultyRecheckIntent.Fix(4, "D"))

        store.onIntent(FacultyRecheckIntent.Confirm)

        assertEquals(mapOf(3 to "C", 4 to "D"), fake.lastFixes)
        assertEquals("Ana's sheet was corrected and the score changed.", store.state.value.message)
    }

    @Test
    fun theRechecksStoreAnswersAndReloadsAndSavesTheRules() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRechecks()
        val repository: FacultyRecheckRepository = fake
        val store = FacultyRecheckStore(LoadRechecks(repository), AnswerRecheck(repository), ChangeRecheckRules(repository), backgroundScope)
        store.onIntent(FacultyRecheckIntent.Start)
        store.onIntent(FacultyRecheckIntent.Ask(store.state.value.requests.single(), RecheckAnswer.Decline))

        store.onIntent(FacultyRecheckIntent.Confirm)
        assertTrue(fake.answers.isEmpty(), "declining needs a note")
        store.onIntent(FacultyRecheckIntent.ChangeNote("See me."))
        store.onIntent(FacultyRecheckIntent.Confirm)

        assertEquals(listOf(Triple<String, RecheckAnswer, String?>("a", RecheckAnswer.Decline, "See me.")), fake.answers)
        assertEquals("Ana's request was declined.", store.state.value.message)
        assertTrue(store.state.value.requests.isEmpty(), "the open filter no longer shows it")
        store.onIntent(FacultyRecheckIntent.ChangeRules(RecheckRules(2, 1)))
        assertEquals(RecheckRules(2, 1), store.state.value.rules)
    }

    // ---- The data layer against a mock server -----------------------------------------------------------------------------

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"admin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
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

    @Test
    fun recheckAnswersGoToTheRightEndpointsWithTheirNotes() = runTest {
        val session = api()
        answers["POST /v1/rechecks/R1/decline"] = """{"status":"declined"}"""
        answers["POST /v1/rechecks/R1/resolve"] = """{"status":"resolved"}"""
        answers["PUT /v1/rechecks/settings"] = """{"window_days":3,"max_open":1}"""

        FacultyRecheckServerRepository(session).answer("R1", RecheckAnswer.Decline, "See me.", emptyMap())
        FacultyRecheckServerRepository(session).answer("R1", RecheckAnswer.NoChange, "Two marks.", emptyMap())
        FacultyRecheckServerRepository(session).answer("R1", RecheckAnswer.ScoreChanged, null, mapOf(3 to "B", 4 to "_"))
        val rules = FacultyRecheckServerRepository(session).saveRules(RecheckRules(3, 1))

        assertEquals(RecheckRules(3, 1), rules)
        val bodies = seen.filter { it.method.value != "GET" }.associate { it.url.encodedPath to (it.body as TextContent).text }
        assertEquals("""{"note":"See me."}""", seen.first { it.url.encodedPath == "/v1/rechecks/R1/decline" }.body.let { (it as TextContent).text })
        assertEquals("""{"window_days":3,"max_open":1}""", bodies["/v1/rechecks/settings"])
        assertEquals("""{"outcome":"score_changed","fixes":{"3":"B","4":"_"}}""", (seen.last { it.url.encodedPath == "/v1/rechecks/R1/resolve" }.body as TextContent).text)
    }

    @Test
    fun theNewSwitchesHaveWordsForTheRolesMatrix() {
        for (code in listOf(Capabilities.REVIEW_RECHECKS, Capabilities.RECHECK_REQUESTS)) assertFalse(capabilityLabel(code).contains('_'), code)
    }
}
