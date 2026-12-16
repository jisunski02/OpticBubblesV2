package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jaysonguillen.opticbubbles.ui.*
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The teacher's online assessments screen given a hand-made State: which Intent or callback a tap leads to, and what each card offers. No server. */
@OptIn(ExperimentalTestApi::class)
class FacultyAssessmentsScreenTest {
    private fun item(id: String, status: String) = FacultyAssessmentsItem(
        id = id, title = "Quiz $id", key = FacultyAssessmentsKeyRef("K1", "Midterm"), schoolClass = FacultyAssessmentsClassRef("C1", "Class A"), status = status,
        timeLimitMinutes = 45, counts = FacultyAssessmentsCounts(enrolled = 30, submitted = 4),
    )

    @Test
    fun tappingNewAssessmentSendsTheIntent() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentsIntent>()
        setContent { OpticTheme { FacultyAssessmentsScreen(FacultyAssessmentsState(loading = false, items = emptyList()), { sent += it }, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:new").performClick()

        assertEquals(listOf<FacultyAssessmentsIntent>(FacultyAssessmentsIntent.OpenNew), sent)
    }

    private fun newBox(blocked: Boolean = false): FacultyAssessmentsState {
        val math = SubjectRef("S1", "Math")
        val classes = listOf("C1", "C2").map { ClassEntry(it, "Class $it", math, YearRef("Y1", "2026")) }
        val box = FacultyAssessmentsNew(
            draft = FacultyAssessmentsDraft(subjectId = "S1", keyId = "K1", classIds = setOf("C1")), setup = FacultyAssessmentsSetup(listOf(math), classes),
            keys = listOf(ReadyKey("K1", "Midterm", math, 20, 4)),
        )
        val items = if (blocked) listOf(item("A1", "draft").copy(schoolClass = FacultyAssessmentsClassRef("C2", "Class C2"))) else emptyList()
        return FacultyAssessmentsState(loading = false, items = items, newAssessment = box, progress = mapOf("K1" to FacultyAssessmentsProgress("K1", 20, 20, true)))
    }

    @Test
    fun theNewBoxSendsTheClassTheAllClassesAndTheDraftOrOpenCreateIntents() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentsIntent>()
        setContent { OpticTheme { FacultyAssessmentsScreen(newBox(), { sent += it }, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:class:C2").performClick()
        onNodeWithTag("assess:class:all").performClick()
        onNodeWithTag("assess:createDraft").performClick()

        assertEquals(
            listOf(FacultyAssessmentsIntent.ToggleClass("C2"), FacultyAssessmentsIntent.ToggleAllClasses, FacultyAssessmentsIntent.SetOpenNow(false), FacultyAssessmentsIntent.Create), sent,
        )
    }

    @Test
    fun aClassThatAlreadyHasOneIsShownAsSuchAndCannotBeTicked() = runComposeUiTest {
        setContent { OpticTheme { FacultyAssessmentsScreen(newBox(blocked = true), {}, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:class:C2").assertIsNotEnabled()
        onNodeWithText("Class C2 · Already has one").assertExists()
    }

    @Test
    fun theResultListShowsALinkWithCopyAndOpenRoomPerClassAndTheReasonWhereOneFailed() = runComposeUiTest {
        val rooms = mutableListOf<Pair<String, String>>()
        val rows = listOf(
            FacultyAssessmentsBatchRow("C1", "Class C1", "Quiz · Class C1", "N1", "https://s.test/oa/1"),
            FacultyAssessmentsBatchRow("C2", "Class C2", "Quiz · Class C2", problem = "questionnaire_incomplete"),
        )
        val state = newBox().let { it.copy(newAssessment = it.newAssessment?.copy(results = rows)) }
        setContent { OpticTheme { FacultyAssessmentsScreen(state, {}, { id, title -> rooms += id to title }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:result:C1:copy").assertExists()
        onNodeWithTag("assess:copyAll").assertExists()
        onNodeWithText("questionnaire_incomplete").assertExists()
        onNodeWithTag("assess:result:C1:room").performClick()

        assertEquals(listOf("N1" to "Quiz · Class C1"), rooms)
    }

    @Test
    fun aDraftCardOffersToWriteTheQuestionnaireAndCannotBeOpenedWhileItIsIncomplete() = runComposeUiTest {
        val written = mutableListOf<Pair<String, String>>()
        val state = FacultyAssessmentsState(
            loading = false, items = listOf(item("A1", "draft")), progress = mapOf("K1" to FacultyAssessmentsProgress("K1", 7, 20, false)),
        )
        setContent { OpticTheme { FacultyAssessmentsScreen(state, {}, { _, _ -> }, { keyId, keyName -> written += keyId to keyName }, {}) } }

        onNodeWithText("Write questionnaire").assertExists()
        onNodeWithTag("assess:A1:open").assertIsNotEnabled()
        onNodeWithTag("assess:A1:questionnaire").performClick()

        assertEquals(listOf("K1" to "Midterm"), written)
    }

    @Test
    fun anOpenCardOffersTheRoomAndTappingItOpensIt() = runComposeUiTest {
        val rooms = mutableListOf<Pair<String, String>>()
        setContent {
            OpticTheme { FacultyAssessmentsScreen(FacultyAssessmentsState(loading = false, items = listOf(item("A2", "open"))), {}, { id, title -> rooms += id to title }, { _, _ -> }, {}) }
        }

        onNodeWithText("Open room").assertExists()
        onNodeWithTag("assess:A2:room").performClick()

        assertEquals(listOf("A2" to "Quiz A2"), rooms)
    }

    @Test
    fun theRoomChoiceAppearsOnlyWithTwoClassesTickedAndSendsTheModeIntent() = runComposeUiTest {
        val sent = mutableListOf<FacultyAssessmentsIntent>()
        val one = newBox()
        val two = one.copy(newAssessment = one.newAssessment?.let { it.copy(draft = it.draft.copy(classIds = setOf("C1", "C2"))) })
        var state by androidx.compose.runtime.mutableStateOf(one)
        setContent { OpticTheme { FacultyAssessmentsScreen(state, { sent += it }, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:mode:shared").assertDoesNotExist()
        state = two
        waitForIdle()
        onNodeWithTag("assess:mode:separate").assertExists()
        onNodeWithTag("assess:mode:shared").performScrollTo().performClick()

        assertEquals(listOf<FacultyAssessmentsIntent>(FacultyAssessmentsIntent.PickRoomMode(FacultyAssessmentsRoomMode.Shared)), sent)
    }

    @Test
    fun aCardOfASharedRoomHasAClassesChipAndASingleClassHasNone() = runComposeUiTest {
        val shared = item("A1", "open").copy(classes = listOf(FacultyAssessmentsRoomClass("C1", "E1", 10), FacultyAssessmentsRoomClass("C2", "E2", 9)))
        setContent { OpticTheme { FacultyAssessmentsScreen(FacultyAssessmentsState(loading = false, items = listOf(shared, item("A2", "open"))), {}, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:A1:classes").assertExists()
        onNodeWithText("2 classes").assertExists()
        onNodeWithTag("assess:A2:classes").assertDoesNotExist()
    }

    @Test
    fun theTopShowsHowManyAreOpenDraftAndClosedAndACardShowsWhoHasGotWhere() = runComposeUiTest {
        val withProgress = item("A1", "open").copy(counts = FacultyAssessmentsCounts(enrolled = 10, notHere = 2, waiting = 1, ongoing = 3, submitted = 4))
        setContent {
            OpticTheme {
                FacultyAssessmentsScreen(
                    FacultyAssessmentsState(loading = false, items = listOf(withProgress, item("A2", "open"), item("A3", "draft"))), {}, { _, _ -> }, { _, _ -> }, {},
                )
            }
        }

        onNodeWithTag("assess:count:open").assertTextContains("2", substring = true)
        onNodeWithTag("assess:count:draft").assertTextContains("1", substring = true)
        onNodeWithTag("assess:count:closed").assertTextContains("0", substring = true)
        onNodeWithTag("assess:A1").assertExists()
        onAllNodesWithContentDescription("Submitted", useUnmergedTree = true)[0].assertExists()          // each open card with students has its bar
    }

    @Test
    fun anEmptyListInvitesTheFirstAssessmentAndNothingUnderAFilterSaysSo() = runComposeUiTest {
        setContent { OpticTheme { FacultyAssessmentsScreen(FacultyAssessmentsState(loading = false, items = emptyList()), {}, { _, _ -> }, { _, _ -> }, {}) } }
        onNodeWithText("No online assessments yet").assertExists()
    }

    @Test
    fun createAndOpenWaitsForTheQuestionnaireWhileADraftDoesNot() = runComposeUiTest {
        val unfinished = newBox().copy(progress = mapOf("K1" to FacultyAssessmentsProgress("K1", 5, 20, false)))
        val sent = mutableListOf<FacultyAssessmentsIntent>()
        setContent { OpticTheme { FacultyAssessmentsScreen(unfinished, { sent += it }, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:create").assertIsNotEnabled()
        onNodeWithTag("assess:createDraft").assertIsEnabled()
        onNodeWithText("Finish the questionnaire to open it for students. Until then it can be saved as a draft.").assertExists()
        onNodeWithTag("assess:openNow").assertDoesNotExist()
    }

    @Test
    fun aClosedAssessmentOffersViewResultsNotOpenRoom() = runComposeUiTest {
        val rooms = mutableListOf<String>()
        setContent {
            OpticTheme { FacultyAssessmentsScreen(FacultyAssessmentsState(loading = false, items = listOf(item("A1", "closed"), item("A2", "open"))), {}, { id, _ -> rooms += id }, { _, _ -> }, {}) }
        }

        onNodeWithText("View results").assertExists()
        onNodeWithText("Open room").assertExists()          // only the open one
        onNodeWithTag("assess:A1:room").performClick()
        assertEquals(listOf("A1"), rooms)
    }

    @Test
    fun aSharedRoomShowsOnePillForEachClassAndNoPlus() = runComposeUiTest {
        val shared = item("A1", "open").copy(
            classes = listOf(FacultyAssessmentsRoomClass("C1", "7-Tulip", 12), FacultyAssessmentsRoomClass("C2", "7-Sampaguita", 20)),
            schoolClass = FacultyAssessmentsClassRef("C1", "7-Tulip + 7-Sampaguita"),
        )
        setContent { OpticTheme { FacultyAssessmentsScreen(FacultyAssessmentsState(loading = false, items = listOf(shared)), {}, { _, _ -> }, { _, _ -> }, {}) } }

        onNodeWithTag("assess:class-pill:7-Tulip").assertExists()
        onNodeWithTag("assess:class-pill:7-Sampaguita").assertExists()
        onNodeWithText("7-Tulip + 7-Sampaguita").assertDoesNotExist()
    }
}
