package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The link repositories against a mock server: which endpoints a copy, a status and a take-back reach. */
class FacultyStudentLinksApiMviTest {
    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"admin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val calls = mutableListOf<String>()
    private val answers = mutableMapOf<String, String>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                val key = "${request.method.value} ${request.url.encodedPath}"
                if (key != "POST /v1/auth/login") calls += key
                respond(if (key == "POST /v1/auth/login") login else answers[key] ?: "{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        return SchoolApi(session)
    }

    @Test
    fun aLiveStudentLinkIsShownWithItsPinAndCopiedWithoutMakingANewOne() = runTest {
        answers["GET /v1/students/ST1/access-link"] = """{"active":true,"expired":false,"url":"https://s/l/abc","pin":"4321","expires_at":"2999-01-01T00:00:00Z"}"""
        val repository = FacultyStudentLinkServerRepository(api(), "ST1")

        val view = repository.status()
        assertEquals(StudentLinkView(linkLine(LinkStatus(active = true, url = "u", pin = "p", expiresAt = "2999-01-01T00:00:00Z")), true, "https://s/l/abc", "4321"), view)
        assertEquals(StudentLinkCopy("https://s/l/abc", madeNew = false), repository.copy())
        assertEquals(listOf("GET /v1/students/ST1/access-link", "GET /v1/students/ST1/access-link"), calls)
    }

    @Test
    fun anExpiredStudentLinkIsReplacedWhenCopied() = runTest {
        answers["GET /v1/students/ST1/access-link"] = """{"active":true,"expired":true}"""
        answers["POST /v1/students/ST1/access-link"] = """{"url":"https://s/l/new","pin":"9999"}"""
        val repository = FacultyStudentLinkServerRepository(api(), "ST1")

        assertNull(repository.status().url, "an expired link is not offered")
        assertEquals(StudentLinkCopy("https://s/l/new", madeNew = true), repository.copy())
        assertEquals("POST /v1/students/ST1/access-link", calls.last())
    }

    @Test
    fun takingBackAStudentLinkOrASubjectLinkDeletesIt() = runTest {
        val api = api()

        FacultyStudentLinkServerRepository(api, "ST1").takeBack()
        FacultySubjectLinkServerRepository(api, "SUB1").takeBack()

        assertEquals(listOf("DELETE /v1/students/ST1/access-link", "DELETE /v1/subjects/SUB1/access-link"), calls)
    }

    @Test
    fun aSubjectLinkHasNoPinAndANewOneIsMadeOnlyWhenTheOldCannotBeCopied() = runTest {
        answers["GET /v1/subjects/SUB1/access-link"] = """{"active":true,"expired":false,"url":"https://s/sj/abc"}"""
        val repository = FacultySubjectLinkServerRepository(api(), "SUB1")

        val view = repository.status()
        assertEquals("https://s/sj/abc", view.url)
        assertNull(view.pin)
        assertEquals(StudentLinkCopy("https://s/sj/abc", madeNew = false), repository.copy())

        answers["GET /v1/subjects/SUB1/access-link"] = """{"active":true,"expired":true}"""
        answers["POST /v1/subjects/SUB1/access-link"] = """{"url":"https://s/sj/new"}"""
        assertEquals(StudentLinkCopy("https://s/sj/new", madeNew = true), repository.copy())
    }
}
