package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SchoolApiTest {
    private val login = """{"access_token":"tok","refresh_token":"r","user":{"id":"U","name":"Sam","email":"s@s.test","role":"superadmin"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
    private val seen = mutableListOf<HttpRequestData>()
    private val answers = mutableMapOf<String, String>()

    private suspend fun api(): SchoolApi {
        val session = SessionManager(
            MockEngine { request ->
                seen += request
                val key = "${request.method.value} ${request.url.encodedPath}"
                val text = if (key == "POST /v1/auth/login") login else answers[key] ?: "{}"
                respond(text, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "s@s.test", "x")
        seen.clear()
        return SchoolApi(session)
    }

    private fun bodyOf(request: HttpRequestData) = (request.body as TextContent).text

    @Test
    fun eachRoleGetsItsOwnToolsAndFacultyGetsNone() {
        assertEquals(listOf(SchoolArea.People, SchoolArea.Permissions), schoolAreasFor("superadmin"))
        assertEquals(listOf(SchoolArea.People), schoolAreasFor("admin"))
        assertEquals(emptyList(), schoolAreasFor("faculty"))
        assertEquals(emptyList(), schoolAreasFor("student"))
    }

    @Test
    fun whoMayInviteWhomAndWhoMaySwitchAccountsOff() {
        assertEquals(listOf("admin", "faculty"), rolesThatCanBeInvitedBy("superadmin"))
        assertEquals(listOf("faculty"), rolesThatCanBeInvitedBy("admin"))
        assertEquals(emptyList(), rolesThatCanBeInvitedBy("faculty"))
        assertTrue(canManageAccounts("superadmin"))
        assertTrue(!canManageAccounts("admin") && !canManageAccounts("faculty"))
    }

    @Test
    fun theStatusLineSaysWhatMattersAboutAPerson() {
        fun person(status: String, last: String? = null) = SchoolUser("1", "A", "a@s.test", "faculty", status, last)
        assertEquals("Active · hasn't signed in yet", statusLine(person("active")))
        assertEquals("Active · last signed in 2026-12-01", statusLine(person("active", "2026-12-01T08:00:00Z")))
        assertEquals("Switched off", statusLine(person("disabled")))
        assertEquals("Invited", statusLine(person("invited")))
    }

    @Test
    fun listingPeopleAndInvitationsReadsTheServersAnswer() = runTest {
        answers["GET /v1/users"] = """{"users":[{"id":"U1","name":"Mia","email":"m@s.test","role":"faculty","status":"active","last_login_at":null}]}"""
        answers["GET /v1/invitations"] = """{"invitations":[{"id":"I1","email":"new@s.test","role":"faculty","status":"pending","expires_at":"2026-12-20T00:00:00Z","invited_by":"Sam"}]}"""
        val school = api()
        assertEquals("Mia", school.users().single().name)
        assertEquals("new@s.test", school.invitations().single().email)
        assertEquals("Bearer tok", seen[0].headers[HttpHeaders.Authorization])
    }

    @Test
    fun invitingAndCancellingSendTheRightRequests() = runTest {
        val school = api()
        school.invite("  new@s.test ", "faculty")
        school.cancelInvitation("I1")
        assertEquals(HttpMethod.Post to "/v1/invitations", seen[0].method to seen[0].url.encodedPath)
        assertEquals("""{"email":"new@s.test","role":"faculty"}""", bodyOf(seen[0]))
        assertEquals(HttpMethod.Delete to "/v1/invitations/I1", seen[1].method to seen[1].url.encodedPath)
    }

    @Test
    fun switchingAccountsOffAndOnAndSigningOutUseTheirOwnEndpoints() = runTest {
        val school = api()
        school.disable("U1", "  left the school ")
        school.disable("U2", "   ")
        school.enable("U1")
        school.signOutEverywhere("U1")
        assertEquals("/v1/users/U1/disable", seen[0].url.encodedPath)
        assertEquals("""{"reason":"left the school"}""", bodyOf(seen[0]))
        assertEquals("{}", bodyOf(seen[1]), "a blank reason is not sent")
        assertEquals("/v1/users/U1/enable", seen[2].url.encodedPath)
        assertEquals("/v1/users/U1/sign-out", seen[3].url.encodedPath)
    }

    @Test
    fun theCapabilityMatrixIsReadAndAChangeIsSentForOneRoleAndCapability() = runTest {
        answers["GET /v1/capabilities"] = """{"roles":{"faculty":{"manage_keys":{"allowed":true,"requires_approval":true}},"student":{"show_marked_sheets":{"allowed":false,"requires_approval":false}}}}"""
        val school = api()
        val matrix = school.capabilities()
        assertTrue(matrix.getValue("faculty").getValue("manage_keys").requiresApproval)
        assertEquals(false, matrix.getValue("student").getValue("show_marked_sheets").allowed)

        school.setCapability("faculty", "manage_keys", allowed = true, requiresApproval = true)
        school.setCapability("faculty", "manage_keys", allowed = false, requiresApproval = true)
        assertEquals(HttpMethod.Put, seen[1].method)
        assertEquals("/v1/capabilities/faculty/manage_keys", seen[1].url.encodedPath)
        assertEquals("""{"allowed":true,"requires_approval":true}""", bodyOf(seen[1]))
        assertEquals("""{"allowed":false,"requires_approval":false}""", bodyOf(seen[2]), "switched off means no approval either")
    }
}
