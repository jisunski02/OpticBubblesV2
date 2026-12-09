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
        assertEquals(listOf(SchoolArea.People, SchoolArea.Keys, SchoolArea.StudentLinks, SchoolArea.Permissions), schoolAreasFor("superadmin"))
        assertEquals(listOf(SchoolArea.People, SchoolArea.Keys, SchoolArea.StudentLinks), schoolAreasFor("admin"))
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
    fun keysWaitingAreCollectedFromEverySubjectAndLookedAtThenApprovedOrSentBack() = runTest {
        answers["GET /v1/subjects"] = """{"subjects":[{"id":"S1","name":"Math"},{"id":"S2","name":"Science"}]}"""
        answers["GET /v1/subjects/S1/keys"] = """{"keys":[{"id":"K1","name":"Quiz 1","subject":{"id":"S1","name":"Math"},"questions":20,"choices":4,"created_by":"Mia"}]}"""
        answers["GET /v1/subjects/S2/keys"] = """{"keys":[]}"""
        answers["GET /v1/keys/K1"] = """{"id":"K1","answers":"ABCDABCDABCDABCDABCD","also_accept":[]}"""
        val school = api()

        val waiting = school.keysWaitingForApproval()
        assertEquals(listOf("K1"), waiting.map { it.id })
        assertEquals("Math · 20 items, 4 choices · by Mia", keySummary(waiting.single()))
        assertTrue(seen.filter { it.url.encodedPath.endsWith("/keys") }.all { it.url.encodedQuery == "status=pending" }, "only the pending ones are asked for")
        assertEquals("ABCDABCDABCDABCDABCD", school.keyAnswers("K1").answers)
        school.approveKey("K1")
        school.sendKeyBack("K1", "  item 7 is wrong ")
        assertEquals("/v1/keys/K1/approve", seen[seen.size - 2].url.encodedPath)
        assertEquals("/v1/keys/K1/reject", seen.last().url.encodedPath)
        assertEquals("""{"reason":"item 7 is wrong"}""", bodyOf(seen.last()))
    }

    @Test
    fun answersAreShownInGroupsOfTen() {
        assertEquals(listOf("1-10: ABCDABCDAB", "11-20: CDABCDABCD", "21-23: ABC"), answerRows("ABCDABCDABCDABCDABCDABC"))
        assertEquals(emptyList(), answerRows(""))
    }

    @Test
    fun searchingStudentsIsEncodedAndAskedForAtMostFifty() = runTest {
        answers["GET /v1/students"] = """{"students":[{"id":"ST1","name":"Ana Cruz","student_no":"2026-001","archived":false}]}"""
        val school = api()
        assertEquals("Ana Cruz", school.students(" Ana & Cruz é ").single().name)
        assertEquals("limit=50&search=Ana%20%26%20Cruz%20%C3%A9", seen.last().url.encodedQuery)
        school.students("")
        assertEquals("limit=50", seen.last().url.encodedQuery)
    }

    @Test
    fun aStudentLinkIsMadeCheckedAndTakenBackThroughItsOwnEndpoints() = runTest {
        answers["GET /v1/students/ST1/access-link"] = """{"active":true,"issued_at":"2026-12-01T00:00:00Z","last_viewed_at":"2026-12-05T08:00:00Z","view_count":3,"locked":false}"""
        answers["POST /v1/students/ST1/access-link"] = """{"url":"http://localhost:8080/s/abc","pin":"123456","student":"Ana","issued_at":"2026-12-09T00:00:00Z"}"""
        val school = api()
        val status = school.linkStatus("ST1")
        assertEquals("Has a link. Opened 3 times, last on 2026-12-05.", linkStatusLine(status))
        val issued = school.issueLink("ST1")
        assertEquals("http://localhost:8080/s/abc" to "123456", issued.url to issued.pin)
        school.revokeLink("ST1")
        assertEquals(HttpMethod.Delete, seen.last().method)
        assertEquals("/v1/students/ST1/access-link", seen.last().url.encodedPath)
    }

    @Test
    fun theLinkStatusLineReadsPlainly() {
        assertEquals("No link yet.", linkStatusLine(LinkStatus()))
        assertEquals("Has a link. Not opened yet.", linkStatusLine(LinkStatus(active = true)))
        assertEquals("Has a link. Opened 1 time, last on 2026-12-05.", linkStatusLine(LinkStatus(true, viewCount = 1, lastViewedAt = "2026-12-05T08:00:00Z")))
        assertTrue(linkStatusLine(LinkStatus(active = true, locked = true)).contains("locked"))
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
