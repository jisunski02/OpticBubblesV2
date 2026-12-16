package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.Capability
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The activity log: the reducer, the store against a fake school, and the data layer. */
@OptIn(ExperimentalCoroutinesApi::class)
class SuperadminAuditMviTest {
    private fun line(id: Long) = AuditLine(id, "2026-12-09T09:23:45Z", "user", "Ana", "auth.login", "Ana signed in")

    private class FakeAudit : SuperadminAuditRepository {
        val asked = mutableListOf<Pair<Long?, String>>()
        var failure: Exception? = null
        var check = AuditCheck(true, 5)
        override suspend fun page(before: Long?, actionPrefix: String): AuditPage {
            asked += before to actionPrefix
            failure?.let { throw it }
            return if (before == null) AuditPage(listOf(AuditLine(3, "2026-12-09T09:23:45Z", "user", "Ana", "auth.login", "in")), nextBefore = 3)
            else AuditPage(listOf(AuditLine(2, "2026-12-09T09:23:45Z", "user", "Ana", "auth.login", "in")))
        }
        override suspend fun verify() = check
    }

    private fun store(fake: FakeAudit, scope: kotlinx.coroutines.CoroutineScope): SuperadminAuditStore {
        val repository: SuperadminAuditRepository = fake
        return SuperadminAuditStore(LoadAuditPage(repository), VerifyAuditRecord(repository), scope)
    }

    @Test
    fun theReducerReplacesTheFirstPageAndAppendsTheOlderOnes() {
        var state = reduceSuperadminAudit(SuperadminAuditState(), SuperadminAuditResult.PageLoaded(AuditPage(listOf(line(3)), 3), more = false))
        state = reduceSuperadminAudit(state, SuperadminAuditResult.PageLoaded(AuditPage(listOf(line(2))), more = true))
        assertEquals(listOf(3L, 2L), state.lines.map { it.id })
        assertNull(state.nextBefore)
        assertFalse(state.loading)
        state = reduceSuperadminAudit(state, SuperadminAuditResult.PageLoaded(AuditPage(listOf(line(9))), more = false))
        assertEquals(listOf(9L), state.lines.map { it.id })
        state = reduceSuperadminAudit(reduceSuperadminAudit(state, SuperadminAuditResult.Loading), SuperadminAuditResult.LoadFailed("Offline."))
        assertFalse(state.loading)
        assertEquals("Offline.", state.problem)
    }

    @Test
    fun theStoreLoadsThePageThenOlderOnesAndRestartsOnAnotherFilter() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAudit()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminAuditIntent.Start)
        store.onIntent(SuperadminAuditIntent.LoadMore)
        assertEquals(listOf(3L, 2L), store.state.value.lines.map { it.id })
        store.onIntent(SuperadminAuditIntent.PickFilter("auth."))
        store.onIntent(SuperadminAuditIntent.PickFilter("auth."))
        assertEquals(listOf<Pair<Long?, String>>(null to "", 3L to "", null to "auth."), fake.asked, "the same filter again asks for nothing")
        assertEquals(listOf(3L), store.state.value.lines.map { it.id })
    }

    @Test
    fun comingBackToTheScreenKeepsThePagesAlreadyLoadedInsteadOfStartingAgain() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAudit()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminAuditIntent.Start)
        store.onIntent(SuperadminAuditIntent.LoadMore)

        store.onIntent(SuperadminAuditIntent.Start)                          // the screen is shown again after another screen was on top of it

        assertEquals(listOf(3L, 2L), store.state.value.lines.map { it.id }, "both pages are still there")
        assertEquals(2, fake.asked.size, "and nothing was asked for again")
    }

    @Test
    fun theCheckSaysIntactOrWhatBrokeAndAFailedLoadShowsTheProblem() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeAudit()
        val store = store(fake, backgroundScope)
        store.onIntent(SuperadminAuditIntent.Verify)
        assertEquals("The record is intact: all 5 entries are as they were written.", auditCheckLine(store.state.value.check!!))
        assertEquals("The record was changed: entry 4 doesn't fit. Tell your developer.", auditCheckLine(AuditCheck(false, 5, 4)))
        fake.failure = IllegalStateException("boom")
        store.onIntent(SuperadminAuditIntent.Start)
        assertTrue(store.state.value.problem != null)
        assertFalse(store.state.value.loading)
    }

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"superadmin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val seen = mutableListOf<HttpRequestData>()
    private val replies = mutableMapOf<String, String>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                val key = "${request.method.value} ${request.url.encodedPath}"
                respond(if (key == "POST /v1/auth/login") login else replies[key] ?: "{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }


    @Test
    fun thePagesAreAskedForWithTheCursorAndTheFilter() = runTest {
        replies["GET /v1/audit"] = """{"entries":[],"next_before":null}"""
        replies["GET /v1/audit/verify"] = """{"intact":true,"entries_checked":2}"""
        val repository = SuperadminAuditServerRepository(api())
        repository.page(40, "scan.")
        repository.page(null, "")
        val pages = seen.filter { it.url.encodedPath == "/v1/audit" }
        assertEquals("40", pages[0].url.parameters["before"])
        assertEquals("scan.", pages[0].url.parameters["action"])
        assertNull(pages[1].url.parameters["before"])
        assertNull(pages[1].url.parameters["action"])
        assertTrue(repository.verify().intact)
    }
}
