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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Passing rates screen's layers: the rules, the reducer, the use cases and store against a fake repository, and the data layer against a mock server. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminPassingRatesMviTest {
    private fun term(id: String, own: Int? = null, effective: Int = 75, locked: Boolean = false) = AdminPassingRateTerm(id, "Term $id", passingMark = own, effective = own ?: effective, locked = locked)
    private fun year(id: String, label: String, startsOn: String, mark: Int, current: Boolean = false, locked: Boolean = false, vararg terms: AdminPassingRateTerm) =
        AdminPassingRateYear(id, label, current, startsOn, "", mark, locked, terms.toList())

    // ---- Rules --------------------------------------------------------------------------------------------------------

    @Test
    fun aRateIsClampedAndSteppedBetweenOneAndAHundred() {
        assertEquals(1, adminPassingRateClamp(-5))
        assertEquals(100, adminPassingRateClamp(250))
        assertEquals(75, adminPassingRateClamp(75))
        assertEquals(76, adminPassingRateStep(75, +1))
        assertEquals(74, adminPassingRateStep(75, -1))
        assertEquals(1, adminPassingRateStep(1, -1), "never below 1")
        assertEquals(100, adminPassingRateStep(100, +1), "never above 100")
    }

    @Test
    fun aYearIsLabelledCurrentEndedOrJustItsName() {
        assertEquals("2025-2026 · current", adminPassingRateYearLabel(year("Y", "2025-2026", "2025-06-01", 75, current = true)))
        assertEquals("2024-2025 · ended", adminPassingRateYearLabel(year("Y", "2024-2025", "2024-06-01", 75, locked = true)))
        assertEquals("2026-2027", adminPassingRateYearLabel(year("Y", "2026-2027", "2026-06-01", 75)))
    }

    @Test
    fun aTermFollowsItsYearUntilItHasARateOfItsOwnAndSaysWhich() {
        assertTrue(adminPassingRateFollowsYear(term("T1", own = null, effective = 70)))
        assertTrue(!adminPassingRateFollowsYear(term("T2", own = 65)))
        assertEquals("Same as the year (70%)", adminPassingRateTermLine(term("T1", effective = 70)))
        assertEquals("Its own rate: 65%", adminPassingRateTermLine(term("T2", own = 65)))
    }

    @Test
    fun yearsAreListedCurrentFirstThenNewestFirstAndTheTrendRunsOldestToNewest() {
        val old = year("A", "2023-2024", "2023-06-01", 75, locked = true)
        val middle = year("B", "2024-2025", "2024-06-01", 75, locked = true)
        val now = year("C", "2025-2026", "2025-06-01", 70, current = true)
        val next = year("D", "2026-2027", "2026-06-01", 72)

        assertEquals(listOf("C", "D", "B", "A"), adminPassingRatesInOrder(listOf(old, middle, now, next)).map { it.id })
        assertEquals(listOf("2023-2024" to 75, "2024-2025" to 75, "2025-2026" to 70, "2026-2027" to 72), adminPassingRatesTrend(listOf(next, now, old, middle)))
    }

    // ---- Reducer ------------------------------------------------------------------------------------------------------

    @Test
    fun theReducerLoadsWaitsOpensAndStepsTheTermDraftAndShowsAProblem() {
        val data = AdminPassingRatesData(75, listOf(year("Y", "2025-2026", "2025-06-01", 75, current = true)))
        var state = reduceAdminPassingRates(AdminPassingRatesState(), AdminPassingRatesResult.Working("Y"))
        assertEquals("Y", state.working)
        state = reduceAdminPassingRates(state, AdminPassingRatesResult.Loaded(data))
        assertTrue(state.working == null && !state.loading)
        state = reduceAdminPassingRates(state, AdminPassingRatesResult.DraftOpened(AdminPassingRatesTermDraft("T1", 99)))
        state = reduceAdminPassingRates(state, AdminPassingRatesResult.DraftStepped(140))
        assertEquals(100, state.termDraft?.mark, "the draft is clamped")
        state = reduceAdminPassingRates(state, AdminPassingRatesResult.DraftClosed)
        assertNull(state.termDraft)
        state = reduceAdminPassingRates(state, AdminPassingRatesResult.Failed("This year has ended."))
        assertEquals("This year has ended.", state.problem)
        assertNotNull(state.data, "what was on screen stays")
    }

    // ---- Use cases and store, against a fake school ---------------------------------------------------------------------

    private class FakeRates(var refuse: String? = null) : AdminPassingRatesRepository {
        val calls = mutableListOf<String>()
        var defaultMark = 75
        var yearMark = 75
        var termMark: Int? = null
        var loads = 0
        override suspend fun load(): AdminPassingRatesData {
            loads++
            val term = AdminPassingRateTerm("T1", "Term 1", true, termMark, termMark ?: yearMark)
            val locked = AdminPassingRateYear("Y0", "2024-2025", false, "2024-06-01", "2025-03-31", 70, true, listOf(AdminPassingRateTerm("T0", "Term 1", false, null, 70, true)))
            return AdminPassingRatesData(defaultMark, listOf(locked, AdminPassingRateYear("Y1", "2025-2026", true, "2025-06-01", "2026-03-31", yearMark, false, listOf(term))))
        }
        override suspend fun setYear(yearId: String, mark: Int) { refuse?.let { throw IllegalStateException(it) }; calls += "year $yearId=$mark"; yearMark = mark }
        override suspend fun setTerm(termId: String, mark: Int?) { refuse?.let { throw IllegalStateException(it) }; calls += "term $termId=$mark"; termMark = mark }
        override suspend fun setDefault(mark: Int) { refuse?.let { throw IllegalStateException(it) }; calls += "default=$mark"; defaultMark = mark }
    }

    private fun store(fake: AdminPassingRatesRepository, scope: kotlinx.coroutines.CoroutineScope) =
        AdminPassingRatesStore(LoadPassingRates(fake), ChangeYearPassingRate(fake), ChangeTermPassingRate(fake), ChangeDefaultPassingRate(fake), scope)

    @Test
    fun theUseCasesClampWhatTheyAreGivenBeforeSendingIt() = runTest {
        val fake = FakeRates()
        ChangeYearPassingRate(fake)("Y1", 400)
        ChangeTermPassingRate(fake)("T1", 0)
        ChangeTermPassingRate(fake)("T1", null)
        ChangeDefaultPassingRate(fake)(60)

        assertEquals(listOf("year Y1=100", "term T1=1", "term T1=null", "default=60"), fake.calls)
    }

    @Test
    fun startingLoadsAndAYearAndTheDefaultAreSentThenTheScreenReadsWhatTheSchoolNowSays() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRates()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPassingRatesIntent.Start)
        assertEquals(2, store.state.value.data?.years?.size)

        store.onIntent(AdminPassingRatesIntent.ChangeYear("Y1", 70))
        store.onIntent(AdminPassingRatesIntent.ChangeDefault(80))

        assertEquals(listOf("year Y1=70", "default=80"), fake.calls)
        assertEquals(70, store.state.value.data!!.currentYear!!.passingMark)
        assertEquals(80, store.state.value.data!!.defaultMark)
        assertNull(store.state.value.working)
    }

    @Test
    fun aTermRateIsChosenInTheDraftAndSavedThenClearedToFollowItsYearAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRates()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPassingRatesIntent.Start)

        store.onIntent(AdminPassingRatesIntent.OpenTerm("T1"))
        assertEquals(AdminPassingRatesTermDraft("T1", 75), store.state.value.termDraft, "it starts at the rate that applies now")
        store.onIntent(AdminPassingRatesIntent.StepTermDraft(65))
        store.onIntent(AdminPassingRatesIntent.SaveTermDraft)

        assertNull(store.state.value.termDraft)
        assertEquals(65, store.state.value.data!!.currentYear!!.terms.single().passingMark)

        store.onIntent(AdminPassingRatesIntent.OpenTerm("T1"))
        store.onIntent(AdminPassingRatesIntent.FollowYear("T1"))

        assertEquals(listOf("term T1=65", "term T1=null"), fake.calls)
        assertTrue(adminPassingRateFollowsYear(store.state.value.data!!.currentYear!!.terms.single()))
    }

    @Test
    fun aTermOfAnEndedYearIsNotOpened() = runTest(UnconfinedTestDispatcher()) {
        val store = store(FakeRates(), backgroundScope)
        store.onIntent(AdminPassingRatesIntent.Start)

        store.onIntent(AdminPassingRatesIntent.OpenTerm("T0"))

        assertNull(store.state.value.termDraft)
    }

    @Test
    fun aRefusedChangeShowsTheReasonAndTheScreenComesBackAsItWas() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRates(refuse = "This year has ended.")
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPassingRatesIntent.Start)

        store.onIntent(AdminPassingRatesIntent.ChangeYear("Y1", 60))

        assertNotNull(store.state.value.problem)
        assertEquals(75, store.state.value.data!!.currentYear!!.passingMark, "nothing changed")
        assertNull(store.state.value.working)
        assertEquals(2, fake.loads, "it read again after the refusal")
    }

    @Test
    fun aSecondChangeWhileOneIsOnItsWayIsIgnored() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeRates()
        val store = store(fake, backgroundScope)
        store.onIntent(AdminPassingRatesIntent.Start)
        store.onIntent(AdminPassingRatesIntent.ChangeDefault(80))
        assertEquals(1, fake.calls.size)
    }

    // ---- The data layer against a mock server -------------------------------------------------------------------------------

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

    private fun bodyOf(request: HttpRequestData) = (request.body as TextContent).text

    @Test
    fun theRatesAreReadAndEachChangeGoesToItsOwnAddress() = runTest {
        answers["GET /v1/passing-rates"] = """{"default":75,"years":[{"id":"Y1","label":"2025-2026","is_current":true,"starts_on":"2025-06-01","ends_on":"2026-03-31","passing_mark":75,"locked":false,
            "terms":[{"id":"T1","name":"Term 1","is_current":true,"passing_mark":null,"effective":75,"locked":false},{"id":"T2","name":"Term 2","is_current":false,"passing_mark":65,"effective":65,"locked":true}]}]}"""
        val repository = AdminPassingRatesServerRepository(api())

        val data = repository.load()
        repository.setYear("Y1", 70)
        repository.setTerm("T1", 65)
        repository.setTerm("T1", null)
        repository.setDefault(72)

        assertEquals(75, data.defaultMark)
        assertEquals("Y1", data.currentYear?.id)
        assertNull(data.years.single().terms[0].passingMark)
        assertEquals(65, data.years.single().terms[1].passingMark)
        assertTrue(data.years.single().terms[1].locked)
        assertEquals(
            listOf("GET /v1/passing-rates", "PUT /v1/passing-rates/years/Y1", "PUT /v1/passing-rates/terms/T1", "PUT /v1/passing-rates/terms/T1", "PUT /v1/school-settings/passing-mark"),
            seen.map { "${it.method.value} ${it.url.encodedPath}" },
        )
        assertEquals("""{"passing_mark":70}""", bodyOf(seen[1]))
        assertEquals("""{"passing_mark":65}""", bodyOf(seen[2]))
        assertEquals("""{"passing_mark":null}""", bodyOf(seen[3]))
        assertEquals("""{"passing_mark":72}""", bodyOf(seen[4]))
    }
}
