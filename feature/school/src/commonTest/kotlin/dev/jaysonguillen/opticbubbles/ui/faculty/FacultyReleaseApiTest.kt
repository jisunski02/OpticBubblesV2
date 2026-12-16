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
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FacultyReleaseApiTest {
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

    private val warnUnnamed = ReleaseWarning("unnamed_sheets", 3, blocking = true)
    private val infoMissing = ReleaseWarning("missing_scores", 2, blocking = false)
    private fun exam(name: String, state: String = ReleaseExam.NOT_RELEASED, ready: Boolean = true, id: String = name.lowercase(), warnings: List<ReleaseWarning> = emptyList()) =
        ReleaseExam(SubjectRef(id, name), state, scored = 18, enrolled = 20, average = 70, ready = ready, warnings = warnings)
    private fun block(classId: String, className: String, vararg exams: ReleaseExam, subject: SubjectRef = SubjectRef("MATH", "Mathematics")) =
        ReleaseClassBlock(SubjectRef(classId, className), subject, 20, exams.toList())

    // ---- Releasing to all classes needs every class to allow it --------------------------------------------------------------

    @Test
    fun releasingToAllClassesIsHeldBackByAnyClassWhereReleasingIsSwitchedOffAndSaysWhich() {
        val rose = block("C1", "7-Rose", exam("Quiz 1"))
        val tulip = block("C2", "7-Tulip", exam("Quiz 1")).copy(can = mapOf(Capabilities.RELEASE_NOW to ReleasePermission(false, "The department head releases this class.")))
        val overview = ReleaseOverview(canRelease = true, classes = listOf(rose, tulip))

        assertEquals("7-Tulip: The department head releases this class.", overview.bulkBlockedReason("quiz 1", "C1"), "pressed in Rose, held back by Tulip")
        assertEquals("7-Tulip: The department head releases this class.", overview.bulkBlockedReason("quiz 1", "C2"), "and from Tulip itself")
    }

    @Test
    fun theAllClassesSwitchOfAnyClassHoldsItBackToo() {
        val rose = block("C1", "7-Rose", exam("Quiz 1")).copy(can = mapOf(Capabilities.RELEASE_BULK to ReleasePermission(false, "One class at a time.")))
        val tulip = block("C2", "7-Tulip", exam("Quiz 1"))

        assertEquals("7-Rose: One class at a time.", ReleaseOverview(classes = listOf(rose, tulip)).bulkBlockedReason("quiz 1", "C2"))
    }

    @Test
    fun releasingToAllClassesIsFreeWhenEveryClassAllowsItAndOnlyClassesWithTheExamCount() {
        val rose = block("C1", "7-Rose", exam("Quiz 1"))
        val tulip = block("C2", "7-Tulip", exam("Quiz 1"))
        val other = block("C3", "8-Lily", exam("Midterm")).copy(can = mapOf(Capabilities.RELEASE_NOW to ReleasePermission(false, "Off.")))

        assertNull(ReleaseOverview(classes = listOf(rose, tulip, other)).bulkBlockedReason("quiz 1", "C1"), "a class that does not have this exam does not matter")
    }

    // ---- Talking to the school ----------------------------------------------------------------------------------------

    @Test
    fun theOverviewIsReadWithEveryStateItsCountsAndItsWarnings() = runTest {
        answers["GET /v1/releases"] = """{"generated_at":"2026-12-10T00:00:00Z","can_release":true,"summary":{"classes":1,"exams":2,"released":1,"scheduled":0,"not_released":1,"needs_attention":1},
            "classes":[{"class":{"id":"C1","name":"7-Rose"},"subject":{"id":"S1","name":"Mathematics"},"enrolled":20,"exams":[
              {"key":{"id":"K1","name":"Quiz 1"},"state":"released","released_at":"2026-12-09T09:00:00Z","scheduled_for":null,"released_by":"Mia","scored":20,"enrolled":20,"average":81,"unnamed_sheets":0,"last_scan_at":null,"warnings":[],"ready":true,"withdrawn":null},
              {"key":{"id":"K2","name":"Midterm"},"state":"not_released","released_at":null,"scheduled_for":null,"released_by":null,"scored":18,"enrolled":20,"average":70,"unnamed_sheets":3,"warnings":[{"code":"unnamed_sheets","count":3,"blocking":true},{"code":"missing_scores","count":2,"blocking":false}],"ready":false,
               "withdrawn":{"at":"2026-12-08T10:00:00Z","by":"Mia","note":"Rechecking"}}]}]}"""
        val overview = api().releaseOverview()

        assertTrue(overview.canRelease)
        assertEquals(ReleaseSummary(1, 2, 1, 0, 1, 1), overview.summary)
        val midterm = overview.classes.single().exams[1]
        assertEquals(false, midterm.ready)
        assertEquals(listOf(warnUnnamed, infoMissing), midterm.warnings)
        assertEquals("Rechecking", midterm.withdrawn?.note)
        assertEquals("/v1/releases", seen.single().url.encodedPath)
        assertNull(seen.single().url.encodedQuery.takeIf { it.isNotEmpty() })
    }

    @Test
    fun theOverviewCanBeNarrowedToASubjectOrAClass() = runTest {
        answers["GET /v1/releases"] = """{"classes":[]}"""
        api().releaseOverview(subjectId = "S1", classId = "C1")

        assertEquals("subject_id=S1&class_id=C1", seen.single().url.encodedQuery)
    }

    @Test
    fun releasingSendsEachPairWithTheTimeAndTheConfirmationOnlyWhenGiven() = runTest {
        answers["POST /v1/releases"] = """{"status":"partly","released":1,"scheduled":0,"withdrawn":0,"blocked":1,"results":[
            {"key":{"id":"K1","name":"Quiz 1"},"class":{"id":"C1","name":"7-Rose"},"outcome":"released","warnings":[]},
            {"key":{"id":"K2","name":"Midterm"},"class":{"id":"C1","name":"7-Rose"},"outcome":"needs_confirmation","warnings":[{"code":"unnamed_sheets","count":3,"blocking":true}]}]}"""
        val school = api()

        val result = school.releaseExams(listOf(ExamInClass("K1", "C1"), ExamInClass("K2", "C1")))

        assertEquals("""{"items":[{"key_id":"K1","class_id":"C1"},{"key_id":"K2","class_id":"C1"}]}""", bodyOf(seen.last()))
        assertEquals(listOf("Midterm"), result.needConfirming.map { it.key.name })
        assertEquals("Released 1 · 1 needs confirming.", result.summaryLine())

        school.releaseExams(listOf(ExamInClass("K2", "C1")), releaseAt = "2026-12-11T00:00:00Z", confirm = true)
        assertEquals("""{"items":[{"key_id":"K2","class_id":"C1"}],"release_at":"2026-12-11T00:00:00Z","confirm":true}""", bodyOf(seen.last()))
    }

    @Test
    fun takingBackSendsTheReasonTrimmedAndLeavesItOutWhenBlank() = runTest {
        answers["POST /v1/releases/withdraw"] = """{"status":"done","released":0,"scheduled":0,"withdrawn":1,"blocked":0,"results":[]}"""
        val school = api()

        school.withdrawExams(listOf(ExamInClass("K1", "C1")), "  A score was wrong ")
        assertEquals("""{"items":[{"key_id":"K1","class_id":"C1"}],"note":"A score was wrong"}""", bodyOf(seen.last()))
        school.withdrawExams(listOf(ExamInClass("K1", "C1")), "   ")
        assertEquals("""{"items":[{"key_id":"K1","class_id":"C1"}]}""", bodyOf(seen.last()))
        assertEquals("Taken back 1.", school.withdrawExams(listOf(ExamInClass("K1", "C1"))).summaryLine())
    }

    @Test
    fun theHistoryOfAnExamInAClassIsRead() = runTest {
        answers["GET /v1/keys/K1/releases/history"] = """{"events":[{"action":"released","at":"2026-12-09T09:00:00Z","by":"Mia","confirmed_warnings":["unnamed_sheets"],"note":null},{"action":"withdrawn","at":"2026-12-09T10:00:00Z","by":"Mia","confirmed_warnings":[],"note":"A score was wrong"}]}"""

        val events = api().releaseHistory("K1", "C1")

        assertEquals("class_id=C1", seen.single().url.encodedQuery)
        assertEquals(listOf("released", "withdrawn"), events.map { it.action })
        assertEquals(listOf("unnamed_sheets"), events[0].confirmedWarnings)
        assertEquals("A score was wrong", events[1].note)
    }

    // ---- Wording ------------------------------------------------------------------------------------------------------

    @Test
    fun warningsAreOneShortPhrase() {
        assertEquals("3 sheets not named yet", warningText(warnUnnamed))
        assertEquals("1 sheet not named yet", warningText(ReleaseWarning("unnamed_sheets", 1, true)))
        assertEquals("1 correction waiting", warningText(ReleaseWarning("pending_corrections", 1, true)))
        assertEquals("2 students without a score", warningText(infoMissing))
        assertEquals("Nothing scanned yet", warningText(ReleaseWarning("no_sheets", 0, true)))
        assertEquals("sheets not named yet", warningName("unnamed_sheets"))
    }

    @Test
    fun anExamsStatusProgressAndLastActionReadPlainly() {
        assertEquals("Released", exam("Q", ReleaseExam.RELEASED).statusWord())
        assertEquals("Scheduled", exam("Q", ReleaseExam.SCHEDULED).statusWord())
        assertEquals("Not released", exam("Q").statusWord())
        assertEquals("18 of 20 scored · average 70%", exam("Q").progressLine())
        assertEquals("0 of 20 scored", ReleaseExam(SubjectRef("K", "Q"), scored = 0, enrolled = 20).progressLine())

        assertNull(exam("Q").activityLine())
        assertTrue(exam("Q").copy(state = ReleaseExam.RELEASED, releasedAt = "2026-12-09T09:00:00Z", releasedBy = "Mia").activityLine()!!.let { it.startsWith("Released Dec ") && it.endsWith(" by Mia") })
        assertTrue(exam("Q").copy(state = ReleaseExam.SCHEDULED, scheduledFor = "2026-12-11T00:00:00Z", releasedBy = "Mia").activityLine()!!.let { it.startsWith("Releases Dec ") && it.endsWith("set by Mia") })
        assertTrue(exam("Q").copy(withdrawn = ReleaseWithdrawn("2026-12-09T10:00:00Z", "Mia", "Wrong score")).activityLine()!!.let { it.startsWith("Taken back Dec ") && it.endsWith(" by Mia: Wrong score") })
    }

    @Test
    fun theConfirmationNamesEachExamAndWhatBlocksItButNotTheMereInformation() {
        val blocked = listOf(ReleaseOutcome(SubjectRef("K2", "Midterm"), SubjectRef("C1", "7-Rose"), "needs_confirmation", listOf(warnUnnamed, infoMissing, ReleaseWarning("pending_corrections", 1, true))))

        assertEquals(listOf("Midterm (7-Rose): 3 sheets not named yet, 1 correction waiting"), confirmationLines(blocked))
    }

    @Test
    fun aFinishedActionSaysWhatHappenedInOneLine() {
        assertEquals("Nothing changed.", ReleaseResult().summaryLine())
        assertEquals("Released 2 · Scheduled 1.", ReleaseResult(released = 2, scheduled = 1).summaryLine())
        assertEquals("Taken back 3.", ReleaseResult(withdrawn = 3).summaryLine())
        assertEquals("1 needs confirming.", ReleaseResult(blocked = 1).summaryLine())
        assertEquals("2 need confirming.", ReleaseResult(blocked = 2).summaryLine())
    }

    // ---- Filters and bulk ---------------------------------------------------------------------------------------------

    private val overview = ReleaseOverview(
        ReleaseSummary(), canRelease = true,
        classes = listOf(
            block("C1", "7-Rose", exam("Quiz 1", ReleaseExam.RELEASED), exam("Quiz 2"), exam("Midterm", ready = false, warnings = listOf(warnUnnamed))),
            block("C2", "7-Lily", exam("Quiz 2", ReleaseExam.SCHEDULED, id = "quiz 2"), exam("Quiz 3")),
            block("C3", "6-Daisy", exam("Poem", ReleaseExam.RELEASED), subject = SubjectRef("ENG", "English")),
        ),
    )

    @Test
    fun theFiltersKeepOnlyTheExamsUnderThemAndDropEmptyClasses() {
        fun names(filter: ReleaseFilter, subject: String? = null) = overview.filtered(filter, subject).map { block -> block.schoolClass.name to block.exams.map { it.key.name } }

        assertEquals(3, overview.filtered(ReleaseFilter.All, null).size)
        assertEquals(listOf("7-Rose" to listOf("Quiz 2"), "7-Lily" to listOf("Quiz 3")), names(ReleaseFilter.ToRelease), "not released and nothing blocking")
        assertEquals(listOf("7-Rose" to listOf("Midterm")), names(ReleaseFilter.Attention))
        assertEquals(listOf("7-Rose" to listOf("Quiz 1"), "7-Lily" to listOf("Quiz 2"), "6-Daisy" to listOf("Poem")), names(ReleaseFilter.Released), "released and scheduled")
        assertEquals(listOf("6-Daisy" to listOf("Poem")), names(ReleaseFilter.All, subject = "ENG"))
    }

    @Test
    fun releaseAllReadyTakesOnlyWhatIsNotReleasedAndNotBlocked() {
        assertEquals(listOf(ExamInClass("quiz 2", "C1")), overview.classes[0].readyToRelease())
        assertEquals(listOf(ExamInClass("quiz 3", "C2")), overview.classes[1].readyToRelease())
        assertEquals(emptyList(), overview.classes[2].readyToRelease())
    }

    @Test
    fun anExamIsOfferedToTheOtherClassesThatHaveItToo() {
        assertEquals(listOf(ExamInClass("quiz 2", "C2")), overview.otherClassesOf("quiz 2", "C1"))
        assertEquals(emptyList(), overview.otherClassesOf("midterm", "C1"))
    }

    // ---- Scheduling ---------------------------------------------------------------------------------------------------

    @Test
    fun theTimesOfferedAreInAnHourTomorrowMorningAndInThreeDaysOnThePersonsOwnClock() {
        val now = kotlin.time.Instant.parse("2026-12-10T05:00:00Z").toEpochMilliseconds()                 // 1:00 PM in Manila
        val manila = 8 * 3_600_000L

        val presets = schedulePresets(now, manila)

        assertEquals(listOf("2026-12-10T06:00:00Z", "2026-12-11T00:00:00Z", "2026-12-13T05:00:00Z"), presets.map { it.iso }, "tomorrow 8:00 in Manila is midnight UTC")
        assertTrue(presets[0].label.startsWith("In 1 hour · Dec 10, 2026 2:00 PM"), presets[0].label)
        assertTrue(presets[1].label.startsWith("Tomorrow morning · Dec 11, 2026 8:00 AM"), presets[1].label)
        assertTrue(presets[2].label.startsWith("In 3 days · Dec 13, 2026 1:00 PM"), presets[2].label)
    }

    @Test
    fun tomorrowMorningIsTomorrowEvenLateAtNightAndOnAnotherClock() {
        val lateNight = kotlin.time.Instant.parse("2026-12-10T15:30:00Z").toEpochMilliseconds()           // 11:30 PM in Manila: tomorrow morning is only 8.5 hours away
        assertEquals("2026-12-11T00:00:00Z", schedulePresets(lateNight, 8 * 3_600_000L)[1].iso)
        val newYork = -5 * 3_600_000L
        assertEquals("2026-12-11T13:00:00Z", schedulePresets(kotlin.time.Instant.parse("2026-12-10T05:00:00Z").toEpochMilliseconds(), newYork)[1].iso, "8:00 AM in New York is 13:00 UTC")
    }

    // ---- Switches and page options --------------------------------------------------------------------------

    @Test
    fun theOverviewCarriesWhatEachClassAllowsAndEachExamsPageOptions() = runTest {
        answers["GET /v1/releases"] = """{"can_release":true,"summary":{},"classes":[{"class":{"id":"C1","name":"7-Rose"},"subject":{"id":"S1","name":"Mathematics"},"enrolled":20,
            "can":{"release_now":{"allowed":true,"reason":null},"schedule_release":{"allowed":false,"reason":"Release same day only."},"exam_page_options":{"allowed":false,"reason":null}},
            "exams":[{"key":{"id":"K1","name":"Quiz 1"},"state":"released","scored":20,"enrolled":20,"warnings":[],"ready":true,"options":{"show_marked_sheet":false,"show_class_average":true,"show_pass_mark":false}}]}]}"""

        val block = api().releaseOverview().classes.single()

        assertEquals(ReleasePermission(false, "Release same day only."), block.may(Capabilities.SCHEDULE_RELEASE))
        assertTrue(block.may(Capabilities.RELEASE_NOW).allowed)
        assertTrue(block.may(Capabilities.WITHDRAW_RELEASE).allowed, "what the school does not mention is allowed")
        assertEquals(ReleasePermission(false, null), block.may(Capabilities.EXAM_PAGE_OPTIONS))
        assertEquals(ExamOptions(showMarkedSheet = false, showClassAverage = true, showPassMark = false), block.exams.single().options)
        assertEquals(ExamOptions(), ReleaseExam(SubjectRef("K", "Q")).options, "the defaults when the school sends none")
    }

    @Test
    fun theActionsSwitchedOffAreListedWithTheirReasonsAndOnlyForTheActionsOfferedOnACard() {
        val block = block("C1", "7-Rose").copy(
            can = mapOf(
                Capabilities.SCHEDULE_RELEASE to ReleasePermission(false, "Release same day only."), Capabilities.WITHDRAW_RELEASE to ReleasePermission(false, null),
                Capabilities.RELEASE_BULK to ReleasePermission(false, "One class at a time."),
            ),
        )

        assertEquals(listOf("Schedule" to "Release same day only.", "Release to all classes" to "One class at a time.", "Take back" to "Turned off."), block.switchedOff())
        assertEquals(listOf("Take back" to "Turned off."), block.switchedOff(setOf(Capabilities.WITHDRAW_RELEASE)), "a released exam only offers Take back")
        assertEquals(emptyList(), block.copy(can = emptyMap()).switchedOff())
    }

    @Test
    fun aRefusedPairComesBackWithItsReasonAndOneThePersonCannotConfirmSaysSo() = runTest {
        answers["POST /v1/releases"] = """{"status":"blocked","released":0,"scheduled":0,"withdrawn":0,"blocked":1,"denied":2,"results":[
            {"key":{"id":"K1","name":"Quiz 1"},"class":{"id":"C1","name":"7-Rose"},"outcome":"not_allowed","denied":"schedule_release","reason":"Release same day only.","warnings":[]},
            {"key":{"id":"K2","name":"Quiz 2"},"class":{"id":"C1","name":"7-Rose"},"outcome":"not_allowed","denied":"release_now","reason":"Release same day only.","warnings":[]},
            {"key":{"id":"K3","name":"Midterm"},"class":{"id":"C1","name":"7-Rose"},"outcome":"needs_confirmation","can_override":false,"reason":"Ask an admin to confirm this.","warnings":[{"code":"unnamed_sheets","count":3,"blocking":true}]}]}"""
        val school = api()

        val result = school.releaseExams(listOf(ExamInClass("K1", "C1")))

        assertEquals("""{"items":[{"key_id":"K1","class_id":"C1"}]}""", bodyOf(seen.last()))
        assertEquals(2, result.notAllowed.size)
        assertEquals("Release same day only.", result.notAllowedLine(), "the same reason is said once")
        assertEquals("Ask an admin to confirm this.", result.cannotConfirmReason())
        assertEquals("1 needs confirming · 2 not allowed.", result.summaryLine())
    }

    @Test
    fun aReleaseThePersonCanConfirmHasNoReasonToGive() {
        val held = ReleaseResult(blocked = 1, results = listOf(ReleaseOutcome(SubjectRef("K2", "Midterm"), SubjectRef("C1", "7-Rose"), "needs_confirmation", listOf(warnUnnamed))))

        assertNull(held.cannotConfirmReason(), "can_override is true unless the school says otherwise")
        assertNull(ReleaseResult().notAllowedLine())
    }

    @Test
    fun pageOptionsAreSentOneAtATimeAndTheOptionsAsTheyNowAreComeBack() = runTest {
        answers["PUT /v1/keys/K1/page-options"] = """{"show_marked_sheet":true,"show_class_average":true,"show_pass_mark":false}"""
        val school = api()

        val options = school.saveExamOptions("K1", "C1", showClassAverage = true)

        assertEquals("""{"class_id":"C1","show_class_average":true}""", bodyOf(seen.single()))
        assertEquals(ExamOptions(showMarkedSheet = true, showClassAverage = true, showPassMark = false), options)
        school.saveExamOptions("K1", "C1", showMarkedSheet = false, showPassMark = true)
        assertEquals("""{"class_id":"C1","show_marked_sheet":false,"show_pass_mark":true}""", bodyOf(seen.last()))
    }

    @Test
    fun whatStudentsSeeIsSaidInOneShortLine() {
        assertEquals("the score and the marked sheet", ExamOptions().summary())
        assertEquals("the score and the marked sheet, class average, passing mark", ExamOptions(true, true, true).summary())
        assertEquals("the score and the class average", ExamOptions(false, true, false).summary())
        assertEquals("just the score", ExamOptions(false, false, false).summary())
    }
}
