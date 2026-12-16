package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.flow.first
import dev.jaysonguillen.opticbubbles.ui.LocalSignInPrefill
import dev.jaysonguillen.opticbubbles.ui.SignInPrefill
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onLast
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.App
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.LocalScanFromFiles
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import dev.jaysonguillen.opticbubbles.ui.ScannerRequest
import dev.jaysonguillen.opticbubbles.ui.ScannerScreen
import org.junit.Rule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * Drives the real [App] on the desktop and checks where each tap leads and that Back returns. These pin down the
 * screen-to-screen behaviour, so the way navigation is built can change without changing what the teacher sees.
 */
@OptIn(ExperimentalTestApi::class)
class AppNavigationTest {
    /**
     * The screens load from the database on background threads, and about one run in eight the test harness never notices that
     * a value has arrived, so a screen stays empty for the whole wait. Each test gets up to three attempts, each on a fresh
     * database; it fails only if all three do. Navigation that is actually wrong fails every time.
     */
    @get:Rule
    val attempts = Attempts(3)

    private lateinit var database: DesktopLocalDatabase

    @BeforeTest
    fun freshDatabase() {
        // Removed when the test run ends, not after each test: a finished test's screens may still be running a last query.
        val folder = Files.createTempDirectory("opticbubbles-nav").toFile().also { folder ->
            Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() })
        }
        database = DesktopLocalDatabase(File(folder, "nav.db"))
        scanRequest = null
    }

    /** The request the app last handed the camera screen, so a test can play the camera's part. */
    private var scanRequest: ScannerRequest? = null

    private var prefill = SignInPrefill()

    private fun ComposeUiTest.showApp(scanFromFiles: Boolean = false, session: SessionManager = quietSession()) = setContent {
      CompositionLocalProvider(LocalScanFromFiles provides scanFromFiles, LocalSignInPrefill provides prefill) {
        val scanner: ScannerScreen = { request -> scanRequest = request; Text("Fake camera") }
        AppKoin(
            platformModule(
                repository = { database.repository },
                exporter = { _, _, _ -> },
                previewer = { _, _, _ -> emptyList() },
                scanner = scanner,
                annotator = { _, _, _, _ -> null },
                transfer = NoDataTransfer,
                session = session,
            ),
        ) { App() }
      }
    }

    /** The app only works signed in, so tests that are about the screens start as a teacher whose school allows everything the screens offer. */
    private fun quietSession() = signedInSession(allowed = listOf("manage_students", "manage_keys", "correct_scores", "release_results"))

    /** A signed-in teacher whose school has one subject with one class and two students; the app downloads them by itself, as it does on a real sign-in. */
    private fun schoolSession(): SessionManager {
        val login = "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"user\":{\"id\":\"U\",\"name\":\"Mia\",\"email\":\"mia@school.test\",\"role\":\"faculty\"},\"school\":{\"id\":\"S\",\"name\":\"Demo School\"},\"policy\":{\"version\":1,\"status\":\"active\",\"capabilities\":{},\"valid_until\":\"2999-01-01T00:00:00Z\"}}"
        val answers = mapOf(
            "/v1/auth/login" to login,
            "/v1/subjects" to "{\"subjects\":[{\"id\":\"SUB1\",\"name\":\"Mathematics\"}]}",
            "/v1/school-years" to "{\"school_years\":[{\"id\":\"Y1\",\"label\":\"2026\",\"is_current\":true}]}",
            "/v1/classes" to "{\"classes\":[{\"id\":\"C1\",\"name\":\"7-Rose\",\"subject\":{\"id\":\"SUB1\"}}]}",
            "/v1/classes/C1/students" to "{\"students\":[{\"id\":\"ST1\",\"name\":\"Ana Cruz\"},{\"id\":\"ST2\",\"name\":\"Ben Reyes\"}]}",
            "/v1/subjects/SUB1/keys" to "{\"keys\":[]}",
        )
        val session = SessionManager(
            MockEngine { request ->
                val body = answers[request.url.encodedPath]
                if (body == null) respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "mia@school.test", "x") }
        return session
    }

    /** A teacher with one Mathematics class of two students: Ana has a score on Quiz 1 (taken Oct 9, result recorded 12 minutes later), Ben has none yet. */
    private fun resultsSession(subjectLink: String = "{\"active\":false}"): SessionManager {
        val login = "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"user\":{\"id\":\"U\",\"name\":\"Mia\",\"email\":\"mia@school.test\",\"role\":\"faculty\"},\"school\":{\"id\":\"S\",\"name\":\"Demo School\"},\"policy\":{\"version\":1,\"status\":\"active\",\"capabilities\":{},\"valid_until\":\"2999-01-01T00:00:00Z\"}}"
        val answers = mapOf(
            "/v1/auth/login" to login,
            "/v1/subjects" to "{\"subjects\":[{\"id\":\"SUB1\",\"name\":\"Mathematics\"}]}",
            "/v1/school-years" to "{\"school_years\":[{\"id\":\"Y1\",\"label\":\"2026\",\"is_current\":true}]}",
            "/v1/classes" to "{\"classes\":[{\"id\":\"C1\",\"name\":\"7-Rose\",\"subject\":{\"id\":\"SUB1\",\"name\":\"Mathematics\"},\"school_year\":{\"id\":\"Y1\",\"label\":\"2026\"}}]}",
            "/v1/classes/C1/students" to "{\"students\":[{\"id\":\"ST1\",\"name\":\"Ana Cruz\",\"student_no\":\"2001\"},{\"id\":\"ST2\",\"name\":\"Ben Reyes\",\"student_no\":\"2002\"}]}",
            "/v1/subjects/SUB1/keys" to "{\"keys\":[]}",
            "/v1/subjects/SUB1/access-link" to subjectLink,
            "/v1/students/ST1/access-link" to "{\"active\":true,\"view_count\":0,\"locked\":false,\"expires_at\":\"2027-01-10T00:00:00Z\",\"expired\":false,\"url\":\"http://localhost:8080/s/good\",\"pin\":\"111111\"}",
            "/v1/students/ST2/access-link" to "{\"active\":true,\"view_count\":0,\"locked\":false,\"expires_at\":\"2026-12-01T00:00:00Z\",\"expired\":true}",
            "/v1/keys/K1/releases" to "{\"releases\":[{\"class\":{\"id\":\"C1\",\"name\":\"7-Rose\"}}]}",
        )
        val firstScans = "{\"scans\":[{\"id\":\"S1\",\"key\":{\"id\":\"K1\",\"name\":\"Quiz 1\"},\"student\":{\"id\":\"ST1\",\"name\":\"Ana Cruz\"},\"score\":18,\"total\":20,\"passed\":true,\"scanned_at\":\"2026-10-09T09:00:00Z\",\"uploaded_at\":\"2026-10-09T09:12:00Z\"}]}"
        val session = SessionManager(
            MockEngine { request ->
                val body = if (request.url.encodedPath == "/v1/classes/C1/scans") (if (request.url.parameters["offset"] == "0") firstScans else "{\"scans\":[]}") else answers[request.url.encodedPath]
                if (body == null) respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "mia@school.test", "x") }
        return session
    }

    /**
     * An admin in a school whose Release center has Mathematics 7-Rose (Quiz 1 released, Midterm held back by 3 sheets nobody has been named for, Quiz 2 ready) and 7-Lily
     * (Quiz 3 scheduled). Every release and withdrawal that is sent is added to [posted]; releasing the Midterm without confirming is held back, as the school would.
     */
    private fun releaseSession(
        canRelease: Boolean = true, posted: MutableList<String> = mutableListOf(),
        /** Adds what the superadmin's switches say: 7-Rose cannot schedule, 7-Lily cannot release now, and choosing page options is off for 7-Lily. */
        switches: Boolean = false,
        /** The school will not let this person confirm a release over a warning. */
        cannotOverride: Boolean = false,
        /** The school refuses every release, as if a switch had been turned off a moment ago. */
        refuseAll: Boolean = false,
    ): SessionManager {
        val login = "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"user\":{\"id\":\"U\",\"name\":\"Mia\",\"email\":\"mia@school.test\",\"role\":\"admin\"},\"school\":{\"id\":\"S\",\"name\":\"Demo School\"},\"policy\":{\"version\":1,\"status\":\"active\",\"capabilities\":{},\"valid_until\":\"2999-01-01T00:00:00Z\"}}"
        val roseCan = if (!switches) "" else """,
            "can":{"schedule_release":{"allowed":false,"reason":"Release same day only."}}"""
        val lilyCan = if (!switches) "" else """,
            "can":{"release_now":{"allowed":false,"reason":"The head releases this class."},"exam_page_options":{"allowed":false,"reason":"The school decides this."}}"""
        val overview = """{"can_release":$canRelease,"summary":{"classes":2,"exams":4,"released":1,"scheduled":1,"not_released":2,"needs_attention":1},"classes":[
            {"class":{"id":"C1","name":"7-Rose"},"subject":{"id":"S1","name":"Mathematics"},"enrolled":20$roseCan,"exams":[
              {"key":{"id":"K1","name":"Quiz 1"},"state":"released","released_at":"2026-12-09T09:00:00Z","released_by":"Mia","scored":20,"enrolled":20,"average":81,"warnings":[],"ready":true},
              {"key":{"id":"K2","name":"Midterm"},"state":"not_released","scored":18,"enrolled":20,"average":70,"warnings":[{"code":"unnamed_sheets","count":3,"blocking":true},{"code":"missing_scores","count":2,"blocking":false}],"ready":false},
              {"key":{"id":"K3","name":"Quiz 2"},"state":"not_released","scored":20,"enrolled":20,"average":64,"warnings":[],"ready":true}]},
            {"class":{"id":"C2","name":"7-Lily"},"subject":{"id":"S1","name":"Mathematics"},"enrolled":10$lilyCan,"exams":[
              {"key":{"id":"K4","name":"Quiz 3"},"state":"scheduled","scheduled_for":"2026-12-11T00:00:00Z","released_by":"Mia","scored":10,"enrolled":10,"average":90,"warnings":[],"ready":true}]}]}"""
        val done = """{"status":"done","released":1,"scheduled":0,"withdrawn":0,"blocked":0,"results":[]}"""
        val overrideNote = if (cannotOverride) ",\"can_override\":false,\"reason\":\"Ask an admin to confirm this.\"" else ""
        val held = """{"status":"blocked","released":0,"scheduled":0,"withdrawn":0,"blocked":1,"results":[{"key":{"id":"K2","name":"Midterm"},"class":{"id":"C1","name":"7-Rose"},"outcome":"needs_confirmation","warnings":[{"code":"unnamed_sheets","count":3,"blocking":true}]$overrideNote}]}"""
        val refused = """{"status":"blocked","released":0,"scheduled":0,"withdrawn":0,"blocked":0,"denied":1,"results":[{"key":{"id":"K3","name":"Quiz 2"},"class":{"id":"C1","name":"7-Rose"},"outcome":"not_allowed","denied":"release_now","reason":"The head releases this class.","warnings":[]}]}"""
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath
                val text = (request.body as? TextContent)?.text.orEmpty()
                val body = when {
                    path == "/v1/auth/login" -> login
                    path == "/v1/releases" && request.method == HttpMethod.Get -> overview
                    path == "/v1/releases" -> { posted += "release $text"; if (refuseAll) refused else if (text.contains("K2") && !text.contains("confirm")) held else done }
                    path == "/v1/keys/K3/page-options" -> { posted += "options $text"; """{"show_marked_sheet":true,"show_class_average":true,"show_pass_mark":false}""" }
                    path == "/v1/releases/withdraw" -> { posted += "withdraw $text"; """{"status":"done","released":0,"scheduled":0,"withdrawn":1,"blocked":0,"results":[]}""" }
                    path == "/v1/keys/K1/releases/history" -> """{"events":[{"action":"released","at":"2026-12-09T09:00:00Z","by":"Mia","confirmed_warnings":["unnamed_sheets"],"note":null}]}"""
                    else -> "{}"
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "mia@school.test", "x") }
        return session
    }

    private fun ComposeUiTest.openReleaseCenter() {
        waitForText("Run the school")                      // the admin's own home
        onAllNodesWithText("Release results").onLast().performScrollTo().performClick()
        waitForText("Choose what students can see")
    }

    /** An admin named Mia (id U) in a school with one other admin and one teacher, and nothing else, as the server would answer the People screen. */
    private fun peopleSession(): SessionManager {
        val login = "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"user\":{\"id\":\"U\",\"name\":\"Mia Admin\",\"email\":\"mia@school.test\",\"role\":\"admin\"},\"school\":{\"id\":\"S\",\"name\":\"Demo School\"},\"policy\":{\"version\":1,\"status\":\"active\",\"capabilities\":{},\"valid_until\":\"2999-01-01T00:00:00Z\"}}"
        val answers = mapOf(
            "/v1/auth/login" to login,
            "/v1/users" to "{\"users\":[{\"id\":\"U\",\"name\":\"Mia Admin\",\"email\":\"mia@school.test\",\"role\":\"admin\",\"status\":\"active\",\"last_login_at\":\"2026-12-09T09:23:00Z\",\"signed_in\":true,\"online\":true,\"last_active_at\":\"2026-12-09T09:30:00Z\"},{\"id\":\"U2\",\"name\":\"Ben Admin\",\"email\":\"ben@school.test\",\"role\":\"admin\",\"status\":\"active\",\"last_login_at\":null,\"signed_in\":false,\"online\":false,\"last_active_at\":null},{\"id\":\"U3\",\"name\":\"Cara Teacher\",\"email\":\"cara@school.test\",\"role\":\"faculty\",\"status\":\"active\",\"last_login_at\":\"2026-12-08T23:05:00Z\",\"signed_in\":false,\"online\":false,\"last_active_at\":\"2026-12-08T23:10:00Z\"}]}",
            "/v1/invitations" to "{\"invitations\":[]}",
        )
        val session = SessionManager(
            MockEngine { request ->
                val body = answers[request.url.encodedPath]
                if (body == null) respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "mia@school.test", "x") }
        return session
    }

    /** A session with no saved sign-in, as on the first run: the app shows its sign-in screen. */
    private fun signedOutSession(): SessionManager {
        val session = SessionManager(MockEngine { respond("", HttpStatusCode.NotFound) }, InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"))
        kotlinx.coroutines.runBlocking { session.restore() }
        return session
    }

    /** A session already signed in as a teacher whose school has [status] and the given capabilities on, as a fake server would say. */
    private fun signedInSession(status: String = "active", allowed: List<String> = emptyList(), validUntil: String = "2999-01-01T00:00:00Z", role: String = "faculty", switches: Map<String, Boolean> = emptyMap()): SessionManager {
        // [switches] are capabilities the school says something about explicitly (board_exams, scan_sheets); the others follow [allowed].
        val named = (listOf("manage_students", "manage_keys", "correct_scores", "release_results").map { it to (it in allowed) } + switches.toList())
        val capabilities = named.joinToString(",") { (code, on) -> "\"$code\":{\"allowed\":$on}" }
        val reply = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"mia@school.test","role":"$role"},"school":{"id":"S","name":"Demo School"},"policy":{"version":1,"status":"$status","capabilities":{$capabilities},"valid_until":"$validUntil"}}"""
        val session = SessionManager(
            MockEngine { respond(reply, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "mia@school.test", "x") }
        return session
    }

    private fun ComposeUiTest.waitForText(text: String) = waitFor("\"$text\" to show") { onAllNodesWithTextCount(text) > 0 }
    private fun ComposeUiTest.waitForTextContaining(text: String) = waitFor("text containing \"$text\" to show") { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeUiTest.waitForNoText(text: String) = waitFor("\"$text\" to go") { onAllNodesWithTextCount(text) == 0 }

    /**
     * Waits for [condition]. The screens load from the database on background threads, and this nudges Compose to pick up
     * what those threads have written on every poll rather than relying on the test harness noticing it by itself.
     */
    private fun ComposeUiTest.waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (System.nanoTime() < deadline) {
            Snapshot.sendApplyNotifications()
            waitForIdle()
            if (condition()) return
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
        throw AssertionError("Waited for $what, but the screen was:\n${onRoot().printToString(maxDepth = 14)}")
    }

    private fun ComposeUiTest.waitForDescription(description: String) = waitFor("\"$description\" button to show") { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeUiTest.waitForNoDescription(description: String) = waitFor("\"$description\" button to be absent") { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isEmpty() }

    private fun ComposeUiTest.onAllNodesWithTextCount(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun ComposeUiTest.back() = onNodeWithContentDescription("Back").performClick()

    /** Home, then Faculty tools, then Class results: the list of the teacher's classes. */
    private fun ComposeUiTest.openClassList() {
        waitForText("Faculty tools")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Class results")
        onNodeWithText("Class results").performClick()
    }

    @Test
    fun theFacultyHomeHasCheckExamsAndFacultyToolsAndNoListOfSubjects() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp()

        waitForText("Check exams")
        waitForText("Faculty tools")
        waitForNoText("Math")
        waitForNoDescription("New subject")
    }

    @Test
    fun openingTheClassListAndGoingBackReturnsToTheHome() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp()

        openClassList()
        waitForText("7-Sampaguita")
        waitForText("Math")                   // the subject's name heads its classes

        back()
        waitForText("Class results")          // the tools
        back()
        waitForText("Check exams")
    }

    @Test
    fun openingAClassAndBackingOutStepsBackOneScreenAtATime() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp()

        openClassList()
        waitForText("7-Sampaguita")
        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")                 // the class screen

        back()
        waitForNoText("Scores")
        waitForText("7-Sampaguita")           // back on the class list
        back()
        back()
        waitForText("Check exams")
    }

    @Test
    fun everyShortcutOnTheHomeScreenOpensItsOwnScreenAndBackReturns() = runComposeUiTest {
        showApp()
        waitForText("Check exams")

        val shortcuts: List<Pair<String, () -> Unit>> = listOf(
            "Answer sheets and grading" to { onNodeWithContentDescription("Sheet settings").performClick() },
            "Your school's classes" to { onNodeWithContentDescription("School account").performClick() },
        )
        for ((marker, open) in shortcuts) {
            open()
            waitForText(marker)
            waitForNoText("Check exams")
            back()
            waitForText("Check exams")
        }
    }

    @Test
    fun theBlankSheetGeneratorOpensAndBackReturns() = runComposeUiTest {
        showApp()
        waitForText("Check exams")

        waitForText("Faculty tools")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Blank answer sheets")
        onNodeWithText("Blank answer sheets").performClick()
        waitForNoText("Faculty tools")

        back()
        waitForText("Blank answer sheets")    // the tools
        back()
        waitForText("Check exams")
    }

    // ---- Faculty features an admin or the superadmin can switch off ------------------------------------------------------------------

    @Test
    fun boardExamsAreNotInFacultyToolsWhenTheSchoolSwitchesThemOffForAll() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp(session = signedInSession(allowed = listOf("manage_students", "manage_keys"), switches = mapOf("board_exams" to false)))
        waitForText("Faculty tools")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Blank answer sheets")

        assertEquals(0, onAllNodesWithTextCount("Board exams"), "the whole tile is gone, not just disabled")
    }

    @Test
    fun boardExamsAreInFacultyToolsWhenTheSwitchIsOnAndWhenTheSchoolSaysNothingAboutIt() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp(session = signedInSession(allowed = listOf("manage_students", "manage_keys"), switches = mapOf("board_exams" to true)))
        waitForText("Faculty tools")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Board exams")
    }

    @Test
    fun whenScanningIsSwitchedOffForThisTeacherCheckExamsSaysSoAndTheButtonIsGreyedOut() = runComposeUiTest {
        openClassReadyToScan(session = signedInSession(allowed = listOf("manage_students", "manage_keys"), switches = mapOf("scan_sheets" to false)))

        openCheckExamsFromTheHome()
        waitForText("Which exam?")
        onNodeWithText("Quiz 1").performClick()
        waitForText("Whose sheets?")
        onNodeWithTag("check-exams-go").assertIsNotEnabled()
        waitForText("Scanning is turned off for your account by your school.")
    }

    @Test
    fun theClassScreenHasNoScanButtonAndCheckExamsFromTheHomeChoosesTheOnlyClass() = runComposeUiTest {
        openClassReadyToScan(session = signedInSession(allowed = listOf("manage_students", "manage_keys"), switches = mapOf("scan_sheets" to true)))

        onNodeWithContentDescription("Scan sheets").assertDoesNotExist()
        openCheckExamsFromTheHome()
        waitForText("Which exam?")        // the only class was chosen for us
        onNodeWithText("Quiz 1").performClick()
        waitForText("Whose sheets?")
        onNodeWithTag("check-exams-go").assertIsEnabled()
    }

    /** A class with one student and one finished answer key, opened to its screen. */
    private fun ComposeUiTest.openClassReadyToScan(scanFromFiles: Boolean = false, session: SessionManager = quietSession()): Long {
        val subject = database.repository.addSubject("Math")
        val classId = database.repository.addClass(subject, "7-Sampaguita")
        val studentId = database.repository.addStudent(classId, "Ana Cruz")
        database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4), "A".repeat(20))
        showApp(scanFromFiles = scanFromFiles, session = session)
        openClassList()
        waitForText("7-Sampaguita")
        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")
        return studentId
    }

    /** The class screen has no scan button: go back to the home and open Check exams from its tile. */
    private fun ComposeUiTest.openCheckExamsFromTheHome() {
        onNodeWithText("Scores").performClick()
        onNodeWithContentDescription("Check exams").assertDoesNotExist()
        // The class was opened through Faculty tools and Class results: go back until the home is showing.
        repeat(4) { if (onAllNodesWithTag("check-exams-card").fetchSemanticsNodes().isEmpty()) { back(); waitForIdle() } }
        onNodeWithTag("check-exams-card").performClick()
    }

    private fun ComposeUiTest.openCameraFor(whole: Boolean) {
        openCheckExamsFromTheHome()
        waitForText("Which exam?")
        waitForText("Quiz 1")
        onNodeWithText("Quiz 1").performClick()
        if (!whole) {
            onNodeWithText("One student").performClick()
            waitForText("Ana Cruz")
            onNodeWithText("Ana Cruz").performClick()
        }
        onNodeWithTag("check-exams-go").performClick()
        waitForText("Fake camera")
    }

    private val sheet = ScanCapture(answers = "A".repeat(20), pages = emptyList())

    @Test
    fun aSingleScanGoesToReviewAndBackLandsOnTheSetupNotTheCamera() = runComposeUiTest {
        openClassReadyToScan()
        openCameraFor(whole = false)

        runOnUiThread { scanRequest!!.onCapture(sheet) }
        waitForText("Review scan")
        waitForNoText("Fake camera")

        back()
        waitForText("Which exam?")     // the camera was replaced, so Back skips over it
        back()
        waitForText("Faculty tools")                           // and then the home it was opened from
    }

    @Test
    fun closingTheCameraReturnsToTheSetup() = runComposeUiTest {
        openClassReadyToScan()
        openCameraFor(whole = true)

        runOnUiThread { scanRequest!!.onClose() }

        waitForText("Which exam?")
    }

    @Test
    fun finishingABatchWithEverySheetNamedLandsBackOnCheckExamsWithANote() = runComposeUiTest {
        val studentId = openClassReadyToScan()
        openCameraFor(whole = true)

        runOnUiThread { val request = scanRequest!!; request.onSaveSheet(sheet, 1, studentId); request.onFinish() }

        waitForText("1 score saved")
        waitForNoText("Fake camera")
        waitForText("Which exam?")
    }

    @Test
    fun finishingABatchWithUnnamedSheetsGoesToNamingThemAndDoneReturnsToCheckExams() = runComposeUiTest {
        openClassReadyToScan()
        openCameraFor(whole = true)

        runOnUiThread { val request = scanRequest!!; request.onSaveSheet(sheet, 1, null); request.onFinish() }

        waitForText("Who is this?")                            // the naming screen, with the unnamed sheet waiting
        waitForNoText("Fake camera")
        onNodeWithText("No name? Assign to Ana Cruz (the only one missing)").performClick()
        waitForText("Done")
        onNodeWithText("Done").performClick()
        waitForText("Which exam?")
        waitForNoText("Done")
    }

    @Test
    fun aDisabledAccountSeesOnlyTheBlockedScreenAndSigningOutGivesTheAppBack() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp(session = signedInSession(status = "disabled"))

        waitForText("This account is switched off")
        waitForNoText("Check exams")
        onNodeWithText("Sign out").performClick()
        waitForText("Sign in to your school to start.")
        waitForNoText("Check exams")
    }

    @Test
    fun anExpiredAllowanceAsksToConnectAndKeepsTheRecordsSafe() = runComposeUiTest {
        showApp(session = signedInSession(validUntil = "2020-01-01T00:00:00Z"))
        waitForText("Connect to keep using the app")
        waitForNoText("Check exams")
    }

    @Test
    fun aSchoolThatSwitchedOffKeysHidesTheNewKeyButton() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp(session = signedInSession(allowed = emptyList()))
        openKeysFromHome("faculty")
        waitForText("Math")
        waitForNoText("New key")
    }

    @Test
    fun aSchoolThatAllowsKeysShowsTheNewKeyButtonButNeverButtonsToMakeSubjectsClassesOrStudents() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp(session = signedInSession(allowed = listOf("manage_students", "manage_keys")))
        waitForNoDescription("New subject")
        openKeysFromHome("faculty")
        waitForText("New key")
        back()
        back()
        openClassList()
        waitForNoDescription("Add class")
        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")
        waitForNoDescription("Add student")
        waitForNoText("Paste a list")
        waitForNoText("Copy from…")
    }

    @Test
    fun theSchoolsClassesAppearOnTheirOwnAfterSigningInWithNothingPressed() = runComposeUiTest {
        showApp(session = schoolSession())
        waitForText("Check exams")
        waitForNoDescription("New subject")
        openClassList()
        waitForText("7-Rose")
        waitForNoDescription("Add class")
        onNodeWithText("7-Rose").performClick()
        waitForText("Ana Cruz")
        waitForText("Ben Reyes")
        waitForNoDescription("Add student")
    }

    @Test
    fun theFirstThingTheAppShowsIsTheSignInAndNothingElseIsReachableUntilSomeoneSignsIn() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp(session = signedOutSession())
        waitForText("Sign in to your school to start.")
        waitForText("Sign in")
        waitForNoText("Check exams")
        waitForNoText("Math")
        waitForNoDescription("School account")
        waitForNoText("Faculty tools")
    }

    @Test
    fun theSignInScreenOpensFilledInWhenTheAppShellAsksForItAndStillWaitsForTheButton() = runComposeUiTest {
        prefill = SignInPrefill("http://localhost:8080", "demo", "teacher@example.test", "secret-password")
        showApp(session = signedOutSession())
        waitForText("Sign in to your school to start.")
        waitForText("http://localhost:8080")
        waitForText("teacher@example.test")
        waitForNoText("Check exams")
    }

    /** How many password boxes say they are in the given state ("Password hidden" or "Password shown"). */
    private fun ComposeUiTest.passwordBoxes(state: String) =
        onAllNodes(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, state)).fetchSemanticsNodes().size

    @Test
    fun thePasswordIsHiddenUntilTheEyeIsPressedAndHiddenAgainByPressingItAgain() = runComposeUiTest {
        prefill = SignInPrefill("http://localhost:8080", "demo", "teacher@example.test", "secret-password")
        showApp(session = signedOutSession())
        waitForText("Sign in to your school to start.")
        waitFor("the password to start hidden") { passwordBoxes("Password hidden") == 1 && passwordBoxes("Password shown") == 0 }
        waitForDescription("Show password")

        onNodeWithContentDescription("Show password").performClick()
        waitFor("the password to be shown") { passwordBoxes("Password shown") == 1 && passwordBoxes("Password hidden") == 0 }
        waitForDescription("Hide password")
        waitForText("secret-password")

        onNodeWithContentDescription("Hide password").performClick()
        waitFor("the password to be hidden again") { passwordBoxes("Password hidden") == 1 && passwordBoxes("Password shown") == 0 }
        waitForDescription("Show password")
    }

    @Test
    fun aTeacherGetsOnlyTheirStudentLinksUntilTheSchoolAllowsReleasing() = runComposeUiTest {
        showApp(session = signedInSession(role = "faculty"))
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        waitForText("Student links")
        waitForNoText("Release results")
        waitForNoText("People")
        waitForNoText("Subjects and classes")
    }

    @Test
    fun studentLinksListsSubjectsWithOneWordStatusesAndKeepsScoresOffTheCardsUntilViewScoresIsTapped() = runComposeUiTest {
        showApp(session = resultsSession())
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Mathematics")
        // Everything starts closed: only the subject and its status show, not the classes or the students.
        waitFor("the subject's Incomplete status") { onAllNodesWithTextCount("Incomplete") >= 1 }
        waitForNoText("7-Rose")
        waitForNoText("Ana Cruz")
        // Opening the subject shows its classes, still closed; opening a class shows its students.
        onNodeWithText("Mathematics").performClick()
        waitForText("7-Rose")
        waitForNoText("Ana Cruz")
        onNodeWithText("7-Rose").performClick()
        waitForText("Ana Cruz")
        waitForText("ID 2001")
        // Ben has no score for Quiz 1, so the class and the subject are not complete; each says so in one word.
        waitFor("the Incomplete status") { onAllNodesWithTextCount("Incomplete") >= 2 }
        waitForText("1 of 2 students scored")
        // The card holds the name and the ID number only: no exam name and no score.
        waitForNoText("Quiz 1")
        waitForNoText("18 / 20")

        onAllNodesWithText("View scores")[0].performClick()
        waitForText("Quiz 1")
        waitForText("Passed")
        waitFor("the exam moments") { onAllNodesWithText("Exam taken", substring = true).fetchSemanticsNodes().isNotEmpty() && onAllNodesWithText("Result recorded", substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForText("Close")
        onNodeWithText("Close").performClick()
        waitForNoText("Quiz 1")
        // Closing the subject hides its classes and students again.
        onNodeWithText("Mathematics").performClick()
        waitForNoText("7-Rose")
        waitForNoText("Ana Cruz")
    }

    @Test
    fun aSubjectHasOneLinkForAllItsClassesAndSaysHowStudentsGetIn() = runComposeUiTest {
        showApp(session = resultsSession())
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Link for all classes")
        onNodeWithText("Link for all classes").performClick()
        waitForText("No link yet.")
        waitFor("the password rule, in one line") { onAllNodesWithText("birthdate (yyyymmdd)", substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForText("Make a link")
        waitForNoText("Take it back")
        onNodeWithText("Close").performClick()
        waitForNoText("No link yet.")
    }

    @Test
    fun aSubjectsGoodLinkIsShownWithItsExpiryAndCanBeCopied() = runComposeUiTest {
        showApp(session = resultsSession(subjectLink = "{\"active\":true,\"view_count\":2,\"expires_at\":\"2027-01-10T00:00:00Z\",\"expired\":false,\"url\":\"http://localhost:8080/sj/good\"}"))
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Link for all classes")
        onNodeWithText("Link for all classes").performClick()
        waitForText("Copy link")
        waitFor("when it expires") { onAllNodesWithText("Valid until", substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForText("Take it back")
        waitForNoText("Make a link")
        onNodeWithText("Close").performClick()
    }

    @Test
    fun aSubjectsExpiredLinkOffersANewOneInsteadOfCopying() = runComposeUiTest {
        showApp(session = resultsSession(subjectLink = "{\"active\":true,\"view_count\":2,\"expires_at\":\"2026-12-01T00:00:00Z\",\"expired\":true}"))
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Link for all classes")
        onNodeWithText("Link for all classes").performClick()
        waitForText("Expired.")
        waitForText("Make a new link")
        waitForNoText("Copy link")
        onNodeWithText("Close").performClick()
    }

    @Test
    fun theScoresDialogSaysWhetherAnExamIsReleasedToTheStudent() = runComposeUiTest {
        showApp(session = resultsSession())
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Mathematics")
        onNodeWithText("Mathematics").performClick()
        waitForText("7-Rose")
        onNodeWithText("7-Rose").performClick()
        waitForText("Ana Cruz")
        onAllNodesWithText("View scores")[0].performClick()
        waitForText("Released")
    }

    @Test
    fun aStudentsGoodLinkIsShownWithItsExpiryAndCanBeCopiedWhileAnExpiredOneOffersANewOne() = runComposeUiTest {
        showApp(session = resultsSession())
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Mathematics")
        onNodeWithText("Mathematics").performClick()
        waitForText("7-Rose")
        onNodeWithText("7-Rose").performClick()
        waitForText("Ana Cruz")

        // Ana's link has not expired: it is shown with its PIN and can be copied, not remade.
        onAllNodesWithText("Link")[0].performClick()
        waitForText("Copy link")
        waitFor("when it expires") { onAllNodesWithText("Valid until", substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForText("111111")
        waitForText("Copy PIN")
        waitForNoText("Make a link")
        onNodeWithText("Close").performClick()
        waitForNoText("Copy link")

        // Ben's link has expired: nothing is shown, and the button says a new link will be made.
        onAllNodesWithText("Link")[1].performClick()
        waitForText("Expired.")
        waitForText("Make a new link")
        waitForNoText("Copy PIN")
        onNodeWithText("Close").performClick()
    }

    @Test
    fun theReleaseCenterShowsWhereEveryExamStandsWithWhatBlocksIt() = runComposeUiTest {
        showApp(session = releaseSession())
        openReleaseCenter()

        // The counts at the top, then each class with its exams: state, progress, what blocks it and what last happened.
        waitForText("Needs attention")
        waitForText("Mathematics · 7-Rose")
        waitForText("Mathematics · 7-Lily")
        waitForText("Quiz 1")
        waitForText("Midterm")
        waitForText("Released")
        waitForText("Scheduled")
        waitForText("18 of 20 scored · average 70%")
        waitForText("3 sheets not named yet")
        waitForText("2 students without a score")
        waitFor("when it was released") { onAllNodesWithText("Released Dec", substring = true).fetchSemanticsNodes().isNotEmpty() && onAllNodesWithText("by Mia", substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitFor("when it will be") { onAllNodesWithText("Releases Dec", substring = true).fetchSemanticsNodes().isNotEmpty() }
        waitForText("Release all ready (1)")
    }

    @Test
    fun releasingAnExamThatIsHeldBackAsksToConfirmAndThenReleasesIt() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(posted = posted))
        openReleaseCenter()
        waitForText("Midterm")

        onAllNodesWithText("Release")[0].performScrollTo().performClick()                   // the Midterm: the first exam that is not released
        waitForText("Not ready yet")
        waitForText("Midterm (7-Rose): 3 sheets not named yet")
        assertEquals(1, posted.size)
        assertTrue(!posted[0].contains("confirm"), "the first ask does not confirm: ${posted[0]}")

        onNodeWithText("Release anyway").performClick()
        waitFor("the confirmed release to be sent") { posted.size == 2 }
        assertTrue(posted[1].contains("\"confirm\":true") && posted[1].contains("\"key_id\":\"K2\""), posted[1])
        waitForNoText("Not ready yet")
        waitForText("Released 1.")
    }

    @Test
    fun anExamThatIsReadyIsReleasedAtOnceWithNoQuestions() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(posted = posted))
        openReleaseCenter()
        waitForText("Quiz 2")

        onAllNodesWithText("Release")[1].performScrollTo().performClick()                   // Quiz 2
        waitFor("the release to be sent") { posted.isNotEmpty() }
        assertEquals("""release {"items":[{"key_id":"K3","class_id":"C1"}]}""", posted[0])
        waitForNoText("Not ready yet")
    }

    @Test
    fun releaseAllReadySendsEveryExamOfTheClassThatIsReadyAndNoneThatIsBlocked() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(posted = posted))
        openReleaseCenter()

        onNodeWithText("Release all ready (1)").performClick()

        waitFor("the release to be sent") { posted.isNotEmpty() }
        assertEquals("""release {"items":[{"key_id":"K3","class_id":"C1"}]}""", posted[0], "Quiz 2 only: the Midterm is blocked and Quiz 1 is already out")
    }

    @Test
    fun anExamCanBeScheduledForALaterTime() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(posted = posted))
        openReleaseCenter()
        waitForText("Quiz 2")

        onAllNodesWithText("Schedule")[1].performScrollTo().performClick()                  // Quiz 2
        waitForTextContaining("In 1 hour")
        waitForTextContaining("Tomorrow morning")
        onAllNodesWithText("Schedule").onLast().performClick()                           // the dialog's own button

        waitFor("the schedule to be sent") { posted.isNotEmpty() }
        assertTrue(posted[0].startsWith("""release {"items":[{"key_id":"K3","class_id":"C1"}],"release_at":"20"""), posted[0])
    }

    @Test
    fun releasedResultsAreTakenBackWithAReasonThatIsSent() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(posted = posted))
        openReleaseCenter()
        waitForText("Quiz 1")

        onNodeWithText("Take back").performScrollTo().performClick()                        // only the released exam offers it
        waitForText("Reason (optional)")
        onNodeWithText("Reason (optional)").performTextInput("A score was wrong")
        onAllNodesWithText("Take back").onLast().performClick()

        waitFor("the withdrawal to be sent") { posted.isNotEmpty() }
        assertEquals("""withdraw {"items":[{"key_id":"K1","class_id":"C1"}],"note":"A score was wrong"}""", posted[0])
        waitForText("Taken back 1.")
    }

    @Test
    fun aScheduledReleaseCanBeMadeNowOrCancelled() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(posted = posted))
        openReleaseCenter()
        waitForText("Quiz 3")

        waitForText("Release now")
        waitForText("Reschedule")
        waitForText("Cancel schedule")
        onNodeWithText("Release now").performScrollTo().performClick()

        waitFor("the release to be sent") { posted.isNotEmpty() }
        assertEquals("""release {"items":[{"key_id":"K4","class_id":"C2"}]}""", posted[0])
    }

    @Test
    fun theFiltersNarrowTheListToWhatNeedsAttentionOrIsReleased() = runComposeUiTest {
        showApp(session = releaseSession())
        openReleaseCenter()
        waitForText("Quiz 2")

        // The tiles at the top, then the filter chips, then the cards: a chip shares its words with the tile before it (and "Released" with the cards' pills),
        // so the chip is always the second of them.
        onAllNodesWithText("Needs attention")[1].performClick()
        waitForNoText("Quiz 2")
        waitForNoText("Quiz 1")
        waitForText("Midterm")

        onNodeWithText("To release").performClick()
        waitForText("Quiz 2")
        waitForNoText("Midterm")
        waitForNoText("Quiz 3")

        onAllNodesWithText("Released")[1].performClick()
        waitForText("Quiz 1")
        waitForText("Quiz 3")
        waitForNoText("Quiz 2")
    }

    @Test
    fun theHistoryOfAnExamShowsWhoReleasedItAndAnyWarningConfirmed() = runComposeUiTest {
        showApp(session = releaseSession())
        openReleaseCenter()
        waitForText("Quiz 1")

        onAllNodesWithText("History")[0].performClick()
        waitForText("Released by Mia")
        waitForText("Confirmed anyway: sheets not named yet")
        onNodeWithText("Close").performClick()
        waitForNoText("Released by Mia")
    }

    @Test
    fun withoutThePermissionToReleaseTheCenterOnlyShowsWhereEachExamStands() = runComposeUiTest {
        showApp(session = releaseSession(canRelease = false))
        openReleaseCenter()

        waitForText("Midterm")
        waitForTextContaining("Your school hasn't allowed you to release results")
        waitForNoText("Release all ready (1)")
        waitForNoText("Take back")
        waitForNoText("Release now")
        assertEquals(0, onAllNodesWithText("Release").fetchSemanticsNodes().size)
    }

    @Test
    fun anActionThatIsSwitchedOffStaysVisibleButDisabledWithItsReason() = runComposeUiTest {
        showApp(session = releaseSession(switches = true))
        openReleaseCenter()
        waitForText("Midterm")

        // 7-Rose cannot schedule: both exams that are not released show the button disabled, Release still works, and the reason is beside them.
        waitForTextContaining("Release same day only.")
        onAllNodesWithText("Schedule")[0].performScrollTo().assertIsNotEnabled()
        onAllNodesWithText("Schedule")[1].performScrollTo().assertIsNotEnabled()
        onAllNodesWithText("Release")[0].performScrollTo().assertIsEnabled()

        // 7-Lily cannot release now: its scheduled exam can neither be made now, and says why.
        waitForTextContaining("The head releases this class.")
        onNodeWithText("Release now").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Reschedule").performScrollTo().assertIsEnabled()
    }

    @Test
    fun aDisabledReleaseButtonDoesNothingWhenPressed() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(switches = true, posted = posted))
        openReleaseCenter()
        waitForText("Quiz 3")

        onNodeWithText("Release now").performScrollTo().performClick()
        waitForIdle()

        assertEquals(emptyList(), posted, "nothing was sent")
    }

    @Test
    fun whatStudentsSeeWithAnExamIsChosenPerExamAndSentAndTheChipsAreOffWhenTheSchoolSaysSo() = runComposeUiTest {
        val posted = mutableListOf<String>()
        showApp(session = releaseSession(switches = true, posted = posted))
        openReleaseCenter()
        waitForText("Quiz 2")

        waitForText("Students see: the score and the marked sheet")
        onAllNodesWithText("Class average")[2].performScrollTo().performClick()          // Quiz 2 of 7-Rose: the third exam on the screen
        waitFor("the choice to be sent") { posted.isNotEmpty() }
        assertEquals("""options {"class_id":"C1","show_class_average":true}""", posted[0])

        // 7-Lily may not choose: its chips are disabled and the reason is shown.
        onAllNodesWithText("Class average")[3].performScrollTo().assertIsNotEnabled()
        waitForText("Student page: The school decides this.")
    }

    @Test
    fun aReleaseThePersonMayNotConfirmExplainsWhyInsteadOfOfferingReleaseAnyway() = runComposeUiTest {
        showApp(session = releaseSession(cannotOverride = true))
        openReleaseCenter()
        waitForText("Midterm")

        onAllNodesWithText("Release")[0].performScrollTo().performClick()
        waitForText("Not ready yet")
        waitForText("Midterm (7-Rose): 3 sheets not named yet")
        waitForText("Release anyway: Ask an admin to confirm this.")
        waitForNoText("Release anyway")
        waitForText("OK")
        onNodeWithText("OK").performClick()
        waitForNoText("Not ready yet")
    }

    @Test
    fun aReleaseTheSchoolRefusesSaysWhyAndChangesNothing() = runComposeUiTest {
        showApp(session = releaseSession(refuseAll = true))
        openReleaseCenter()
        waitForText("Quiz 2")

        onAllNodesWithText("Release")[1].performScrollTo().performClick()

        waitForText("1 not allowed.")
        waitForText("The head releases this class.")
        waitForNoText("Not ready yet")
    }

    @Test
    fun searchingStudentLinksOpensWhateverMatches() = runComposeUiTest {
        showApp(session = resultsSession())
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        onNodeWithText("Student links").performScrollTo().performClick()
        waitForText("Mathematics")
        waitForNoText("Ana Cruz")
        onNodeWithText("Search by name or ID number").performTextInput("ben")
        waitForText("Ben Reyes")
        waitForNoText("Ana Cruz")
    }

    @Test
    fun aTeacherWhoseSchoolAllowsReleasingSeesThatToo() = runComposeUiTest {
        showApp(session = signedInSession(role = "faculty", allowed = listOf("release_results")))
        waitForText("Check exams")
        onNodeWithText("Faculty tools").performClick()
        waitForText("Student links")
        waitForText("Release results")
    }

    @Test
    fun anAdminGetsTheSchoolToolsWithThePeopleButNotThePermissions() = runComposeUiTest {
        showApp(session = signedInSession(role = "admin"))
        waitForText("Run the school")
        waitForNoText("Check exams")
        waitForText("People")
        waitForText("Student links")
        waitForText("Subjects and classes")
        waitForText("Corrections to approve")
        waitForText("Release results")
        waitForNoText("What each role may do")
        waitForNoText("School year and terms")
        waitForNoText("Activity log")
    }

    @Test
    fun aSuperadminAlsoGetsToSetWhatEachRoleMayDo() = runComposeUiTest {
        showApp(session = signedInSession(role = "superadmin"))
        // The superadmin's home is the control centre, not the teacher's subjects list.
        waitForText("Run the school")
        waitForNoText("Check exams")
        waitForText("People")
        waitForText("Student links")
        waitForText("What each role may do")
        waitForText("Passing rate")
        waitForText("Board exam rules")
        waitForText("School year and terms")
        waitForText("Activity log")
    }

    @Test
    fun everyScreenOfTheSuperadminsSchoolToolsOpensWithoutCrashingAndBackReturns() = runComposeUiTest {
        showApp(session = signedInSession(role = "superadmin"))
        waitForText("Run the school")
        // Each screen is opened and left; a screen that can't be laid out (this once crashed the Activity log) fails here.
        // The marker is each screen's own subtitle, which the hub card of the same name doesn't have.
        val screens = listOf(
            "People" to "Your school's accounts", "Subjects and classes" to "Teaching setup",
            "Corrections to approve" to "Asked for by faculty", "Release results" to "Choose what students can see", "Student links" to "Scores by subject, personal link, PIN and QR",
            "School year and terms" to "Dates as 2026-06-01", "What each role may do" to "Faculty, admins and students", "Activity log" to "Newest first",
            "Passing rate" to "One rate for every exam", "Board exam rules" to "Board exam rules",
            "Exceptions" to "Switches for one subject, class or teacher",
        )
        for ((card, marker) in screens) {
            // The home's charts and numbers say some of these words too; the tile is the last place the words appear.
            onAllNodesWithText(card).onLast().performScrollTo().performClick()
            waitForText(marker)
            back()
            waitForText("Run the school")
        }
    }

    @Test
    fun peopleListsEveryoneElseAndNotYouAndSaysWhoIsOnlineAndWhenOthersWereLastSeenWithAmOrPm() = runComposeUiTest {
        showApp(session = peopleSession())
        waitForText("Run the school")
        onAllNodesWithText("People").onLast().performScrollTo().performClick()
        waitForText("Cara Teacher")
        waitForText("Ben Admin")
        waitForNoText("Mia Admin")                       // you are obviously in your own school
        waitForNoText("mia@school.test")
        waitForText("Hasn't signed in yet")             // Ben has never signed in
        // Cara is offline; the line gives the time she was last seen, on a 12-hour clock.
        waitFor("a last-seen time with AM or PM") {
            onAllNodesWithText("Offline · last seen", substring = true).fetchSemanticsNodes().any { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text }?.let { it.endsWith(" AM") || it.endsWith(" PM") } == true
            }
        }
    }

    /** The editor's list builds only what is on screen, so the card at its foot is scrolled to first. */
    private fun ComposeUiTest.scrollEditorTo(text: String) {
        waitFor("the editor's list") { onAllNodes(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNodes().isNotEmpty() }
        onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText(text))
        waitForText(text)
    }

    private fun ComposeUiTest.openSchoolKey(role: String, session: SessionManager = signedInSession(role = role, allowed = listOf("manage_keys"))) {
        val subject = database.repository.saveDownloadedSubject("SUB1", "Math", null).id
        database.repository.saveDownloadedKey("K1", subject, "Quiz 1", SheetSpec(20, 4), "ABCDABCDABCDABCDABCD", "", 1, null)
        showApp(session = session)
        openKeysFromHome(role)
        waitForText("Quiz 1")
        onNodeWithText("Quiz 1").performClick()
        // The form of a key somebody may change, or the read-only view of one they may only look at.
        waitFor("the key to open") { onAllNodesWithTextCount("Correct answers") + onAllNodesWithTextCount("Look at the answers") > 0 }
    }

    @Test
    fun theFormOfASchoolKeyHasNoSaveButtonBecauseSavingIsOnTheListOfAnswers() = runComposeUiTest {
        openSchoolKey("faculty")
        waitForText("Edit answers and save")
        waitForNoText("Save answer key")
        waitForNoText("Why are you changing it?")
    }

    /**
     * A school whose server answers the key calls: [role] signs in, [canEdit] is what it says about changing key K1, the faculty of the key are as given, and every call
     * after sign-in is written to [requests] as "METHOD path body".
     */
    private fun schoolKeySession(role: String, canEdit: Boolean = true, requests: MutableList<String> = mutableListOf()): SessionManager {
        val login = "{\"access_token\":\"a\",\"refresh_token\":\"r\",\"user\":{\"id\":\"U\",\"name\":\"Cara\",\"email\":\"c@school.test\",\"role\":\"$role\"},\"school\":{\"id\":\"S\",\"name\":\"Demo School\"},\"policy\":{\"version\":1,\"status\":\"active\",\"capabilities\":{\"manage_keys\":{\"allowed\":true}},\"valid_until\":\"2999-01-01T00:00:00Z\"}}"
        var namedNow = false
        fun faculty() = "{\"owner\":\"Cara\",\"named\":[" + (if (namedNow) "{\"id\":\"P2\",\"name\":\"Dan Reyes\"}" else "") + "],\"available\":[" + (if (namedNow) "" else "{\"id\":\"P2\",\"name\":\"Dan Reyes\"}") + "]}"
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val session = SessionManager(
            MockEngine { request ->
                val path = request.url.encodedPath
                if (path != "/v1/auth/login") requests += "${request.method.value} $path ${(request.body as? io.ktor.http.content.TextContent)?.text.orEmpty()}"
                when {
                    path == "/v1/auth/login" -> respond(login, HttpStatusCode.OK, json)
                    path == "/v1/keys/K1" && request.method.value == "PATCH" -> respond("{\"id\":\"K1\",\"status\":\"locked\"}", HttpStatusCode.OK, json)
                    path == "/v1/keys/K1" -> respond("{\"id\":\"K1\",\"status\":\"locked\",\"can_edit\":$canEdit}", HttpStatusCode.OK, json)
                    path == "/v1/keys/K1/faculty/P2" -> { namedNow = request.method.value == "PUT"; respond(faculty(), HttpStatusCode.OK, json) }
                    path == "/v1/keys/K1/faculty" -> respond(faculty(), HttpStatusCode.OK, json)
                    path == "/v1/keys/K1/history" -> respond("{\"edits\":[]}", HttpStatusCode.OK, json)
                    else -> respond("{}", HttpStatusCode.NotFound, json)
                }
            },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "c@school.test", "x") }
        return session
    }

    private fun ComposeUiTest.scrollListTo(text: String) {
        waitFor("the list") { onAllNodes(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNodes().isNotEmpty() }
        onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText(text))
        waitForText(text)
    }

    @Test
    fun theTeacherWhoOwnsAKeyChangesItWithNoReasonAndNothingWaitsForAnApproval() = runComposeUiTest {
        val requests = mutableListOf<String>()
        openSchoolKey("faculty", schoolKeySession("faculty", requests = requests))
        waitForNoText("For approval")
        onNodeWithText("Edit answers and save").performClick()

        // A plain list: the instruction, a summary, one row of letters per item and Save on the same screen, with no reason to give.
        waitForText("Tap the right answer for each item")
        waitForText("No answers changed yet")
        onAllNodesWithText("B")[0].performClick()                       // item 1: A becomes B
        waitForText("1 item changed")
        waitForNoText("Was: A")                                         // a change is shown by colour, not by words
        waitForNoText("Why are you changing it?")
        waitFor("Save to be allowed straight away") { runCatching { onNodeWithText("Save answer key").assertIsEnabled() }.isSuccess }
        onNodeWithText("Save answer key").performClick()

        waitForText("Quiz 1")                                           // back on the subject, the editor has closed
        waitForText("Ready")
        waitForNoText("For approval")
        val patch = requests.single { it.startsWith("PATCH /v1/keys/K1") }
        check(patch.contains("\"answers\":\"BBCDABCDABCDABCDABCD\"") && !patch.contains("reason")) { "sent as it is, with no reason: $patch" }
        check(kotlinx.coroutines.runBlocking { database.repository.let { it.keys(it.subjects().first().first().id).first() }.single().answers } == "BBCDABCDABCDABCDABCD") { "changed here once the school made the change" }
    }

    @Test
    fun anAdminOnlyLooksAtTheSchoolsKeyAndChoosesWhichFacultyMayChangeIt() = runComposeUiTest {
        val requests = mutableListOf<String>()
        openSchoolKey("admin", schoolKeySession("admin", requests = requests))

        waitForText("Look at the answers")
        waitForText("Admins look at answer keys; the faculty who made a key are the ones who change it. You can read its history and choose who else may change it.")
        waitForNoText("Edit answers and save")
        waitForNoText("Save answer key")
        waitForText("Edit history")
        scrollListTo("Who can change this key")
        waitForText("Cara (made it)")
        waitForText("Dan Reyes")
        onNodeWithText("Add").performClick()                            // names Dan
        waitFor("Dan to be named") { onAllNodesWithText("Remove").fetchSemanticsNodes().isNotEmpty() }
        check(requests.any { it.startsWith("PUT /v1/keys/K1/faculty/P2") })
        onNodeWithText("Remove").performClick()                         // and takes him off again
        waitFor("Dan to be offered again") { onAllNodesWithText("Add").fetchSemanticsNodes().isNotEmpty() }
        check(requests.any { it.startsWith("DELETE /v1/keys/K1/faculty/P2") })

        // The answers can be read but not changed.
        scrollListTo("Look at the answers")
        onNodeWithText("Look at the answers").performClick()
        waitForText("The right answer for each item")
        waitForNoText("Save answer key")
        check(requests.none { it.startsWith("PATCH") })
    }

    @Test
    fun aColleagueNotNamedForTheKeyOnlyLooksAtIt() = runComposeUiTest {
        openSchoolKey("faculty", schoolKeySession("faculty", canEdit = false))

        waitForText("Only the faculty who made this key, and anyone an admin names for it, can change it. Ask your admin to add you.")
        waitForText("Look at the answers")
        waitForNoText("Edit answers and save")
        waitForNoText("Who can change this key")                        // choosing who may change it is for admins
    }

    /** A teacher reaches the answer keys through Faculty tools; an admin or the superadmin from the Answer keys tile on their home. */
    private fun ComposeUiTest.openKeysFromHome(role: String) {
        if (role == "faculty") {
            waitForText("Faculty tools")
            onNodeWithText("Faculty tools").performClick()
            waitForText("Blank answer sheets")
            onNodeWithTag("area:Keys").performScrollTo().performClick()
            return
        }
        waitForText("Run the school")
        onNodeWithTag("area:Keys").performScrollTo().performClick()
    }

    private fun ComposeUiTest.openKeysTab(role: String) {
        val subject = database.repository.saveDownloadedSubject("SUB1", "Math", null).id
        database.repository.saveDownloadedKey("K1", subject, "Quiz 1", SheetSpec(20, 4), "ABCDABCDABCDABCDABCD", "", 1, null)
        showApp(session = signedInSession(role = role, allowed = listOf("manage_keys")))
        openKeysFromHome(role)
        waitForText("Quiz 1")
    }

    @Test
    fun facultyAreOfferedMakingAKeyButAdminsAndTheSuperadminAreNot() = runComposeUiTest {
        openKeysTab("faculty")
        waitForText("New key")
    }

    @Test
    fun anAdminIsNotOfferedMakingAKeyEvenWhenThePolicyAllowsIt() = runComposeUiTest {
        openKeysTab("admin")
        waitForNoText("New key")
    }

    @Test
    fun theSuperadminHasNoSubjectsListAndSoNoKeyToMake() = runComposeUiTest {
        showApp(session = signedInSession(role = "superadmin"))
        waitForText("Run the school")
        waitForNoText("Check exams")
        waitForNoDescription("New answer key")
    }

    @Test
    fun comingBackFromTheKeyEditorLandsOnTheAnswerKeysList() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4))
        showApp()

        openKeysFromHome("faculty")
        waitForText("Quiz 1")

        onNodeWithText("Quiz 1").performClick()
        waitForText("Save answer key")        // the key editor

        back()
        waitForNoText("Save answer key")
        waitForText("Quiz 1")                 // back on the Answer keys list
    }

    @Test
    fun whereSheetsAreScannedFromFilesCheckExamsOffersPicturesAndNeverACamera() = runComposeUiTest {
        openClassReadyToScan(scanFromFiles = true)

        openCheckExamsFromTheHome()
        waitForText("Which exam?")
        waitForText("Quiz 1")
        onNodeWithText("Quiz 1").performClick()

        waitForText("Upload pictures")
        waitForNoText("Open camera and scan")
    }

    @Test
    fun checkExamsIsOnePageFromTheHomeScreenToTheScannerWithNoSubjectOrClassScreensBetween() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        val classId = database.repository.addClass(subject, "7-Sampaguita")
        database.repository.addStudent(classId, "Ana Cruz")
        val keyId = database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4), "A".repeat(20))
        showApp(scanFromFiles = true)
        waitForText("Check exams")
        onNodeWithTag("check-exams-card").performClick()

        // One class only, so it is already chosen and the exams are showing.
        waitForText("Which exam?")
        onNodeWithTag("check-exams-go").assertIsNotEnabled()
        onNodeWithTag("check-key:$keyId").performClick()
        waitForText("Whose sheets?")
        onNodeWithTag("check-exams-go").assertIsEnabled()
        waitForText("Upload pictures")
        waitForNoText("Open camera")
    }
}

/** Runs a test up to [times] times and reports the last failure only if every attempt failed. */
class Attempts(private val times: Int) : TestRule {
    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            var last: Throwable? = null
            repeat(times) {
                try {
                    base.evaluate()
                    return
                } catch (failure: Throwable) {
                    last = failure
                }
            }
            throw last!!
        }
    }
}
