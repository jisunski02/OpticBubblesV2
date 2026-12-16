package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.ui.ClassRankingIntent
import dev.jaysonguillen.opticbubbles.ui.ClassRankingScreen
import dev.jaysonguillen.opticbubbles.ui.ClassRankingState
import dev.jaysonguillen.opticbubbles.ui.HomeClassData
import dev.jaysonguillen.opticbubbles.ui.HomeRankingSize
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** One class's ranking screen, given hand-made scores: the podium, the summary, the ranking and what its chips and export send. No database. */
@OptIn(ExperimentalTestApi::class)
class ClassRankingScreenTest {
    private fun sheet(id: Long, student: Long, name: String, score: Int) = ScanResult(id, student, name, 1, "Quiz 1", score, 20, "", id)

    private val data = HomeClassData(
        1, "Science", 10, "7-Tulip", 8,
        (1..6).map { n -> sheet(n.toLong(), n.toLong(), "Student $n", 20 - n) },
    )

    /** The ranking is a lazy list: a row below the fold exists only once the list is scrolled to it. */
    private fun androidx.compose.ui.test.ComposeUiTest.showRow(tag: String) {
        onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))
        onNodeWithTag(tag).assertExists()
    }

    @Test
    fun theScreenShowsAPodiumTheSummaryAndTheRankingOfTheChosenSize() = runComposeUiTest {
        val intents = mutableListOf<ClassRankingIntent>()
        setContent { OpticTheme { ClassRankingScreen(ClassRankingState(data, HomeRankingSize.Top3), "Science", "7-Tulip", intents::add, null, { _, _ -> }, {}) } }

        onNodeWithTag("class-podium").assertExists()
        onNodeWithTag("class-summary").assertExists()
        onNodeWithText("6 of 8").assertExists()                     // students scored
        showRow("rank-row:Student 1")
        showRow("rank-row:Student 3")
        onNodeWithTag("rank-row:Student 4").assertDoesNotExist()    // the top three only
        showRow("class-rank-size:All")
        onNodeWithTag("class-rank-size:All").performClick()
        assertEquals(listOf<ClassRankingIntent>(ClassRankingIntent.PickSize(HomeRankingSize.All)), intents)
    }

    @Test
    fun allShowsEveryStudentAndExportSavesThisClassesRanking() = runComposeUiTest {
        var exported: Pair<String, String>? = null
        setContent { OpticTheme { ClassRankingScreen(ClassRankingState(data, HomeRankingSize.All), "Science", "7-Tulip", {}, { name, csv -> exported = name to csv }, { _, _ -> }, {}) } }

        showRow("rank-row:Student 6")
        showRow("class-ranking-export")
        onNodeWithTag("class-ranking-export").performClick()
        assertEquals("Science-7-Tulip-ranking.csv", exported?.first)
        assertEquals(7, exported?.second?.removePrefix("\uFEFF")?.trim()?.split("\r\n")?.size, "a header and six students")
    }

    @Test
    fun everyStudentHasAViewScoresButtonThatOpensTheirScores() = runComposeUiTest {
        val opened = mutableListOf<Pair<Long, String>>()
        setContent {
            OpticTheme { ClassRankingScreen(ClassRankingState(data, HomeRankingSize.All), "Science", "7-Tulip", {}, null, { studentId, name -> opened += studentId to name }, {}) }
        }

        showRow("view-scores:Student 2")
        onNodeWithTag("view-scores:Student 2").performClick()
        assertEquals(listOf(2L to "Student 2"), opened)
    }

    @Test
    fun aClassWithNoScoresSaysSo() = runComposeUiTest {
        setContent { OpticTheme { ClassRankingScreen(ClassRankingState(HomeClassData(1, "Science", 10, "7-Tulip", 8, emptyList())), "Science", "7-Tulip", {}, null, { _, _ -> }, {}) } }

        onNodeWithText("No scores yet").assertExists()
    }
}
