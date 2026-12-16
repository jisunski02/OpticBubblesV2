package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ScanSource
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
import kotlin.test.assertTrue

class FacultyStudentResultsTest {
    private val math = SubjectRef("SUB1", "Mathematics")
    private fun schoolClass(id: String, name: String, subject: SubjectRef = math) = ClassEntry(id, name, subject, YearRef("Y1", "2026-2027"))
    private fun student(id: String, name: String) = StudentEntry(id, name, "No-$id")
    private fun scan(id: String, keyId: String, studentId: String?, score: Int, total: Int = 20) =
        ClassScanLine(id, ScanKeyRef(keyId, "Exam $keyId"), studentId?.let { ScanStudentRef(it, "name") }, score, total, passed = score * 100 >= 75 * total)

    private val roster = listOf(student("ST2", "Ben Reyes"), student("ST1", "Ana Cruz"), student("ST3", "Cy Dela Cruz"))

    @Test
    fun studentsAreListedByNameWithTheirScoreOnEachExamAndNewerSheetsWin() {
        // Newest first: Ana was scanned twice for exam K1, and the newer sheet (18) is the one that counts.
        val results = buildClassResults(
            schoolClass("C1", "7-Rose"), roster,
            listOf(scan("S4", "K1", "ST1", 18), scan("S3", "K2", "ST1", 10), scan("S2", "K1", "ST2", 12), scan("S1", "K1", "ST1", 5)),
        )

        assertEquals(listOf("Ana Cruz", "Ben Reyes", "Cy Dela Cruz"), results.students.map { it.student.name })
        assertEquals(listOf("Exam K1", "Exam K2"), results.exams, "exams in the order they were first scanned")
        assertEquals(listOf(18, 10), results.students[0].results.map { it.score })
        assertEquals(listOf(12), results.students[1].results.map { it.score })
        assertEquals(emptyList(), results.students[2].results)
    }

    @Test
    fun aClassWithNoSheetsHasNoScoresYet() {
        val status = buildClassResults(schoolClass("C1", "7-Rose"), roster, emptyList()).status()

        assertEquals(ScoreStatus.NoScores, status.status)
        assertEquals("Pending", status.label)
    }

    @Test
    fun aClassIsCompleteWhenEveryStudentHasAScoreForEveryExamAndNoSheetWaitsForAName() {
        val scans = listOf("ST1", "ST2", "ST3").mapIndexed { index, id -> scan("S$index", "K1", id, 15 + index) }

        val status = buildClassResults(schoolClass("C1", "7-Rose"), roster, scans).status()

        assertEquals(ScoreStatus.Complete, status.status)
        assertEquals("All 3 students scored on 1 exam.", status.detail)
    }

    @Test
    fun aClassIsIncompleteWhileScoresAreMissingOrSheetsAreUnnamed() {
        val missing = buildClassResults(schoolClass("C1", "7-Rose"), roster, listOf(scan("S1", "K1", "ST1", 15), scan("S2", "K1", "ST2", 12))).status()
        assertEquals(ScoreStatus.Incomplete, missing.status)
        assertEquals("1 score still to come.", missing.detail)

        val unnamed = buildClassResults(
            schoolClass("C1", "7-Rose"), roster,
            listOf("ST1", "ST2", "ST3").mapIndexed { index, id -> scan("S$index", "K1", id, 15) } + scan("SX", "K1", null, 9) + scan("SY", "K1", null, 8),
        ).status()
        assertEquals(ScoreStatus.Incomplete, unnamed.status)
        assertEquals("2 sheets not named yet.", unnamed.detail)
    }

    @Test
    fun anotherExamScannedForOnlySomeStudentsMakesTheClassIncomplete() {
        val everyoneOnK1 = listOf("ST1", "ST2", "ST3").mapIndexed { index, id -> scan("A$index", "K1", id, 15) }
        val onlyAnaOnK2 = listOf(scan("B1", "K2", "ST1", 14))

        val status = buildClassResults(schoolClass("C1", "7-Rose"), roster, onlyAnaOnK2 + everyoneOnK1).status()

        assertEquals(ScoreStatus.Incomplete, status.status)
        assertEquals("2 scores still to come.", status.detail)
    }

    @Test
    fun aSubjectIsCompleteOnlyWhenEveryClassIsAndHasNoScoresOnlyWhenNoClassHasAny() {
        val done = buildClassResults(schoolClass("C1", "7-Rose"), roster, listOf("ST1", "ST2", "ST3").mapIndexed { index, id -> scan("S$index", "K1", id, 15) })
        val partly = buildClassResults(schoolClass("C2", "7-Lily"), roster, listOf(scan("T1", "K1", "ST1", 15)))
        val untouched = buildClassResults(schoolClass("C3", "7-Daisy"), roster, emptyList())

        assertEquals(ScoreStatus.Complete, SubjectResults(math, listOf(done)).status().status)
        assertEquals(ScoreStatus.NoScores, SubjectResults(math, listOf(untouched)).status().status)
        assertEquals(ScoreStatus.NoScores, SubjectResults(math, emptyList()).status().status)

        val mixed = SubjectResults(math, listOf(done, partly, untouched)).status()
        assertEquals(ScoreStatus.Incomplete, mixed.status)
        assertEquals("Incomplete", mixed.label)
        assertEquals("Not ready for checking: 2 scores still to come, 1 class with no scores.", mixed.detail)

        assertEquals(ScoreStatus.Incomplete, SubjectResults(math, listOf(done, untouched)).status().status, "one class with nothing scanned keeps the subject from being complete")
    }

    @Test
    fun anExamResultCarriesHowTheSchoolSaysItWasChecked() {
        val online = scan("S1", "K1", "ST1", 15).copy(source = "online")
        val noWord = scan("S2", "K2", "ST1", 15)
        val row = buildClassResults(schoolClass("C1", "7-Rose"), roster, listOf(online, noWord)).students.single { it.student.id == "ST1" }
        assertEquals(mapOf("K1" to ScanSource.Online, "K2" to ScanSource.Camera), row.results.associate { it.keyId to it.source }, "an older server that sends nothing reads as camera")
    }

    @Test
    fun anExamResultKnowsItsPercent() {
        assertEquals(90, ExamResult("Quiz 1", 18, 20, true).percent)
        assertEquals(0, ExamResult("Quiz 1", 0, 0, false).percent, "no items is 0%, not a crash")
    }

    @Test
    fun theScreenGroupsEverySubjectWithItsClassesRostersAndScoresFromTheServer() = runTest {
        val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
        val classesJson = """{"classes":[
            {"id":"C1","name":"7-Rose","subject":{"id":"SUB1","name":"Mathematics"},"school_year":{"id":"Y1","label":"2026-2027"},"archived":false},
            {"id":"C2","name":"7-Lily","subject":{"id":"SUB2","name":"Science"},"school_year":{"id":"Y1","label":"2026-2027"},"archived":false}]}"""
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath
                val offset = request.url.parameters["offset"]
                val body = when {
                    path == "/v1/auth/login" -> login
                    path == "/v1/school-years" -> """{"school_years":[{"id":"Y1","label":"2026-2027","is_current":true}]}"""
                    path == "/v1/classes" -> classesJson
                    path == "/v1/classes/C1/students" -> """{"students":[{"id":"ST1","name":"Ana Cruz","enrollment":"enrolled"},{"id":"ST2","name":"Ben Reyes","enrollment":"enrolled"},{"id":"ST9","name":"Dropped Dan","enrollment":"dropped"}]}"""
                    path == "/v1/classes/C2/students" -> """{"students":[{"id":"ST1","name":"Ana Cruz","enrollment":"enrolled"}]}"""
                    path == "/v1/classes/C1/scans" && offset == "0" ->
                        """{"scans":[{"id":"S1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"},"score":18,"total":20,"passed":true,"scanned_at":"2026-10-09T09:00:00Z","uploaded_at":"2026-10-09T09:12:00Z"}]}"""
                    path.endsWith("/scans") -> """{"scans":[]}"""
                    path == "/v1/keys/K1/releases" -> """{"releases":[{"class":{"id":"C1","name":"7-Rose"}}]}"""
                    else -> "{}"
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")

        val subjects = SchoolApi(session).resultsBySubject()

        assertEquals(listOf("Mathematics", "Science"), subjects.map { it.subject.name })
        val mathClass = subjects[0].classes.single()
        assertEquals(listOf("Ana Cruz", "Ben Reyes"), mathClass.students.map { it.student.name }, "a dropped student is not on the list")
        assertEquals(listOf(18), mathClass.students[0].results.map { it.score })
        assertEquals("2026-10-09T09:00:00Z", mathClass.students[0].results.single().takenAt, "when the exam was taken")
        assertEquals("2026-10-09T09:12:00Z", mathClass.students[0].results.single().recordedAt, "when the result was recorded")
        assertEquals(true, mathClass.students[0].results.single().released, "Quiz 1 is released to 7-Rose")
        assertEquals(ScoreStatus.Incomplete, subjects[0].status().status, "Ben has no score for Quiz 1 yet")
        assertEquals(ScoreStatus.NoScores, subjects[1].status().status)
    }

    @Test
    fun eachStatusIsOneWord() {
        assertEquals(listOf("Pending", "Incomplete", "Complete"), ScoreStatus.entries.map { it.word })
        val everyone = listOf("ST1", "ST2", "ST3").mapIndexed { index, id -> scan("S$index", "K1", id, 15) }
        fun classWith(scans: List<ClassScanLine>) = buildClassResults(schoolClass("C1", "7-Rose"), roster, scans)
        assertEquals(listOf("Pending", "Incomplete", "Complete"), listOf(classWith(emptyList()), classWith(everyone.take(1)), classWith(everyone)).map { it.status().label })
        assertEquals(
            listOf("Pending", "Incomplete", "Complete"),
            listOf(SubjectResults(math, emptyList()), SubjectResults(math, listOf(classWith(everyone.take(1)))), SubjectResults(math, listOf(classWith(everyone)))).map { it.status().label },
        )
    }

    @Test
    fun aMomentIsShownAsADateAndTimeOrADashWhenTheServerSentNone() {
        assertEquals("—", momentText(""))
        assertEquals(signedInAt("2026-10-09T09:00:00Z"), momentText("2026-10-09T09:00:00Z"))
    }

    @Test
    fun countsHowManyStudentsOfAClassHaveAScore() {
        val results = buildClassResults(schoolClass("C1", "7-Rose"), roster, listOf(scan("S1", "K1", "ST1", 15), scan("S2", "K1", "ST3", 12)))

        assertEquals(2, results.scoredStudents())
        assertEquals(3, results.students.size)
    }

    @Test
    fun anExamKnowsWhetherItsResultsAreReleasedToTheClassOrThatItIsNotKnown() {
        // Newest first, so the exams list oldest first: K3, then K2, then K1.
        val scans = listOf(scan("S1", "K1", "ST1", 15), scan("S2", "K2", "ST1", 12), scan("S3", "K3", "ST1", 10))

        val results = buildClassResults(schoolClass("C1", "7-Rose"), roster, scans, released = mapOf("K1" to true, "K2" to false))

        assertEquals(listOf<Boolean?>(null, false, true), results.students[0].results.map { it.released }, "K3's releases could not be read")
        assertEquals(listOf("K3", "K2", "K1"), results.students[0].results.map { it.keyId })
    }

    @Test
    fun theSubjectLinkIsMadeLookedAtAndTakenBackThroughTheSubjectsOwnAddress() = runTest {
        val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
        val asked = mutableListOf<String>()
        val session = SessionManager(
            MockEngine { request ->
                asked += "${request.method.value} ${request.url.encodedPath}"
                val body = when ("${request.method.value} ${request.url.encodedPath}") {
                    "POST /v1/auth/login" -> login
                    "GET /v1/subjects/SUB1/access-link" -> """{"active":true,"issued_at":"2026-12-10T01:00:00Z","last_viewed_at":"2026-12-10T02:00:00Z","view_count":3}"""
                    "POST /v1/subjects/SUB1/access-link" -> """{"url":"http://localhost:8080/sj/abc","subject":{"id":"SUB1","name":"Mathematics"},"issued_at":"2026-12-10T01:00:00Z"}"""
                    else -> "{}"
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        val api = SchoolApi(session)

        val status = api.subjectLinkStatus("SUB1")
        assertEquals(true to 3, status.active to status.viewCount)
        assertEquals("http://localhost:8080/sj/abc", api.issueSubjectLink("SUB1").url)
        api.revokeSubjectLink("SUB1")

        assertEquals(listOf("GET /v1/subjects/SUB1/access-link", "POST /v1/subjects/SUB1/access-link", "DELETE /v1/subjects/SUB1/access-link"), asked.drop(1))
    }

    private suspend fun subjectApi(statusJson: String, asked: MutableList<String>): SchoolApi {
        val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""
        val session = SessionManager(
            MockEngine { request ->
                val key = "${request.method.value} ${request.url.encodedPath}"
                asked += key
                val body = when (key) {
                    "POST /v1/auth/login" -> login
                    "GET /v1/subjects/SUB1/access-link" -> statusJson
                    "POST /v1/subjects/SUB1/access-link" -> """{"url":"http://localhost:8080/sj/fresh","subject":{"id":"SUB1","name":"Mathematics"},"issued_at":"2026-12-10T01:00:00Z","expires_at":"2027-01-09T01:00:00Z"}"""
                    else -> "{}"
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        return SchoolApi(session)
    }

    @Test
    fun copyingTheSubjectLinkGivesTheSameLinkWhileItHasNotExpiredAndMakesNoNewOne() = runTest {
        val asked = mutableListOf<String>()
        val api = subjectApi("""{"active":true,"view_count":1,"expires_at":"2027-01-09T01:00:00Z","expired":false,"url":"http://localhost:8080/sj/good"}""", asked)

        assertEquals(CopyableSubjectLink("http://localhost:8080/sj/good", madeNew = false), api.subjectLinkToCopy("SUB1"))
        assertTrue(asked.none { it.startsWith("POST /v1/subjects") }, "nothing was made: $asked")
    }

    @Test
    fun copyingTheSubjectLinkChecksFirstAndMakesANewOneOnlyWhenItHasExpiredOrCannotBeCopied() = runTest {
        for (status in listOf(
            """{"active":true,"view_count":1,"expires_at":"2026-12-01T00:00:00Z","expired":true}""",
            """{"active":false}""",
            """{"active":true,"view_count":0,"expired":false}""",
        )) {
            val asked = mutableListOf<String>()
            val made = subjectApi(status, asked).subjectLinkToCopy("SUB1")

            assertEquals(CopyableSubjectLink("http://localhost:8080/sj/fresh", madeNew = true), made, status)
            assertEquals(listOf("GET /v1/subjects/SUB1/access-link", "POST /v1/subjects/SUB1/access-link"), asked.drop(1), "it looked first, and only then made one")
        }
    }

    @Test
    fun aSubjectLinkCanBeCopiedOnlyWhileItIsLiveAndNotExpiredAndTheServerSentIt() {
        assertTrue(SubjectLinkStatus(active = true, url = "u").canCopy)
        assertTrue(!SubjectLinkStatus(active = true, expired = true, url = "u").canCopy)
        assertTrue(!SubjectLinkStatus(active = true).canCopy)
        assertTrue(!SubjectLinkStatus(active = false, url = "u").canCopy)
    }

    @Test
    fun theSubjectLinkLineIsOneShortSentenceAboutWhetherTheLinkIsGood() {
        assertEquals("No link yet.", subjectLinkLine(SubjectLinkStatus()))
        assertEquals("Expired.", subjectLinkLine(SubjectLinkStatus(active = true, expired = true)))
        assertEquals("Make a new link to copy it.", subjectLinkLine(SubjectLinkStatus(active = true)), "made before links could be copied")
        assertTrue(subjectLinkLine(SubjectLinkStatus(active = true, url = "u", expiresAt = "2027-01-10T00:00:00Z")).startsWith("Valid until Jan "))
        assertEquals("Valid.", subjectLinkLine(SubjectLinkStatus(active = true, url = "u")))
    }
}
