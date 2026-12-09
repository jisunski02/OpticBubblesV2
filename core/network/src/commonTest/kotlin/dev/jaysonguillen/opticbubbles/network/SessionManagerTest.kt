package dev.jaysonguillen.opticbubbles.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionManagerTest {
    private val device = DeviceInfo("android", "Test phone", "1.0")
    private val requests = mutableListOf<HttpRequestData>()

    private fun tokens(access: String, refresh: String, status: String = "active") = """
        {"access_token":"$access","refresh_token":"$refresh",
         "user":{"id":"U1","name":"Mia Teacher","email":"mia@school.test","role":"faculty"},
         "school":{"id":"S1","name":"Demo School"},
         "policy":{"version":3,"status":"$status","capabilities":{"scan":{"allowed":true},"show_marked_sheets":{"allowed":false}},"valid_until":"2026-12-16T00:00:00Z"}}
    """.trimIndent()

    private fun MockRequestHandleScope.json(status: HttpStatusCode, body: String): HttpResponseData =
        respond(ByteReadChannel(body), status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun error(status: HttpStatusCode, code: String) = """{"error":{"code":"$code","message":"No: $code"}}"""

    private fun manager(store: SessionStore = InMemorySessionStore(), handler: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): SessionManager =
        SessionManager(MockEngine { request -> requests += request; handler(request) }, store, device)

    private fun HttpRequestData.path() = url.encodedPath

    @Serializable
    private data class Pong(val pong: Boolean)

    @Test
    fun signingInKeepsTheAccountAndStoresTheRefreshTokenOnly() = runTest {
        val store = InMemorySessionStore()
        val session = manager(store) { json(HttpStatusCode.OK, tokens("access-1", "refresh-1")) }

        session.signIn(" http://localhost:8080/ ", " Demo ", " mia@school.test ", "secret")

        val state = assertIs<SessionState.SignedIn>(session.state.value)
        assertEquals("faculty", state.account.user.role)
        assertEquals("http://localhost:8080", state.serverUrl)
        assertTrue(state.account.policy.allows("scan"))
        assertFalse(state.account.policy.allows("show_marked_sheets"))
        assertFalse(state.account.policy.allows("unknown"))
        val saved = assertNotNull(store.load())
        assertEquals("refresh-1", saved.refreshToken)
        assertEquals("demo", saved.schoolSlug)
        assertEquals("http://localhost:8080/v1/auth/login", requests.single().url.toString())
    }

    @Test
    fun theLoginRequestNamesTheDeviceAndTrimsTheAddress() = runTest {
        val session = manager { json(HttpStatusCode.OK, tokens("a", "r")) }
        session.signIn("https://school.example", "Demo", "mia@school.test", "secret")
        val body = requests.single().body.toString()
        assertTrue(body.isNotEmpty())
        assertEquals("https://school.example/v1/auth/login", requests.single().url.toString())
    }

    @Test
    fun aWrongPasswordIsRefusedAndNothingIsStored() = runTest {
        val store = InMemorySessionStore()
        val session = manager(store) { json(HttpStatusCode.Unauthorized, error(HttpStatusCode.Unauthorized, "invalid_credentials")) }

        val failure = assertFailsWith<ApiException> { session.signIn("http://localhost:8080", "demo", "mia@school.test", "wrong") }

        assertEquals("invalid_credentials", failure.code)
        assertNull(store.load())
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test
    fun anAddressWithoutASchemeIsRefusedBeforeAnythingIsSent() = runTest {
        val session = manager { json(HttpStatusCode.OK, tokens("a", "r")) }
        assertFailsWith<InvalidServerAddress> { session.signIn("localhost:8080", "demo", "a@b.c", "x") }
        assertFailsWith<InvalidServerAddress> { session.signIn("http://", "demo", "a@b.c", "x") }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun noConnectionIsReportedAsSuchAndChangesNothing() = runTest {
        val session = SessionManager(MockEngine { throw RuntimeException("no route") }, InMemorySessionStore(), device)
        assertFailsWith<NetworkException> { session.signIn("http://localhost:8080", "demo", "a@b.c", "x") }
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test
    fun anExpiredAccessTokenIsRefreshedOnceAndTheRequestRepeated() = runTest {
        var current = "access-1"
        val session = manager { request ->
            when (request.path()) {
                "/v1/auth/login" -> json(HttpStatusCode.OK, tokens("access-1", "refresh-1"))
                "/v1/auth/refresh" -> { current = "access-2"; json(HttpStatusCode.OK, tokens("access-2", "refresh-2")) }
                else ->
                    if (request.headers[HttpHeaders.Authorization] == "Bearer $current") json(HttpStatusCode.OK, """{"pong":true}""")
                    else json(HttpStatusCode.Unauthorized, error(HttpStatusCode.Unauthorized, "token_expired"))
            }
        }
        session.signIn("http://localhost:8080", "demo", "a@b.c", "x")
        current = "something-newer"

        assertEquals(Pong(true), session.get("/v1/ping", Pong.serializer()))
        assertEquals(1, requests.count { it.path() == "/v1/auth/refresh" })
    }

    @Test
    fun whenTheRefreshTokenIsRefusedThePersonIsSignedOutAndTheTokenForgotten() = runTest {
        val store = InMemorySessionStore()
        val session = manager(store) { request ->
            when (request.path()) {
                "/v1/auth/login" -> json(HttpStatusCode.OK, tokens("access-1", "refresh-1"))
                "/v1/auth/refresh" -> json(HttpStatusCode.Unauthorized, error(HttpStatusCode.Unauthorized, "invalid_refresh_token"))
                else -> json(HttpStatusCode.Unauthorized, error(HttpStatusCode.Unauthorized, "token_expired"))
            }
        }
        session.signIn("http://localhost:8080", "demo", "a@b.c", "x")

        assertFailsWith<ApiException> { session.get("/v1/ping", Pong.serializer()) }

        assertEquals(SessionState.SignedOut(SignedOutReason.SessionEnded), session.state.value)
        assertNull(store.load())
    }

    @Test
    fun aDisabledAccountIsToldApartFromAnEndedSession() = runTest {
        val store = InMemorySessionStore()
        val session = manager(store) { request ->
            when (request.path()) {
                "/v1/auth/login" -> json(HttpStatusCode.OK, tokens("access-1", "refresh-1"))
                "/v1/auth/refresh" -> json(HttpStatusCode.Forbidden, error(HttpStatusCode.Forbidden, "account_disabled"))
                else -> json(HttpStatusCode.Unauthorized, error(HttpStatusCode.Unauthorized, "token_expired"))
            }
        }
        session.signIn("http://localhost:8080", "demo", "a@b.c", "x")
        assertFailsWith<ApiException> { session.get("/v1/ping", Pong.serializer()) }
        assertEquals(SessionState.SignedOut(SignedOutReason.AccountDisabled), session.state.value)
    }

    @Test
    fun openingTheAppSignsInAgainWithTheStoredToken() = runTest {
        val first = manager { json(HttpStatusCode.OK, tokens("access-1", "refresh-1")) }
        val store = InMemorySessionStore()
        manager(store) { json(HttpStatusCode.OK, tokens("access-1", "refresh-1")) }.signIn("http://localhost:8080", "demo", "a@b.c", "x")
        requests.clear()

        val reopened = manager(store) { json(HttpStatusCode.OK, tokens("access-9", "refresh-9")) }
        reopened.restore()

        assertEquals(false, assertIs<SessionState.SignedIn>(reopened.state.value).offline)
        assertEquals("refresh-9", store.load()?.refreshToken, "the rotated token replaces the old one")
        assertTrue(first.state.value is SessionState.SignedOut)
    }

    @Test
    fun openingTheAppWithoutAConnectionGoesOnOfflineWithWhatItRemembers() = runTest {
        val store = InMemorySessionStore()
        manager(store) { json(HttpStatusCode.OK, tokens("access-1", "refresh-1")) }.signIn("http://localhost:8080", "demo", "a@b.c", "x")

        val offline = SessionManager(MockEngine { throw RuntimeException("no route") }, store, device)
        offline.restore()

        val state = assertIs<SessionState.SignedIn>(offline.state.value)
        assertTrue(state.offline)
        assertEquals("Mia Teacher", state.account.user.name)
        assertNotNull(store.load(), "being offline does not forget the sign-in")
    }

    @Test
    fun openingTheAppWithNothingStoredIsSignedOut() = runTest {
        val session = manager { json(HttpStatusCode.OK, tokens("a", "r")) }
        session.restore()
        assertEquals(SessionState.SignedOut(SignedOutReason.Never), session.state.value)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun signingOutForgetsEverythingEvenWhenTheServerCannotBeReached() = runTest {
        val store = InMemorySessionStore()
        var reachable = true
        val session = SessionManager(
            MockEngine { request ->
                if (!reachable) throw RuntimeException("no route")
                json(HttpStatusCode.OK, tokens("access-1", "refresh-1")).also { requests += request }
            },
            store, device,
        )
        session.signIn("http://localhost:8080", "demo", "a@b.c", "x")
        reachable = false

        session.signOut()

        assertEquals(SessionState.SignedOut(SignedOutReason.YouSignedOut), session.state.value)
        assertNull(store.load())
    }

    @Test
    fun joiningWithAnInvitationCodeSendsItWithoutAnySignIn() = runTest {
        val session = manager { json(HttpStatusCode.OK, "{}") }
        session.acceptInvitation(" http://localhost:8080/ ", " CODE ", " New Teacher ", "a-good-password")

        val request = requests.single()
        assertEquals("http://localhost:8080/v1/invitations/accept", request.url.toString())
        assertNull(request.headers[HttpHeaders.Authorization], "nobody is signed in yet")
        assertTrue(request.body.toString().isNotEmpty())
        assertIs<SessionState.SignedOut>(session.state.value)
    }

    @Test
    fun aWrongOrUsedInvitationCodeIsRefusedWithTheServersReason() = runTest {
        val session = manager { json(HttpStatusCode.UnprocessableEntity, error(HttpStatusCode.UnprocessableEntity, "invalid_token")) }
        val failure = assertFailsWith<ApiException> { session.acceptInvitation("http://localhost:8080", "bad", "N", "a-good-password") }
        assertEquals("invalid_token", failure.code)
    }

    @Test
    fun saysItIsGoingAwayToTheServerWithTheSignInAndIgnoresAFailure() = runTest {
        val session = manager { json(HttpStatusCode.OK, tokens("access-1", "refresh-1")) }
        session.signIn("http://localhost:8080", "demo", "a@b.c", "x")
        requests.clear()
        session.goAway()

        val request = requests.single()
        assertEquals("http://localhost:8080/v1/auth/away", request.url.toString())
        assertEquals("Bearer access-1", request.headers[HttpHeaders.Authorization])

        val offline = SessionManager(MockEngine { if (it.url.encodedPath.endsWith("/login")) json(HttpStatusCode.OK, tokens("a", "r")) else throw RuntimeException("no route") }, InMemorySessionStore(), device)
        offline.signIn("http://localhost:8080", "demo", "a@b.c", "x")
        offline.goAway()                                  // no connection: nothing thrown
        assertIs<SessionState.SignedIn>(offline.state.value, "going away never signs anyone out")
    }

    @Test
    fun saysNothingWhenNobodyIsSignedIn() = runTest {
        val session = manager { json(HttpStatusCode.OK, "{}") }
        session.goAway()
        assertTrue(requests.isEmpty())
    }

    @Test
    fun theDeviceIdIsMadeOnceAndKept() = runTest {
        val secrets = mutableMapOf<String, String>()
        val storage = object : SecretStorage {
            override fun get(key: String) = secrets[key]
            override fun put(key: String, value: String) { secrets[key] = value }
            override fun remove(key: String) { secrets.remove(key) }
        }
        val store = SecureSessionStore(storage)
        val first = store.deviceId()
        assertEquals(first, SecureSessionStore(storage).deviceId())
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(first), first)
    }

    @Test
    fun aDamagedStoredSessionIsTreatedAsNoSession() = runTest {
        val secrets = mutableMapOf("session" to "{not json")
        val storage = object : SecretStorage {
            override fun get(key: String) = secrets[key]
            override fun put(key: String, value: String) { secrets[key] = value }
            override fun remove(key: String) { secrets.remove(key) }
        }
        assertNull(SecureSessionStore(storage).load())
    }
}
