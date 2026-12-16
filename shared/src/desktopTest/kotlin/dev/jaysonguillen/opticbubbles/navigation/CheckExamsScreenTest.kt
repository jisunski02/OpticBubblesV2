package dev.jaysonguillen.opticbubbles.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.CheckExamsClass
import dev.jaysonguillen.opticbubbles.ui.CheckExamsIntent
import dev.jaysonguillen.opticbubbles.ui.CheckExamsScreen
import dev.jaysonguillen.opticbubbles.ui.CheckExamsState
import dev.jaysonguillen.opticbubbles.ui.theme.OpticTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Check exams page, given a hand-made State: what it shows at each step and which Intent a tap sends. No database. */
@OptIn(ExperimentalTestApi::class)
class CheckExamsScreenTest {
    private val science = CheckExamsClass(1, "Science", 10, "7-Tulip")
    private val math = CheckExamsClass(2, "Math", 20, "7-Rose")
    private val key = AnswerKey(5, 1, "Quiz 5", SheetSpec(20, 4), "A".repeat(20))
    private val students = listOf(Student(7, 1, "Ana Cruz", classId = 10))

    @Test
    fun withNothingChosenOnlyTheClassesShowAndTheButtonSaysToChooseOne() = runComposeUiTest {
        val intents = mutableListOf<CheckExamsIntent>()
        setContent { OpticTheme { CheckExamsScreen(CheckExamsState(classes = listOf(science, math), loaded = true), intents::add, {}) } }
        onNodeWithText("Which class?").assertExists()
        onNodeWithText("Which exam?").assertDoesNotExist()
        onNodeWithText("Choose a class first").assertExists()
        onNodeWithTag("check-exams-go").assertIsNotEnabled()
        onNodeWithTag("check-class:20").performClick()
        assertEquals(listOf<CheckExamsIntent>(CheckExamsIntent.PickClass(20)), intents)
    }

    @Test
    fun onceTheClassAndExamAreChosenTheButtonStartsAndTheSummaryNamesWhatWillBeChecked() = runComposeUiTest {
        val intents = mutableListOf<CheckExamsIntent>()
        val state = CheckExamsState(classes = listOf(science), loaded = true, classId = 10, keys = listOf(key), students = students, keyId = 5)
        setContent { OpticTheme { CheckExamsScreen(state, intents::add, {}) } }
        onNodeWithText("Whose sheets?").assertExists()
        onNodeWithTag("check-exams-summary").assertExists()
        onNodeWithTag("check-exams-go").assertIsEnabled().performClick()
        assertEquals(listOf<CheckExamsIntent>(CheckExamsIntent.Begin), intents)
    }
}
