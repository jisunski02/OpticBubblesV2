package dev.jaysonguillen.opticbubbles

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText

import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.di.AppKoin
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.network.DeviceInfo
import dev.jaysonguillen.opticbubbles.network.InMemorySessionStore
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.network.defaultHttpEngine
import dev.jaysonguillen.opticbubbles.ui.LocalScanFromFiles
import dev.jaysonguillen.opticbubbles.ui.LocalSignInPrefill
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import dev.jaysonguillen.opticbubbles.ui.SignInPrefill
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * A whole school day through the real app, against a real running server, taking a picture at every step: the superadmin looks over the school, the
 * admin releases the results and makes a student's link, and the teacher downloads her classes and scans a sheet that goes up to the school. Nobody
 * approves answer keys (the teacher who made one owns it), so the key is ready as soon as she made it. It only runs when `OPTICBUBBLES_E2E=1` (it needs
 * the server running and the demo school seeded); pictures go to `OPTICBUBBLES_E2E_OUT`, and `OPTICBUBBLES_E2E_KEY` names the answer key the teacher made.
 */
@OptIn(ExperimentalTestApi::class)
class EndToEndJourneyTest {
    private val enabled = System.getenv("OPTICBUBBLES_E2E") == "1"
    private val out = File(System.getenv("OPTICBUBBLES_E2E_OUT") ?: "build/e2e").also { it.mkdirs() }
    private val server = System.getenv("OPTICBUBBLES_SERVER") ?: "http://localhost:8080"
    private val keyName = System.getenv("OPTICBUBBLES_E2E_KEY") ?: ""

    private class Window(val session: SessionManager, val database: DesktopLocalDatabase)

    private fun ComposeUiTest.openApp(label: String, email: String, password: String): Window {
        val database = DesktopLocalDatabase(File(Files.createTempDirectory("e2e-$label").toFile().also { folder -> Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() }) }, "e2e.db"))
        val session = SessionManager(defaultHttpEngine(), InMemorySessionStore(), DeviceInfo("desktop", "e2e $label", "1"))
        setContent {
            androidx.compose.runtime.LaunchedEffect(Unit) { session.restore() }
            CompositionLocalProvider(LocalScanFromFiles provides true, LocalSignInPrefill provides SignInPrefill(server, "demo", email, password)) {
                AppKoin(platformModule({ database.repository }, { _, _, _ -> }, { _, _, _ -> emptyList() }, { }, { _, _, _, _ -> null }, NoDataTransfer, session)) { App() }
            }
        }
        return Window(session, database)
    }

    private fun ComposeUiTest.waitFor(what: String, seconds: Int = 25, condition: () -> Boolean) {
        val deadline = System.nanoTime() + seconds * 1_000_000_000L
        while (System.nanoTime() < deadline) {
            Snapshot.sendApplyNotifications()
            waitForIdle()
            if (condition()) return
            mainClock.advanceTimeByFrame()
            Thread.sleep(25)
        }
        shot("FAILED-waiting-for-$what".replace(Regex("[^A-Za-z0-9-]+"), "-"))
        throw AssertionError("Waited for $what, but the screen was:\n${onRoot().printToString(maxDepth = 14)}")
    }

    /** Waits until either condition holds; true when it was the second (the question to confirm), false when the first. */
    private fun ComposeUiTest.waitForEither(what: String, first: () -> Boolean, second: () -> Boolean): Boolean {
        var asked = false
        waitFor(what) { asked = !first() && second(); first() || asked }
        return asked
    }
    private fun ComposeUiTest.text(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.waitContains(part: String, seconds: Int = 25) = waitFor("text containing \"$part\"", seconds) { onAllNodesWithText(part, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeUiTest.waitText(text: String, seconds: Int = 25) = waitFor("\"$text\"", seconds) { text(text) }
    private fun ComposeUiTest.tap(text: String) {
        waitText(text)
        // Scroll to it when it is in a list that scrolls; a button in a dialog is simply there.
        runCatching { onNodeWithText(text).performScrollTo() }
        onNodeWithText(text).performClick()
    }
    private fun ComposeUiTest.tapIcon(description: String) { waitFor("\"$description\" button") { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }; onNodeWithContentDescription(description).performClick() }
    private fun ComposeUiTest.back() = tapIcon("Back")

    private var step = 0
    private fun ComposeUiTest.shot(name: String) {
        waitForIdle()
        step++
        val roots = onAllNodes(isRoot()).fetchSemanticsNodes().size
        // A dialog is a window of its own, with its own root; the last one is what is on top.
        val picture = (if (roots > 1) onAllNodes(isRoot())[roots - 1] else onRoot()).captureToImage()
        ImageIO.write(picture.toAwtImage(), "png", File(out, "%02d-%s.png".format(step, name)))
    }

    /** The app opens on the sign-in screen with the form filled in; pressing the button is what lets anyone in. */
    private fun ComposeUiTest.signIn() {
        shot("sign-in-screen-filled-in")
        onNodeWithText("Sign in").performClick()
        waitText("My subjects")
        shot("signed-in-home")
    }

    @Test
    fun theWholeSchoolDayInOrder() {
        if (!enabled) return
        superadminLooksOverTheSchool()
        adminReleasesAndMakesALink()
        teacherDownloadsAndScans()
    }

    /** What an admin sees under People: other admins and faculty, never the superadmin. Needs only the server and the demo school. */
    @Test
    fun anAdminDoesNotSeeTheSuperadminUnderPeople() {
        if (!enabled) return
        step = 60
        runComposeUiTest {
            openApp("admin-people", "demo-school-admin@example.test", "admin-password-2026")
            waitText("Sign in to your school to start.")
            signIn()
            tapIcon("School tools"); waitText("Admin tools")
            tap("People"); waitText("Demo Teacher")
            shot("admin-people-no-superadmin")
            check(!text("Demo School Admin")) { "the admin is listed in their own People screen" }
            check(!text("Demo Superadmin")) { "the superadmin's name is shown to an admin" }
            check(onAllNodesWithText("demo-superadmin@example.test", substring = true).fetchSemanticsNodes().isEmpty()) { "the superadmin's address is shown to an admin" }
        }
    }

    private fun superadminLooksOverTheSchool() {
        step = 0
        runComposeUiTest {
            val window = openApp("superadmin", "demo-superadmin@example.test", "demo-password-2026")
            waitText("Sign in to your school to start.")
            window.let { signIn() }
            tapIcon("School tools")
            waitText("Superadmin tools")
            shot("superadmin-school-tools")
            tap("People"); waitText("Demo Teacher"); shot("people"); back()
            tap("What each role may do"); waitText("Faculty"); shot("what-each-role-may-do"); back()
            tap("School year and terms"); waitContains("1st Semester"); shot("school-year-and-terms"); back()
            tap("Activity log"); waitFor("some activity") { text("Check that nothing was changed") }; tap("Check that nothing was changed")
            waitContains("The record is intact", 20); shot("activity-log-and-chain-check"); back()
        }
    }

    private fun adminReleasesAndMakesALink() {
        step = 20
        runComposeUiTest {
            openApp("admin", "demo-school-admin@example.test", "admin-password-2026")
            waitText("Sign in to your school to start.")
            signIn()
            tapIcon("School tools")
            waitText("Admin tools")
            shot("admin-school-tools")
            tap("Corrections to approve"); waitFor("the list") { text("Nothing is waiting for you.") || text("Approve") }; shot("corrections"); back()
            // The Release center lists every exam of every class; this key's card is found by its tag, and its own Release button is pressed.
            tap("Release results"); waitText("Mathematics · 7-Sampaguita"); shot("release-center")
            waitText(keyName)
            val thisExam = hasAnyAncestor(hasTestTag("exam:$keyName"))
            onNode(hasText("Release") and thisExam).performScrollTo().performClick()
            // An exam with sheets nobody has been named for is held back and has to be confirmed.
            if (waitForEither("the release or the question", { onAllNodes(hasText("Take back") and thisExam).fetchSemanticsNodes().isNotEmpty() }, { text("Release anyway") })) tap("Release anyway")
            waitFor("this key to show as released") { onAllNodes(hasText("Take back") and thisExam).fetchSemanticsNodes().isNotEmpty() }
            shot("results-released-to-the-class"); back()
            // Student links opens with everything closed: open Mathematics, then the class, and Ana Cruz is the first student of 7-Sampaguita.
            tap("Student links"); waitText("Mathematics"); tap("Mathematics"); waitText("7-Sampaguita")
            onAllNodes(hasText("7-Sampaguita"))[0].performScrollTo().performClick()
            waitText("Ana Cruz")
            onAllNodes(hasText("Link"))[0].performScrollTo().performClick()
            // A link that has not expired is shown and copied as it is; an expired or missing one is made again when the button is pressed.
            waitFor("the link dialog") { text("Copy link") || text("Make a link") || text("Make a new link") }
            shot("student-link-status")
            if (text("Copy link")) tap("Copy link") else if (text("Make a new link")) tap("Make a new link") else tap("Make a link")
            waitText("PIN"); waitText("Copy PIN"); waitFor("the link's expiry") { onAllNodes(hasText("Valid until", substring = true)).fetchSemanticsNodes().isNotEmpty() }; shot("student-link-pin-and-qr")
            val texts = onAllNodes(hasText("http://", substring = true)).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { part -> part.text } }
            val pin = onAllNodes(SemanticsMatcher("a six-digit PIN") { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { part -> part.text }?.matches(Regex("\\d{6}")) == true }).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { part -> part.text } }
            File(out, "student-link.txt").writeText((texts.firstOrNull() ?: "") + "\n" + (pin.firstOrNull() ?: "") + "\n")
        }
    }

    private fun teacherDownloadsAndScans() {
        step = 40
        runComposeUiTest {
            val window = openApp("faculty", "demo-teacher@example.test", "teacher-password-2026")
            waitText("Sign in to your school to start.")
            signIn()
            tapIcon("School tools"); waitText("Faculty tools"); shot("faculty-school-tools"); back()
            tapIcon("School account"); waitText("Download my classes"); shot("school-account"); tap("Download my classes")
            waitFor("the download to finish") { text("Everything is up to date.") || onAllNodesWithText("Added", substring = true).fetchSemanticsNodes().isNotEmpty() }
            shot("classes-downloaded"); back()
            waitText("Mathematics"); shot("home-with-the-schools-subjects")
            tap("Mathematics"); waitText("7-Sampaguita"); shot("subject-with-the-schools-class"); tap("7-Sampaguita"); waitText("Ana Cruz"); shot("class-with-the-schools-students")
            // The camera is a file picker on the desktop and can't be driven here, so the sheet is saved the way the scan screen saves it.
            val repository = window.database.repository
            val subject = runBlocking { repository.subjects().first().first { it.name == "Mathematics" } }
            val schoolClass = runBlocking { repository.classes(subject.id).first().first { it.name == "7-Sampaguita" } }
            val key = runBlocking { repository.keys(subject.id).first().first { it.name == keyName } }
            val ana = runBlocking { repository.students(schoolClass.id).first().first { it.name == "Ana Cruz" } }
            repository.saveResult(schoolClass.id, ana.id, key, "B" + key.answers.drop(1))
            waitFor("the scan to appear") { text("19") || text("19/20") || text("Ana Cruz") }
            shot("scanned-sheet-saved")
            waitFor("the scan to reach the school", 40) { runBlocking { repository.uploadCounts().first() }.let { it.waiting == 0 && it.failed == 0 } }
            back(); back(); tapIcon("School account")
            waitText("Sign out"); shot("account-after-the-scan-went-up")
        }
    }
}
