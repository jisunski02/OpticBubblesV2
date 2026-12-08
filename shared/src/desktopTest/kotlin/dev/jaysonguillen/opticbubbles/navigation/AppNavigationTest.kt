package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.App
import dev.jaysonguillen.opticbubbles.data.DesktopLocalDatabase
import dev.jaysonguillen.opticbubbles.di.platformModule
import dev.jaysonguillen.opticbubbles.ui.NoDataTransfer
import dev.jaysonguillen.opticbubbles.ui.ScannerScreen
import org.koin.compose.KoinApplication
import java.io.File
import java.nio.file.Files
import kotlin.test.Test

/**
 * Drives the real [App] on the desktop and checks where each tap leads and that Back returns. These pin down the
 * screen-to-screen behaviour, so the way navigation is built can change without changing what the teacher sees.
 */
@OptIn(ExperimentalTestApi::class)
class AppNavigationTest {
    // Removed when the test run ends, not after each test: a finished test's screens may still be running a last query.
    private val folder: File = Files.createTempDirectory("opticbubbles-nav").toFile().also { folder ->
        Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() })
    }
    private val database = DesktopLocalDatabase(File(folder, "nav.db"))

    private fun ComposeUiTest.showApp(startMessage: String? = null) = setContent {
        val scanner: ScannerScreen = { }
        KoinApplication(application = {
            modules(
                platformModule(
                    repository = { database.repository },
                    exporter = { _, _, _ -> },
                    previewer = { _, _ -> emptyList() },
                    scanner = scanner,
                    annotator = { _, _, _, _ -> null },
                    transfer = NoDataTransfer,
                ),
            )
        }) { App(startMessage) }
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
}
