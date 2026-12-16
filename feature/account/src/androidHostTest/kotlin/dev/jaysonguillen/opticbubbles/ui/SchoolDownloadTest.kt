package dev.jaysonguillen.opticbubbles.ui

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.openDatabase
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SchoolDownloadTest {
    private val repository = Repository(openDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { OpticBubblesDb.Schema.create(it) }), now = { 1000L })

    /** What the fake server says for each path; change it between downloads to play the school changing things. */
    private val answers = mutableMapOf<String, String>()
    private val asked = mutableListOf<String>()

    private fun reset(
        // The server sends no mark for a subject or an exam any more; an older one might still, and it is ignored.
        subjects: String = """[{"id":"SUB1","name":"Mathematics","passing_mark":60,"archived":false}]""",
        years: String = """[{"id":"Y1","label":"2026-2027","is_current":true,"passing_mark":75},{"id":"Y0","label":"2025-2026","is_current":false}]""",
        classes: String = """[{"id":"C1","name":"7-Rose","subject":{"id":"SUB1","name":"Mathematics"},"passing_mark":75,"archived":false}]""",
        roster: String = """[{"id":"ST1","name":"Ana Cruz","archived":false,"enrollment":"enrolled"},{"id":"ST2","name":"Ben Reyes","archived":false,"enrollment":"enrolled"}]""",
        keys: String = """[{"id":"K1","status":"approved","archived":false}]""",
        key: String = """{"id":"K1","name":"Quiz 1","questions":20,"choices":4,"max_correct":2,"passing_mark":70,"answers":"ABCDABCDABCDABCDABCD","also_accept":["B","","","","","","","","","","","","","","","","","","",""]}""",
    ) {
        answers.clear()
        answers["/v1/subjects"] = """{"subjects":$subjects}"""
        answers["/v1/school-years"] = """{"school_years":$years}"""
        answers["/v1/classes?school_year=Y1"] = """{"classes":$classes}"""
        answers["/v1/classes/C1/students"] = """{"students":$roster}"""
        answers["/v1/subjects/SUB1/keys"] = """{"keys":$keys}"""
        answers["/v1/keys/K1"] = key
        answers["/v1/classes/C1/scans?limit=100&offset=0"] = """{"scans":[]}"""
    }

    private val login = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"m@s.test","role":"faculty"},"school":{"id":"S","name":"School"},"policy":{"version":1,"status":"active","capabilities":{},"valid_until":"2999-01-01T00:00:00Z"}}"""

    private suspend fun signedIn(): SessionManager {
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath + (request.url.encodedQuery.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: "")
                asked += path
                val body = if (path == "/v1/auth/login") login else answers[path]
                if (body == null) respond("""{"error":{"code":"not_found","message":"No"}}""", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("android", "Test", "1"),
        )
        session.signIn("http://localhost:8080", "demo", "m@s.test", "x")
        return session
    }

    @Test
    fun theFirstDownloadBringsSubjectsClassesStudentsAndKeys() = runTest {
        reset()
        val summary = SchoolDownload(signedIn(), repository).run()

        assertEquals(1, summary.subjects.added)
        assertEquals(1, summary.classes.added)
        assertEquals(2, summary.students.added)
        assertEquals(1, summary.keys.added)
        assertEquals("Added 1 subject, 1 class, 2 students, 1 answer key.", summary.describe())
        val subject = repository.subjects().first().single()
        assertEquals("Mathematics", subject.name)
        assertEquals(75, repository.passingMark().first(), "the app's own mark follows the school's rate for the current year (Settings only shows it)")
        assertEquals(75, repository.subjectPassingMark(subject.id).first(), "the subject shows its classes' one rate, not a mark of its own")
        val schoolClass = repository.classes(subject.id).first().single()
        assertEquals("7-Rose", schoolClass.name)
        assertEquals(75, repository.classPassingMark(schoolClass.id).first(), "the class keeps the rate of its school year")
        assertEquals(listOf("Ana Cruz", "Ben Reyes"), repository.students(schoolClass.id).first().map { it.name }.sorted())
        val key = repository.keys(subject.id).first().single()
        assertEquals("Quiz 1", key.name)
        assertEquals("ABCDABCDABCDABCDABCD", key.answers)
        assertEquals(2, key.maxCorrect)
        assertNull(key.passingMark, "an exam has no mark of its own: a mark the server still sent is ignored")
        assertTrue(key.accepts(0, 'B'), "the extra accepted letter came across")
    }

    @Test
    fun aLaterDownloadUpdatesThisYearsRateButANewYearsLowerRateNeverMovesAClassOfAnEndedYear() = runTest {
        reset()
        SchoolDownload(signedIn(), repository).run()
        val subject = repository.subjects().first().single()
        val rose = repository.classes(subject.id).first().single()

        // Mid-year the school changes this year's rate: the class follows it.
        reset(classes = """[{"id":"C1","name":"7-Rose","subject":{"id":"SUB1","name":"Mathematics"},"passing_mark":72,"archived":false}]""")
        SchoolDownload(signedIn(), repository).run()
        assertEquals(72, repository.classPassingMark(rose.id).first())

        // The next year: the school's current year is the new one, so only its classes are downloaded. The old class is not touched and keeps its rate.
        reset(
            years = """[{"id":"Y2","label":"2027-2028","is_current":true},{"id":"Y1","label":"2026-2027","is_current":false}]""",
            classes = """[{"id":"C2","name":"8-Rose","subject":{"id":"SUB1","name":"Mathematics"},"passing_mark":70,"archived":false}]""",
        )
        answers["/v1/classes?school_year=Y2"] = """{"classes":[{"id":"C2","name":"8-Rose","subject":{"id":"SUB1","name":"Mathematics"},"passing_mark":70,"archived":false}]}"""
        answers["/v1/classes/C2/students"] = """{"students":[]}"""
        answers["/v1/classes/C2/scans?limit=100&offset=0"] = """{"scans":[]}"""
        SchoolDownload(signedIn(), repository).run()

        assertEquals(72, repository.classPassingMark(rose.id).first(), "last year's class keeps last year's rate")
        val next = repository.classes(subject.id).first().single { it.name == "8-Rose" }
        assertEquals(70, repository.classPassingMark(next.id).first(), "and the new class has the new year's")
    }

    @Test
    fun scoresAlreadyMadeComeDownOnceAreScoredHereAndAreNeverSentBackUp() = runTest {
        reset()
        // Two sheets on the school's server: Ana's (items 1 and 2 wrong) and one nobody has been named for yet.
        answers["/v1/classes/C1/scans?limit=100&offset=0"] = """{"scans":[{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"}},{"id":"SC2","key":{"id":"K1","name":"Quiz 1"},"student":null}]}"""
        answers["/v1/classes/C1/scans?limit=100&offset=2"] = """{"scans":[]}"""
        answers["/v1/scans/SC1"] = """{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"},"answers":"CDCDABCDABCDABCDABCD","scan_no":3,"scanned_at":"2026-10-09T09:00:00Z"}"""
        answers["/v1/scans/SC2"] = """{"id":"SC2","key":{"id":"K1","name":"Quiz 1"},"student":null,"answers":"ABCDABCDABCDABCDABCD","scan_no":null,"scanned_at":"2026-10-09T09:05:00Z"}"""
        val session = signedIn()
        val summary = SchoolDownload(session, repository).run()

        assertEquals(2, summary.scans.added)
        assertEquals("Added 1 subject, 1 class, 2 students, 1 answer key, 2 scores.", summary.describe())
        val classId = repository.classes(repository.subjects().first().single().id).first().single().id
        val results = repository.results(classId).first()
        assertEquals(2, results.size)
        val ana = results.single { it.studentName == "Ana Cruz" }
        assertEquals(18, ana.score, "scored here from the answers and the key")
        assertEquals(20, results.single { it.studentName != "Ana Cruz" }.score)
        assertEquals(0, repository.uploadCounts().first().waiting, "a score that came from the school is not sent back")

        asked.clear()
        assertEquals(0, SchoolDownload(session, repository).run().scans.added, "the same sheets are not saved twice")
        assertEquals(2, repository.results(classId).first().size)
        assertTrue(asked.none { it.startsWith("/v1/scans/") }, "and their details are not fetched again: $asked")
    }

    @Test
    fun aDownloadedScoreKeepsHowTheSchoolSaysItWasChecked() = runTest {
        reset()
        answers["/v1/classes/C1/scans?limit=100&offset=0"] = """{"scans":[{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"}},{"id":"SC2","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST2","name":"Ben Reyes"}},{"id":"SC3","key":{"id":"K1","name":"Quiz 1"},"student":null}]}"""
        answers["/v1/classes/C1/scans?limit=100&offset=3"] = """{"scans":[]}"""
        answers["/v1/scans/SC1"] = """{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"},"answers":"ABCDABCDABCDABCDABCD","scan_no":1,"scanned_at":"2026-10-09T09:00:00Z","source":"online"}"""
        answers["/v1/scans/SC2"] = """{"id":"SC2","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST2","name":"Ben Reyes"},"answers":"ABCDABCDABCDABCDABCD","scan_no":2,"scanned_at":"2026-10-09T09:05:00Z","source":"upload"}"""
        // An older server says nothing about it; a source this version does not know reads the same way.
        answers["/v1/scans/SC3"] = """{"id":"SC3","key":{"id":"K1","name":"Quiz 1"},"student":null,"answers":"ABCDABCDABCDABCDABCD","scan_no":3,"scanned_at":"2026-10-09T09:10:00Z"}"""
        SchoolDownload(signedIn(), repository).run()

        val classId = repository.classes(repository.subjects().first().single().id).first().single().id
        val results = repository.results(classId).first()
        assertEquals(ScanSource.Online, results.single { it.studentName == "Ana Cruz" }.source)
        assertEquals(ScanSource.Upload, results.single { it.studentName == "Ben Reyes" }.source)
        assertEquals(ScanSource.Camera, results.single { it.studentName == null }.source)
    }

    @Test
    fun aScoreSavedBeforeTheSchoolSaidHowItWasCheckedGetsItsRealTagOnTheNextDownload() = runTest {
        reset()
        // Ana's sheet was downloaded earlier, when nothing said how it was checked, so it was kept as a camera scan.
        answers["/v1/classes/C1/scans?limit=100&offset=0"] = """{"scans":[{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"}}]}"""
        answers["/v1/classes/C1/scans?limit=100&offset=1"] = """{"scans":[]}"""
        answers["/v1/scans/SC1"] = """{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"},"answers":"ABCDABCDABCDABCDABCD","scan_no":1,"scanned_at":"2026-10-09T09:00:00Z"}"""
        SchoolDownload(signedIn(), repository).run()
        val classId = repository.classes(repository.subjects().first().single().id).first().single().id
        assertEquals(ScanSource.Camera, repository.results(classId).first().single().source)

        // Now the school's list says it was an online assessment.
        answers["/v1/classes/C1/scans?limit=100&offset=0"] = """{"scans":[{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"},"source":"online"}]}"""
        SchoolDownload(signedIn(), repository).run()

        assertEquals(ScanSource.Online, repository.results(classId).first().single().source, "the tag is corrected without saving the sheet twice")
        assertEquals(1, repository.results(classId).first().size)
    }

    @Test
    fun aDownloadedScoreCountsEitherRightAnswerOfAnItemThatTakesMoreThanOne() = runTest {
        reset()
        // Item 1 takes A or B. One sheet shades B there (right), another shades D (wrong); every other item is right on both.
        answers["/v1/classes/C1/scans?limit=100&offset=0"] = """{"scans":[{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"}},{"id":"SC2","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST2","name":"Ben Reyes"}}]}"""
        answers["/v1/classes/C1/scans?limit=100&offset=2"] = """{"scans":[]}"""
        answers["/v1/scans/SC1"] = """{"id":"SC1","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST1","name":"Ana Cruz"},"answers":"BBCDABCDABCDABCDABCD","scan_no":1,"scanned_at":"2026-10-09T09:00:00Z"}"""
        answers["/v1/scans/SC2"] = """{"id":"SC2","key":{"id":"K1","name":"Quiz 1"},"student":{"id":"ST2","name":"Ben Reyes"},"answers":"DBCDABCDABCDABCDABCD","scan_no":2,"scanned_at":"2026-10-09T09:05:00Z"}"""
        SchoolDownload(signedIn(), repository).run()

        val classId = repository.classes(repository.subjects().first().single().id).first().single().id
        val results = repository.results(classId).first()
        assertEquals(20, results.single { it.studentName == "Ana Cruz" }.score, "B is also a right answer for item 1")
        assertEquals(19, results.single { it.studentName == "Ben Reyes" }.score, "D is wrong for item 1")
    }

    @Test
    fun downloadingAgainUpdatesInPlaceAndMakesNoCopies() = runTest {
        reset()
        val session = signedIn()
        SchoolDownload(session, repository).run()
        val subjectId = repository.subjects().first().single().id
        val classId = repository.classes(subjectId).first().single().id

        reset(classes = """[{"id":"C1","name":"7-Rose (Morning)","subject":{"id":"SUB1","name":"Mathematics"},"archived":false}]""",
            roster = """[{"id":"ST1","name":"Ana M. Cruz","archived":false,"enrollment":"enrolled"},{"id":"ST2","name":"Ben Reyes","archived":false,"enrollment":"enrolled"}]""")
        val summary = SchoolDownload(session, repository).run()

        assertEquals(0, summary.subjects.added + summary.classes.added + summary.students.added + summary.keys.added)
        assertEquals("Everything is up to date.", summary.describe())
        assertEquals(1, repository.subjects().first().size)
        assertEquals(subjectId, repository.subjects().first().single().id)
        assertEquals("7-Rose (Morning)", repository.classes(subjectId).first().single().name)
        assertEquals(classId, repository.classes(subjectId).first().single().id, "same class, not a copy")
        assertEquals(listOf("Ana M. Cruz", "Ben Reyes"), repository.students(classId).first().map { it.name }.sorted())
        assertEquals(1, repository.keys(subjectId).first().size)
    }

    @Test
    fun whatWasMadeOnTheDeviceIsNeverTouchedOrMerged() = runTest {
        val ownSubject = repository.addSubject("Mathematics")      // same name as the school's, but made here
        val ownClass = repository.addClass(ownSubject, "7-Rose")
        repository.addStudent(ownClass, "Local Student")
        reset()
        SchoolDownload(signedIn(), repository).run()

        assertEquals(2, repository.subjects().first().size, "the school's subject is separate from the one made here")
        assertEquals(listOf("Local Student"), repository.students(ownClass).first().map { it.name })
        assertEquals(1, repository.classes(ownSubject).first().size)
    }

    @Test
    fun onlyReadyKeysAndCurrentEnrolledPeopleAreDownloaded() = runTest {
        reset(
            subjects = """[{"id":"SUB1","name":"Mathematics","archived":false},{"id":"SUB9","name":"Old","archived":true}]""",
            classes = """[{"id":"C1","name":"7-Rose","subject":{"id":"SUB1"},"archived":false},{"id":"C9","name":"Gone","subject":{"id":"SUB1"},"archived":true}]""",
            roster = """[{"id":"ST1","name":"Ana","archived":false,"enrollment":"enrolled"},{"id":"ST2","name":"Dropped","archived":false,"enrollment":"dropped"},{"id":"ST3","name":"Archived","archived":true,"enrollment":"enrolled"}]""",
            keys = """[{"id":"K1","status":"approved"},{"id":"K2","status":"draft"},{"id":"K3","status":"pending"},{"id":"K4","status":"locked","archived":true}]""",
        )
        val summary = SchoolDownload(signedIn(), repository).run()

        assertEquals(1, summary.subjects.added)
        assertEquals(1, summary.classes.added)
        assertEquals(1, summary.students.added)
        assertEquals(1, summary.keys.added)
        assertTrue(asked.none { it.contains("K2") || it.contains("K3") || it.contains("K4") }, "unready keys are never even fetched: $asked")
    }

    @Test
    fun withNoCurrentYearNoClassesAreFetchedButSubjectsAndKeysStillCome() = runTest {
        reset(years = """[{"id":"Y0","label":"2025-2026","is_current":false}]""")
        val summary = SchoolDownload(signedIn(), repository).run()

        assertEquals(1, summary.subjects.added)
        assertEquals(0, summary.classes.added)
        assertEquals(1, summary.keys.added)
        assertTrue(asked.none { it.startsWith("/v1/classes") })
    }

    @Test
    fun aSubjectDeletedOnTheDeviceComesBackOnTheNextDownloadWithoutDuplicates() = runTest {
        reset()
        val session = signedIn()
        SchoolDownload(session, repository).run()
        repository.deleteSubject(repository.subjects().first().single().id)
        assertEquals(0, repository.subjects().first().size)

        val summary = SchoolDownload(session, repository).run()
        assertEquals(1, summary.subjects.added)
        assertEquals(1, repository.subjects().first().size)
        assertEquals(1, repository.keys(repository.subjects().first().single().id).first().size)
    }

    @Test
    fun aServerErrorStopsTheDownloadWithoutLosingWhatWasSaved() = runTest {
        reset()
        answers.remove("/v1/classes?school_year=Y1")
        val failure = runCatching { SchoolDownload(signedIn(), repository).run() }.exceptionOrNull()

        assertTrue(failure != null)
        assertEquals(1, repository.subjects().first().size, "the subject saved before the failure stays")
    }

    @Test
    fun theSummaryTellsAnEmptySchoolApart() {
        val none = Counts()
        assertEquals("Your school has no classes for you yet.", DownloadSummary(none, none, none, none, hasCurrentYear = false).describe())
        assertEquals("Your school has nothing for you yet.", DownloadSummary(none, none, none, none, hasCurrentYear = true).describe())
    }
}
