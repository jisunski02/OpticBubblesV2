package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import dev.jaysonguillen.opticbubbles.ui.HomeAnalytics
import dev.jaysonguillen.opticbubbles.ui.HomeExamRow
import dev.jaysonguillen.opticbubbles.ui.HomeFilter
import dev.jaysonguillen.opticbubbles.ui.SubjectsIntent
import dev.jaysonguillen.opticbubbles.ui.HomeMissingScores
import dev.jaysonguillen.opticbubbles.ui.HomeClassRanking
import dev.jaysonguillen.opticbubbles.ui.HomeClassSummary
import dev.jaysonguillen.opticbubbles.ui.HomeClassExam
import dev.jaysonguillen.opticbubbles.ui.HomeExamChoice
import dev.jaysonguillen.opticbubbles.ui.HomeRankedStudent
import dev.jaysonguillen.opticbubbles.ui.SubjectsOverview
import dev.jaysonguillen.opticbubbles.ui.SubjectsScreen
import dev.jaysonguillen.opticbubbles.ui.SubjectsState
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The faculty home, given a hand-made State: what it shows about the classes and what a tap on a class does. No database. */
@OptIn(ExperimentalTestApi::class)
class FacultyHomeScreenTest {
    private val overview = SubjectsOverview(listOf(SubjectSummary(1, "Science", "", 12, 1, 12, 1, "class")), 0, 12)
    private val analytics = HomeAnalytics(
        checked = 12, unnamedSheets = 2,
        classExams = listOf(
            HomeClassExam(1, "Science", 10, "7-Tulip", 20, "Quiz 2", 12, 6, 100), HomeClassExam(1, "Science", 10, "7-Tulip", 21, "Quiz 3", 12, 10, 200),
            HomeClassExam(2, "Math", 12, "8-Oak", 30, "Quiz 1", 10, 5, 150),
        ),
        recentExams = listOf(HomeExamRow(10, "Quiz 3", "7-Tulip", "Science", 12, 78, 83)),
        classSummaries = listOf(HomeClassSummary(1, "Science", 10, "7-Tulip", 12, 12, 78, 10), HomeClassSummary(1, "Science", 11, "7-Rose", 10, 15, 64, 5)),
        rankings = listOf(
            HomeClassRanking(
                1, "Science", 10, "7-Tulip",
                listOf(
                    HomeRankedStudent(1, "Ana Cruz", 96, 3, 3), HomeRankedStudent(2, "Ben Reyes", 91, 3, 3), HomeRankedStudent(3, "Cy Dela Cruz", 88, 2, 2),
                    HomeRankedStudent(4, "Di Lim", 80, 3, 2), HomeRankedStudent(5, "Eli Tan", 70, 3, 1),
                ),
            ),
        ),
        missingScores = listOf(HomeMissingScores(1, "Science", 10, "7-Tulip", "Quiz 3", 3)),
    )

    @Test
    fun theHomeHasNoSubjectsStudentsAndScansCountsButShowsHowTheClassesAreDoing() = runComposeUiTest {
        setContent { OpticTheme { SubjectsScreen(SubjectsState(overview = overview, analytics = analytics), {}, {}, {}, {}, {}) } }

        onNodeWithText("Subjects").assertDoesNotExist()
        onNodeWithText("Students").assertDoesNotExist()
        onNodeWithText("Scans").assertDoesNotExist()
        onNodeWithTag("home-overview").assertExists()
        onNodeWithText("68%").assertExists()          // 15 of the 22 sheets of the latest exams passed
        onNodeWithText("Failed").assertExists()
        onNodeWithText("Average").assertDoesNotExist()
        onNodeWithTag("home-attention").assertExists()
        onNodeWithTag("home-recent").assertExists()
        showCard("home-failed")
        onNodeWithTag("home-classes").assertDoesNotExist()
        showCard("home-rankings")
    }

    @Test
    fun theHomeRankingHasOnlyAViewButtonPerClassAndNoStudentListOrFilters() = runComposeUiTest {
        var viewed: Long? = null
        setContent {
            OpticTheme {
                SubjectsScreen(
                    SubjectsState(overview = overview, analytics = analytics), {}, {}, {}, {}, {},
                    onViewRanking = { ranking -> viewed = ranking.classId },
                )
            }
        }

        showCard("home-rankings")
        onNodeWithTag("home-ranking:10").assertExists()
        onNodeWithText("Science", substring = true).assertExists()
        onNodeWithText("Ana Cruz").assertDoesNotExist()          // the students are on the class's own screen
        onNodeWithTag("home-rank-size:Top3").assertDoesNotExist()
        onNodeWithTag("home-rank-size:Top10").assertDoesNotExist()
        onNodeWithTag("home-export").assertDoesNotExist()        // exporting is on each class's own screen
        onNodeWithTag("home-view:10").performClick()

        assertEquals(10L, viewed)
    }

    @Test
    fun theFilterChipsNarrowThePassFigureToASubject() = runComposeUiTest {
        var filter by mutableStateOf(HomeFilter())
        setContent {
            OpticTheme {
                SubjectsScreen(
                    SubjectsState(overview = overview, analytics = analytics, filter = filter), { intent ->
                        when (intent) {
                            is SubjectsIntent.PickSubject -> filter = HomeFilter(subjectId = intent.subjectId)
                            is SubjectsIntent.PickExam -> filter = filter.copy(exam = intent.choice)
                            else -> Unit
                        }
                    },
                    {}, {}, {}, {},
                )
            }
        }

        onNodeWithText("68%").assertExists()
        onNodeWithTag("home-filter-subject:1").performClick()
        onNodeWithText("83%").assertExists()          // Science alone: 10 of 12
        onNodeWithTag("home-filter-exam-all").performClick()
        onNodeWithText("67%").assertExists()          // every Science exam: 16 of 24
        onNodeWithTag("home-filter-exam:20").performClick()
        onAllNodesWithText("50%").assertCountEquals(2)          // Quiz 2 alone: 6 of 12 passed, 6 failed
        onNodeWithTag("home-filter-subject:2").performClick()
        onAllNodesWithText("50%").assertCountEquals(2)          // Math: 5 of 10 passed and 5 of 10 failed
        onNodeWithTag("home-filter-all").performClick()
        onNodeWithText("68%").assertExists()
    }

    /** The home is a lazy list: a card below the fold exists only once the list is scrolled to it. */
    private fun androidx.compose.ui.test.ComposeUiTest.showCard(tag: String) {
        onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))          // the first is the list itself; the filter chips scroll sideways too
        onNodeWithTag(tag).assertExists()
    }

    @Test
    fun withNothingCheckedYetTheHomeInvitesTheFirstExamAndShowsNoCharts() = runComposeUiTest {
        setContent { OpticTheme { SubjectsScreen(SubjectsState(overview = overview), {}, {}, {}, {}, {}) } }

        onNodeWithText("Nothing checked yet").assertExists()
        onNodeWithTag("home-overview").assertDoesNotExist()
    }
}
