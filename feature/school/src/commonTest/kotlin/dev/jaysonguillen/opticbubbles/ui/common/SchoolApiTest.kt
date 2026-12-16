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
        assertEquals(
            listOf(SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules, SchoolArea.Overrides, SchoolArea.Keys, SchoolArea.OnlineAssessment, SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks, SchoolArea.Calendar, SchoolArea.Permissions, SchoolArea.Audit),
            schoolAreasFor("superadmin"),
        )
        assertEquals(
            listOf(SchoolArea.People, SchoolArea.Departments, SchoolArea.Teaching, SchoolArea.Corrections, SchoolArea.FacultyFeatures, SchoolArea.PassingRates, SchoolArea.BoardRules, SchoolArea.Keys, SchoolArea.OnlineAssessment, SchoolArea.Releases, SchoolArea.StudentLinks, SchoolArea.Rechecks),
            schoolAreasFor("admin"),
        )
        assertEquals(emptyList(), schoolAreasFor("student"))
    }

    @Test
    fun facultyGetStudentLinksAndReleasingOnlyWhenTheirSchoolAllowsIt() {
        assertEquals(listOf(SchoolArea.ClassResults, SchoolArea.Keys, SchoolArea.AnswerSheets, SchoolArea.StudentLinks), schoolAreasFor("faculty") { false })
        assertEquals(listOf(SchoolArea.ClassResults, SchoolArea.Keys, SchoolArea.AnswerSheets, SchoolArea.StudentLinks), schoolAreasFor("faculty") { it == Capabilities.MANAGE_KEYS }, "the Answer keys tool is the teacher's own: nobody approves keys, and every teacher has the tool")
        assertEquals(listOf(SchoolArea.ClassResults, SchoolArea.Keys, SchoolArea.AnswerSheets, SchoolArea.StudentLinks, SchoolArea.Releases), schoolAreasFor("faculty") { it == Capabilities.RELEASE_RESULTS })
        assertEquals(listOf(SchoolArea.ClassResults, SchoolArea.Keys, SchoolArea.AnswerSheets, SchoolArea.StudentLinks, SchoolArea.Rechecks), schoolAreasFor("faculty") { it == Capabilities.REVIEW_RECHECKS })
        assertTrue(SchoolArea.Calendar !in schoolAreasFor("admin"), "setting up the calendar is the superadmin's")
        assertTrue(SchoolArea.Audit !in schoolAreasFor("admin") && SchoolArea.Permissions !in schoolAreasFor("admin"))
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
    fun theStatusLineSaysWhetherTheyAreUsingTheAppRightNowAndWhenTheyWereLastSeen() {
        fun person(status: String = "active", online: Boolean = false, signedIn: Boolean = false, active: String? = null, login: String? = null) =
            SchoolUser("1", "A", "a@s.test", "faculty", status, login, signedIn, online, active)
        val manila = 8 * 3_600_000L

        assertEquals("Online now", statusLine(person(online = true, signedIn = true, active = "2026-12-01T08:00:00Z"), manila))
        // The server says 08:00 UTC; on a clock eight hours ahead that is 4 PM, with AM or PM and the device's own time.
        assertEquals("Offline · last seen Dec 1, 2026 4:00 PM", statusLine(person(signedIn = true, active = "2026-12-01T08:00:00Z"), manila), "a session left open doesn't make anyone look online")
        assertEquals("Offline · last seen Dec 1, 2026 1:05 AM", statusLine(person(active = "2026-12-01T01:05:00Z"), 0))
        assertEquals("Offline · last seen Dec 1, 2026 12:00 PM", statusLine(person(active = "2026-12-01T12:00:00Z"), 0), "noon is 12 PM")
        assertEquals("Offline · last seen Dec 1, 2026 12:00 AM", statusLine(person(login = "2026-12-01T00:00:00Z"), 0), "falls back to the last login, and midnight is 12 AM")
        assertEquals("Hasn't signed in yet", statusLine(person()))
        assertEquals("Switched off", statusLine(person(status = "disabled", online = true)), "a switched-off account is never online")
        assertEquals("Invited", statusLine(person(status = "invited")))
        assertEquals("Offline · last seen 2026-12-01", statusLine(person(active = "2026-12-01 not a time"), 0), "an unreadable time falls back to the date")
    }

    @Test
    fun presenceFieldsAreReadFromTheServersList() = runTest {
        answers["GET /v1/users"] = """{"users":[{"id":"U1","name":"Mia","email":"m@s.test","role":"faculty","status":"active","last_login_at":"2026-12-01T00:00:00Z","signed_in":true,"online":true,"last_active_at":"2026-12-09T09:00:00Z"},{"id":"U2","name":"Ben","email":"b@s.test","role":"faculty","status":"active","last_login_at":null,"signed_in":false,"online":false,"last_active_at":null}]}"""
        val (mia, ben) = api().users()
        assertEquals(Triple(true, true, "2026-12-09T09:00:00Z"), Triple(mia.signedIn, mia.online, mia.lastActiveAt))
        assertEquals(Triple(false, false, null), Triple(ben.signedIn, ben.online, ben.lastActiveAt))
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
    fun changedItemsAreReadAsOneLineEachWithUnsetAndTwoAnswerItemsNamed() {
        val items = listOf(ChangedItem(3, "B", "C"), ChangedItem(7, "A", "A/D"), ChangedItem(9, "_", "B"))
        assertEquals(listOf("Item 3: B to C", "Item 7: A to A or D", "Item 9: not set to B"), itemLines(items))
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
        assertEquals(true to 3, status.active to status.viewCount)
        val issued = school.issueLink("ST1")
        assertEquals("http://localhost:8080/s/abc" to "123456", issued.url to issued.pin)
        school.revokeLink("ST1")
        assertEquals(HttpMethod.Delete, seen.last().method)
        assertEquals("/v1/students/ST1/access-link", seen.last().url.encodedPath)
    }

    @Test
    fun aStudentLinkForASubjectAsksForThatSubjectOnEveryCall() = runTest {
        answers["GET /v1/students/ST1/access-link"] = """{"active":false}"""
        answers["POST /v1/students/ST1/access-link"] = """{"url":"http://localhost:8080/s/abc","pin":"123456"}"""
        val school = api()
        school.linkStatus("ST1", "SUB1")
        assertEquals("subject_id=SUB1", seen.last().url.encodedQuery)
        school.issueLink("ST1", "SUB1")
        assertEquals(true, seen.last().body.toString().isNotEmpty())
        school.revokeLink("ST1", "SUB1")
        assertEquals("subject_id=SUB1", seen.last().url.encodedQuery)
        school.linkStatus("ST1")
        assertEquals(null, seen.last().url.encodedQuery.ifEmpty { null })
    }

    private val goodLink = """{"active":true,"issued_at":"2026-12-01T00:00:00Z","view_count":0,"locked":false,"expires_at":"2027-01-10T00:00:00Z","expired":false,"url":"http://localhost:8080/s/good","pin":"111111"}"""

    @Test
    fun copyLinkGivesTheSameLinkAgainWhileItHasNotExpiredAndMakesNoNewOne() = runTest {
        answers["GET /v1/students/ST1/access-link"] = goodLink
        val school = api()

        val copied = school.linkToCopy("ST1")

        assertEquals(CopyableLink("http://localhost:8080/s/good", "111111", madeNew = false), copied)
        assertTrue(seen.none { it.method == HttpMethod.Post }, "nothing was made: ${seen.map { it.method.value + " " + it.url.encodedPath }}")
    }

    @Test
    fun copyLinkChecksWithTheServerAtThatMomentAndMakesANewLinkOnlyWhenItHasExpired() = runTest {
        answers["GET /v1/students/ST1/access-link"] = """{"active":true,"view_count":2,"locked":false,"expires_at":"2026-12-09T00:00:00Z","expired":true}"""
        answers["POST /v1/students/ST1/access-link"] = """{"url":"http://localhost:8080/s/fresh","pin":"222222","student":"Ana","issued_at":"2026-12-10T00:00:00Z","expires_at":"2027-01-09T00:00:00Z"}"""
        val school = api()

        val copied = school.linkToCopy("ST1")

        assertEquals(CopyableLink("http://localhost:8080/s/fresh", "222222", madeNew = true), copied)
        assertEquals(listOf("GET", "POST"), seen.map { it.method.value }, "it looked first, and only then made one")
    }

    @Test
    fun copyLinkMakesOneWhenThereIsNoLinkOrItWasMadeBeforeLinksCouldBeCopied() = runTest {
        answers["POST /v1/students/ST1/access-link"] = """{"url":"http://localhost:8080/s/fresh","pin":"333333","student":"Ana","issued_at":"2026-12-10T00:00:00Z"}"""
        for (status in listOf("""{"active":false}""", """{"active":true,"view_count":0,"locked":false,"expired":false}""")) {
            seen.clear()
            answers["GET /v1/students/ST1/access-link"] = status
            assertEquals(true, api().linkToCopy("ST1").madeNew, status)
        }
    }

    @Test
    fun aLinkCanBeCopiedOnlyWhileItIsLiveAndNotExpiredAndTheServerSentIt() {
        assertTrue(LinkStatus(active = true, url = "u", pin = "p").canCopy)
        assertTrue(!LinkStatus(active = true, expired = true, url = "u", pin = "p").canCopy)
        assertTrue(!LinkStatus(active = true).canCopy, "made before links could be copied")
        assertTrue(!LinkStatus(active = false, url = "u", pin = "p").canCopy)
    }

    @Test
    fun theLinkLineIsOneShortSentenceAboutWhetherTheLinkIsGood() {
        assertEquals("No link yet.", linkLine(LinkStatus()))
        assertEquals("Expired.", linkLine(LinkStatus(active = true, expired = true)))
        assertEquals("Make a new link to copy it.", linkLine(LinkStatus(active = true)), "made before links could be copied")
        assertTrue(linkLine(LinkStatus(active = true, url = "u", pin = "p", expiresAt = "2027-01-10T00:00:00Z")).startsWith("Valid until Jan "))
        assertEquals("Valid.", linkLine(LinkStatus(active = true, url = "u", pin = "p")))
    }

    @Test
    fun theCalendarIsReadAndEveryChangeGoesToItsOwnEndpoint() = runTest {
        answers["GET /v1/school-years"] = """{"school_years":[{"id":"Y1","label":"2026-2027","starts_on":"2026-06-01","ends_on":"2027-03-31","is_current":true,"terms":[{"id":"T1","name":"1st Semester","position":1,"is_current":true}]}]}"""
        val school = api()
        assertEquals("Y1", school.currentYear()?.id)
        assertEquals("T1", school.schoolYears().single().terms.single().id)
        school.createYear(" 2027-2028 ", "2027-06-01", "2028-03-31")
        school.makeYearCurrent("Y2")
        school.createTerm("Y1", "2nd Semester", 2, "2026-11-01", "2027-03-31")
        school.makeTermCurrent("T2")
        val posts = seen.drop(2).map { it.url.encodedPath }
        assertEquals(listOf("/v1/school-years", "/v1/school-years/Y2/current", "/v1/school-years/Y1/terms", "/v1/terms/T2/current"), posts)
        assertEquals("""{"label":"2027-2028","starts_on":"2027-06-01","ends_on":"2028-03-31"}""", bodyOf(seen[2]))
        assertEquals("""{"name":"2nd Semester","position":2,"starts_on":"2026-11-01","ends_on":"2027-03-31"}""", bodyOf(seen[4]))
    }

    @Test
    fun classesComeWithTheirTeachersAndTeachersAreAssignedAndRemoved() = runTest {
        answers["GET /v1/classes"] = """{"classes":[{"id":"C1","name":"7-Rose","archived":false,"subject":{"id":"S1","name":"Math"},"school_year":{"id":"Y1","label":"2026"},"faculty":[{"id":"U1","name":"Mia"}]},{"id":"C2","name":"7-Old","archived":true,"subject":{"id":"S1","name":"Math"},"school_year":{"id":"Y1"}}]}"""
        val school = api()
        val classes = school.classes("Y1")
        assertEquals(listOf("C1"), classes.map { it.id }, "archived classes are left out")
        assertEquals("year=Y1", "year=" + seen.last().url.encodedQuery.removePrefix("school_year="))
        assertEquals("Taught by Mia", teachersLine(classes.single()))
        assertEquals("No teacher yet", teachersLine(classes.single().copy(faculty = emptyList())))
        school.assignTeacher("C1", "U2")
        school.removeTeacher("C1", "U1")
        assertEquals(HttpMethod.Put to "/v1/classes/C1/faculty/U2", seen[1].method to seen[1].url.encodedPath)
        assertEquals(HttpMethod.Delete to "/v1/classes/C1/faculty/U1", seen[2].method to seen[2].url.encodedPath)
    }

    @Test
    fun subjectsClassesAndStudentsAreCreatedWithTheRightBodies() = runTest {
        val school = api()
        school.createSubject("  Science ")
        school.createClass("S1", " 7-Rose ", "Y1")
        school.addStudent("C1", " Ana Cruz ", " 2026-001 ")
        school.addStudent("C1", "Ben Reyes", "  ")
        assertEquals("""{"name":"Science"}""", bodyOf(seen[0]))
        assertEquals("/v1/subjects/S1/classes", seen[1].url.encodedPath)
        assertEquals("""{"name":"7-Rose","school_year_id":"Y1"}""", bodyOf(seen[1]))
        assertEquals("""{"name":"Ana Cruz","student_no":"2026-001"}""", bodyOf(seen[2]))
        assertEquals("""{"name":"Ben Reyes"}""", bodyOf(seen[3]), "a blank number is not sent")
    }

    @Test
    fun theReadyKeysAndTheClassesAnExamIsReleasedToAreRead() = runTest {
        answers["GET /v1/subjects/S1/keys"] = """{"keys":[{"id":"K1","name":"Quiz 1","subject":{"id":"S1"},"questions":20,"choices":4}]}"""
        answers["GET /v1/keys/K1/releases"] = """{"releases":[{"class":{"id":"C1","name":"7-Rose"},"released_at":"2026-12-01T00:00:00Z"}]}"""
        val school = api()
        assertEquals(listOf("approved", "locked"), school.readyKeys("S1").let { seen.map { it.url.encodedQuery.removePrefix("status=") } })
        assertEquals(setOf("C1"), school.releasedClasses("K1"))
    }

    @Test
    fun waitingCorrectionsAreReadWithTheirItemsAndDecided() = runTest {
        answers["GET /v1/corrections"] = """{"corrections":[{"id":"X1","scan_id":"SC1","student":"Ana Cruz","key":"Quiz 1","class":"7-Rose","requested_by":"Mia","reason_code":"faint_pencil","reason_note":"light","score_before":19,"score_after":20,"total":20,"items":[{"item":3,"from":"_","to":"C"},{"item":5,"from":"*","to":"A"}]}]}"""
        val school = api()
        val correction = school.waitingCorrections().single()
        assertEquals("7-Rose", correction.className)
        assertEquals("item 3: blank to C, item 5: two marked to A", describeChanges(correction.items))
        assertEquals("Faint pencil", reasonLabel(correction.reasonCode))
        school.approveCorrection("X1")
        school.turnDownCorrection("X1", "  not clear ")
        assertEquals("/v1/corrections/X1/approve", seen[1].url.encodedPath)
        assertEquals("""{"reason":"not clear"}""", bodyOf(seen[2]))
    }

    @Test
    fun theAuditLogIsPagedFilteredAndItsChainChecked() = runTest {
        answers["GET /v1/audit"] = """{"entries":[{"id":9,"at":"2026-12-01T08:00:00Z","actor_type":"user","actor":"sam@s.test","action":"key.approved","summary":"Approved a key","entity_ref":"K1"}],"next_before":9}"""
        answers["GET /v1/audit/verify"] = """{"intact":false,"entries_checked":40,"first_broken_entry_id":12,"problem":"the entry was changed after it was written"}"""
        val school = api()
        val page = school.audit(null, "key.")
        assertEquals(9L, page.nextBefore)
        assertEquals("limit=30&action=key.", seen.last().url.encodedQuery)
        school.audit(9, null)
        assertEquals("limit=30&before=9", seen.last().url.encodedQuery)
        assertEquals("The record was changed: entry 12 the entry was changed after it was written. Tell your developer.", auditCheckLine(school.verifyAudit()))
        assertEquals("The record is intact: all 143 entries are as they were written.", auditCheckLine(AuditCheck(true, 143)))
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
