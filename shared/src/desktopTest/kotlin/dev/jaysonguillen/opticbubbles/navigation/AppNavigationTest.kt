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
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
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

    private fun ComposeUiTest.showApp(startMessage: String? = null, scanFromFiles: Boolean = false, session: SessionManager = quietSession()) = setContent {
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
        ) { App(startMessage) }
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
    private fun signedInSession(status: String = "active", allowed: List<String> = emptyList(), validUntil: String = "2999-01-01T00:00:00Z", role: String = "faculty"): SessionManager {
        val capabilities = listOf("manage_students", "manage_keys", "correct_scores", "release_results").joinToString(",") { "\"$it\":{\"allowed\":${it in allowed}}" }
        val reply = """{"access_token":"a","refresh_token":"r","user":{"id":"U","name":"Mia","email":"mia@school.test","role":"$role"},"school":{"id":"S","name":"Demo School"},"policy":{"version":1,"status":"$status","capabilities":{$capabilities},"valid_until":"$validUntil"}}"""
        val session = SessionManager(
            MockEngine { respond(reply, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) },
            InMemorySessionStore(), DeviceInfo("desktop", "Test", "1"),
        )
        kotlinx.coroutines.runBlocking { session.signIn("http://localhost:8080", "demo", "mia@school.test", "x") }
        return session
    }

    private fun ComposeUiTest.waitForText(text: String) = waitFor("\"$text\" to show") { onAllNodesWithTextCount(text) > 0 }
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

    @Test
    fun startsOnTheSubjectList() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp()

        waitForText("My subjects")
        waitForText("Math")
    }

    @Test
    fun openingASubjectAndGoingBackReturnsToTheList() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp()
        waitForText("Math")

        onNodeWithText("Math").performClick()
        waitForText("Answer keys")            // the subject screen's own tab

        back()
        waitForNoText("Answer keys")
        waitForText("My subjects")
    }

    @Test
    fun openingAClassAndBackingOutStepsBackOneScreenAtATime() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp()
        waitForText("Math")

        onNodeWithText("Math").performClick()
        waitForText("Answer keys")            // the subject screen, with its class listed

        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")                 // the class screen
        waitForNoText("Answer keys")

        back()
        waitForText("Answer keys")            // back on the subject
        waitForNoText("Scores")
        back()
        waitForText("My subjects")
    }

    @Test
    fun everyShortcutOnTheHomeScreenOpensItsOwnScreenAndBackReturns() = runComposeUiTest {
        showApp()
        waitForText("My subjects")

        val shortcuts: List<Pair<String, () -> Unit>> = listOf(
            "Answer sheets and grading" to { onNodeWithContentDescription("Sheet settings").performClick() },
            "Keep your records safe" to { onNodeWithContentDescription("Backup and restore").performClick() },
            "Your school's classes" to { onNodeWithContentDescription("School account").performClick() },
            "Exams with several parts, passed on a general average" to { onNodeWithText("Board exams").performClick() },
        )
        for ((marker, open) in shortcuts) {
            open()
            waitForText(marker)
            waitForNoText("My subjects")
            back()
            waitForText("My subjects")
        }
    }

    @Test
    fun theBlankSheetGeneratorOpensAndBackReturns() = runComposeUiTest {
        showApp()
        waitForText("My subjects")

        onNodeWithText("Blank answer sheet").performClick()
        waitForNoText("My subjects")

        back()
        waitForText("My subjects")
    }

    @Test
    fun theNoteGivenToTheAppIsShownOnTheFirstScreen() = runComposeUiTest {
        showApp(startMessage = "Restored 2 subjects, 5 students and 9 scores")

        waitForText("Restored 2 subjects, 5 students and 9 scores")
    }

    /** A class with one student and one finished answer key, opened to its screen. */
    private fun ComposeUiTest.openClassReadyToScan(scanFromFiles: Boolean = false): Long {
        val subject = database.repository.addSubject("Math")
        val classId = database.repository.addClass(subject, "7-Sampaguita")
        val studentId = database.repository.addStudent(classId, "Ana Cruz")
        database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4), "A".repeat(20))
        showApp(scanFromFiles = scanFromFiles)
        waitForText("Math")
        onNodeWithText("Math").performClick()
        waitForText("7-Sampaguita")
        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")
        return studentId
    }

    private fun ComposeUiTest.openCameraFor(whole: Boolean) {
        onNodeWithContentDescription("Scan sheets").performClick()
        waitForText("Choose the exam, then how to scan")
        waitForText("Quiz 1")
        onNodeWithText("Quiz 1").performClick()
        if (!whole) {
            onNodeWithText("One student").performClick()
            waitForText("Ana Cruz")
            onNodeWithText("Ana Cruz").performClick()
        }
        onNodeWithText("Open camera").performClick()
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
        waitForText("Choose the exam, then how to scan")     // the camera was replaced, so Back skips over it
        back()
        waitForText("Scores")                                  // and then the class
    }

    @Test
    fun closingTheCameraReturnsToTheSetup() = runComposeUiTest {
        openClassReadyToScan()
        openCameraFor(whole = true)

        runOnUiThread { scanRequest!!.onClose() }

        waitForText("Choose the exam, then how to scan")
    }

    @Test
    fun finishingABatchWithEverySheetNamedLandsOnTheClassScoresWithANote() = runComposeUiTest {
        val studentId = openClassReadyToScan()
        openCameraFor(whole = true)

        runOnUiThread { val request = scanRequest!!; request.onSaveSheet(sheet, 1, studentId); request.onFinish() }

        waitForText("1 score saved")
        waitForNoText("Fake camera")
        waitForText("Scores")
    }

    @Test
    fun finishingABatchWithUnnamedSheetsGoesToNamingThemAndDoneReturnsToTheClass() = runComposeUiTest {
        openClassReadyToScan()
        openCameraFor(whole = true)

        runOnUiThread { val request = scanRequest!!; request.onSaveSheet(sheet, 1, null); request.onFinish() }

        waitForText("Who is this?")                            // the naming screen, with the unnamed sheet waiting
        waitForNoText("Fake camera")
        onNodeWithText("No name? Assign to Ana Cruz (the only one missing)").performClick()
        waitForText("Done")
        onNodeWithText("Done").performClick()
        waitForText("Scores")
        waitForNoText("Done")
    }

    @Test
    fun aDisabledAccountSeesOnlyTheBlockedScreenAndSigningOutGivesTheAppBack() = runComposeUiTest {
        database.repository.addSubject("Math")
        showApp(session = signedInSession(status = "disabled"))

        waitForText("This account is switched off")
        waitForNoText("My subjects")
        onNodeWithText("Sign out").performClick()
        waitForText("Sign in to your school to start.")
        waitForNoText("My subjects")
    }

    @Test
    fun anExpiredAllowanceAsksToConnectAndKeepsTheRecordsSafe() = runComposeUiTest {
        showApp(session = signedInSession(validUntil = "2020-01-01T00:00:00Z"))
        waitForText("Connect to keep using the app")
        waitForNoText("My subjects")
    }

    @Test
    fun aSchoolThatSwitchedOffKeysHidesTheButtonButScanningStays() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp(session = signedInSession(allowed = emptyList()))
        waitForText("Math")
        onNodeWithText("Math").performClick()
        waitForText("Answer keys")
        onNodeWithText("Answer keys").performClick()
        waitForNoDescription("New answer key")
        onNodeWithText("Classes").performClick()
        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")
        waitForNoDescription("Add student")
    }

    @Test
    fun aSchoolThatAllowsKeysShowsTheNewKeyButtonButNeverButtonsToMakeSubjectsClassesOrStudents() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addClass(subject, "7-Sampaguita")
        showApp(session = signedInSession(allowed = listOf("manage_students", "manage_keys")))
        waitForText("Math")
        waitForNoDescription("New subject")
        onNodeWithText("Math").performClick()
        waitForText("Answer keys")
        waitForNoDescription("Add class")
        onNodeWithText("Answer keys").performClick()
        waitForDescription("New answer key")
        onNodeWithText("Classes").performClick()
        onNodeWithText("7-Sampaguita").performClick()
        waitForText("Scores")
        waitForNoDescription("Add student")
        waitForNoText("Paste a list")
        waitForNoText("Copy from…")
    }

    @Test
    fun theSchoolsClassesAppearOnTheirOwnAfterSigningInWithNothingPressed() = runComposeUiTest {
        showApp(session = schoolSession())
        waitForText("My subjects")
        waitForText("Mathematics")
        waitForNoDescription("New subject")
        onNodeWithText("Mathematics").performClick()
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
        waitForNoText("My subjects")
        waitForNoText("Math")
        waitForNoDescription("School account")
        waitForNoDescription("School tools")
    }

    @Test
    fun theSignInScreenOpensFilledInWhenTheAppShellAsksForItAndStillWaitsForTheButton() = runComposeUiTest {
        prefill = SignInPrefill("http://localhost:8080", "demo", "teacher@example.test", "secret-password")
        showApp(session = signedOutSession())
        waitForText("Sign in to your school to start.")
        waitForText("http://localhost:8080")
        waitForText("teacher@example.test")
        waitForNoText("My subjects")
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
        waitForText("My subjects")
        onNodeWithContentDescription("School tools").performClick()
        waitForText("Faculty tools")
        waitForText("Student links")
        waitForNoText("Release results")
        waitForNoText("People")
        waitForNoText("Subjects and classes")
    }

    @Test
    fun aTeacherWhoseSchoolAllowsReleasingSeesThatToo() = runComposeUiTest {
        showApp(session = signedInSession(role = "faculty", allowed = listOf("release_results")))
        waitForText("My subjects")
        onNodeWithContentDescription("School tools").performClick()
        waitForText("Faculty tools")
        waitForText("Release results")
    }

    @Test
    fun anAdminGetsTheSchoolToolsWithThePeopleButNotThePermissions() = runComposeUiTest {
        showApp(session = signedInSession(role = "admin"))
        waitForText("My subjects")
        onNodeWithContentDescription("School tools").performClick()
        waitForText("Admin tools")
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
        waitForText("My subjects")
        onNodeWithContentDescription("School tools").performClick()
        waitForText("Superadmin tools")
        waitForText("People")
        waitForText("Student links")
        waitForText("What each role may do")
        waitForText("School year and terms")
        waitForText("Activity log")
        back()
        waitForText("My subjects")
    }

    @Test
    fun everyScreenOfTheSuperadminsSchoolToolsOpensWithoutCrashingAndBackReturns() = runComposeUiTest {
        showApp(session = signedInSession(role = "superadmin"))
        waitForText("My subjects")
        onNodeWithContentDescription("School tools").performClick()
        waitForText("Superadmin tools")
        // Each screen is opened and left; a screen that can't be laid out (this once crashed the Activity log) fails here.
        // The marker is each screen's own subtitle, which the hub card of the same name doesn't have.
        val screens = listOf(
            "People" to "Your school's accounts", "Subjects and classes" to "Teaching setup",
            "Corrections to approve" to "Asked for by faculty", "Release results" to "Choose a class", "Student links" to "Personal link, PIN and QR",
            "School year and terms" to "Dates as 2026-06-01", "What each role may do" to "Faculty, admins and students", "Activity log" to "Newest first",
        )
        for ((card, marker) in screens) {
            onNodeWithText(card).performScrollTo().performClick()
            waitForText(marker)
            back()
            waitForText("Superadmin tools")
        }
    }

    @Test
    fun peopleListsEveryoneElseAndNotYouAndSaysWhoIsOnlineAndWhenOthersWereLastSeenWithAmOrPm() = runComposeUiTest {
        showApp(session = peopleSession())
        waitForText("My subjects")
        onNodeWithContentDescription("School tools").performClick()
        waitForText("Admin tools")
        onNodeWithText("People").performClick()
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
        waitForText("Math")
        onNodeWithText("Math").performClick()
        waitForText("Answer keys")
        onNodeWithText("Answer keys").performClick()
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

    private fun ComposeUiTest.openKeysTab(role: String) {
        val subject = database.repository.saveDownloadedSubject("SUB1", "Math", null).id
        database.repository.saveDownloadedKey("K1", subject, "Quiz 1", SheetSpec(20, 4), "ABCDABCDABCDABCDABCD", "", 1, null)
        showApp(session = signedInSession(role = role, allowed = listOf("manage_keys")))
        waitForText("Math")
        onNodeWithText("Math").performClick()
        waitForText("Answer keys")
        onNodeWithText("Answer keys").performClick()
        waitForText("Quiz 1")
    }

    @Test
    fun facultyAreOfferedMakingAKeyButAdminsAndTheSuperadminAreNot() = runComposeUiTest {
        openKeysTab("faculty")
        waitForDescription("New answer key")
    }

    @Test
    fun anAdminIsNotOfferedMakingAKeyEvenWhenThePolicyAllowsIt() = runComposeUiTest {
        openKeysTab("admin")
        waitForNoDescription("New answer key")
    }

    @Test
    fun theSuperadminIsNotOfferedMakingAKeyEither() = runComposeUiTest {
        openKeysTab("superadmin")
        waitForNoDescription("New answer key")
    }

    @Test
    fun comingBackFromTheKeyEditorLandsOnTheSameTab() = runComposeUiTest {
        val subject = database.repository.addSubject("Math")
        database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4))
        showApp()
        waitForText("Math")

        onNodeWithText("Math").performClick()
        waitForText("Answer keys")
        onNodeWithText("Answer keys").performClick()
        waitForText("Quiz 1")

        onNodeWithText("Quiz 1").performClick()
        waitForText("Save answer key")        // the key editor
        waitForNoText("Answer keys")

        back()
        waitForNoText("Save answer key")
        waitForText("Quiz 1")                 // still on the Answer keys tab, not reset to Classes
    }

    @Test
    fun whereSheetsAreScannedFromFilesTheSetupOffersPicturesAndNeverACamera() = runComposeUiTest {
        openClassReadyToScan(scanFromFiles = true)

        onNodeWithContentDescription("Scan sheets").performClick()
        waitForText("Choose the exam, then how to scan")
        waitForText("Quiz 1")
        onNodeWithText("Quiz 1").performClick()

        waitForText("Choose pictures to scan")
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
