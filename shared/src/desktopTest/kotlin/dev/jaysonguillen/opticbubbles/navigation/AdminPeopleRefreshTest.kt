package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.ui.LocalAppActive
import dev.jaysonguillen.opticbubbles.ui.PEOPLE_REFRESH_MILLIS
import dev.jaysonguillen.opticbubbles.ui.AdminPeopleHost
import dev.jaysonguillen.opticbubbles.ui.SchoolApi
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How often the People screen asks the server: the people again and again, the invitations once, and nothing while the app is not on screen. */
@OptIn(ExperimentalTestApi::class)
class AdminPeopleRefreshTest {
    private val asked = ConcurrentHashMap<String, AtomicInteger>()
    private fun count(path: String) = asked[path]?.get() ?: 0

    private fun session(): SessionManager {
        val login = "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"user\":{\"id\":\"U\",\"name\":\"Mia\",\"email\":\"m@s.test\",\"role\":\"admin\"},\"school\":{\"id\":\"S\",\"name\":\"School\"},\"policy\":{\"version\":1,\"status\":\"active\",\"capabilities\":{},\"valid_until\":\"2999-01-01T00:00:00Z\"}}"
        val answers = mapOf(
            "/v1/auth/login" to login,
            "/v1/users" to "{\"users\":[{\"id\":\"U2\",\"name\":\"Cara Teacher\",\"email\":\"c@s.test\",\"role\":\"faculty\",\"status\":\"active\",\"last_login_at\":null}]}",
            "/v1/invitations" to "{\"invitations\":[]}",
        )
        val session = SessionManager(
            MockEngine { request ->
                asked.getOrPut(request.url.encodedPath) { AtomicInteger() }.incrementAndGet()
                val body = answers[request.url.encodedPath]
                if (body == null) respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "m@s.test", "x") }
        return session
    }

    /** Lets about [millis] of the screen's own time pass (frames advance the clock that its delays run on). */
    private fun ComposeUiTest.letTimePass(millis: Long) {
        var passed = 0L
        while (passed < millis) {
            Snapshot.sendApplyNotifications()
            waitForIdle()
            mainClock.advanceTimeByFrame()
            Thread.sleep(5)
            passed += 16
        }
    }

    private fun ComposeUiTest.waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (System.nanoTime() < deadline) {
            letTimePass(32)
            if (condition()) return
        }
        throw AssertionError("Waited for $what; the server had been asked for the people ${count("/v1/users")} times and the invitations ${count("/v1/invitations")} times")
    }

    @Test
    fun thePeopleAreAskedForAgainAndAgainButTheInvitationsOnlyOnce() = runComposeUiTest {
        val session = session()
        setContent { OpticTheme { AdminPeopleHost(SchoolApi(session), "admin", "U", onBack = {}, refreshMillis = 150) } }

        waitUntil("the people to be asked for several times") { count("/v1/users") >= 4 }
        assertEquals(1, count("/v1/invitations"), "invitations rarely change, so they are asked for once")
        assertTrue(onAllNodesWithText("Cara Teacher").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun nothingIsAskedWhileTheAppIsNotOnScreenAndItCatchesUpAtOnceWhenItIs() = runComposeUiTest {
        val session = session()
        var active by mutableStateOf(false)
        setContent { CompositionLocalProvider(LocalAppActive provides active) { OpticTheme { AdminPeopleHost(SchoolApi(session), "admin", "U", onBack = {}, refreshMillis = 150) } } }

        waitUntil("the first load") { count("/v1/users") == 1 }
        letTimePass(1_500)                    // ten times the interval
        assertEquals(1, count("/v1/users"), "a minimized window asks for nothing more")
        assertEquals(1, count("/v1/invitations"))

        active = true
        waitUntil("it to catch up when the app is back on screen") { count("/v1/users") >= 3 }

        active = false
        letTimePass(100)
        val whenItLeft = count("/v1/users")
        letTimePass(1_500)
        assertEquals(whenItLeft, count("/v1/users"), "and it stops again when the app goes away")
    }

    @Test
    fun theDefaultIntervalIsFifteenSeconds() {
        assertEquals(15_000L, PEOPLE_REFRESH_MILLIS)
    }
}
