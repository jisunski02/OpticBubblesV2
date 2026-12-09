package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.Painter
import dev.jaysonguillen.opticbubbles.sheet.ResultMarks
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.sheet.TextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the marked sheet draws: colour on the bubbles, and only the score as writing. */
class ResultMarksTest {
    private class RecordingPainter : Painter {
        val texts = mutableListOf<String>()
        val circles = mutableListOf<Triple<Float, Float, Int>>()
        override fun fillRect(x: Float, y: Float, w: Float, h: Float, color: Int) {}
        override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) { circles += Triple(cx, cy, color) }
        override fun strokeCircle(cx: Float, cy: Float, r: Float, width: Float, color: Int) {}
        override fun strokeLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) {}
        override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, width: Float, color: Int) {}
        override fun text(text: String, x: Float, y: Float, size: Float, bold: Boolean, align: TextAlign, color: Int) { texts += text }
    }

    private val spec = SheetSpec(20, 4)
    private val layout = SheetLayout.build(spec)
    private val page = layout.pages.first()

    /** Item 1 takes B or C, every other item takes A. */
    private val key = AnswerKey(id = 1, subjectId = 1, name = "Quiz", spec = spec, answers = "B" + "A".repeat(19), alsoAccept = "C" + ",".repeat(19), maxCorrect = 2)

    private fun draw(answers: String): RecordingPainter = RecordingPainter().also { ResultMarks.draw(it, layout, page, key, answers) }

    private fun greenAt(painter: RecordingPainter, question: Int, choiceIndex: Int): Boolean {
        val bubble = page.bubbles.first { it.question == question && it.choiceIndex == choiceIndex }
        return painter.circles.any { it.first == bubble.cx && it.second == bubble.cy && (it.third and 0x00FFFFFF) == (ResultMarks.GREEN and 0x00FFFFFF) }
    }

    @Test
    fun aWrongItemWritesNoLetterAfterItsRowOnlyTheScoreIsWritten() {
        val painter = draw("D" + "A".repeat(19))

        assertEquals(listOf("19 / 20"), painter.texts)
    }

    @Test
    fun aWrongItemTicksEveryAcceptedAnswerInGreen() {
        val painter = draw("D" + "A".repeat(19))

        assertTrue(greenAt(painter, question = 1, choiceIndex = 1), "B is a right answer")
        assertTrue(greenAt(painter, question = 1, choiceIndex = 2), "C is a right answer")
    }

    @Test
    fun eitherAcceptedAnswerOfAnItemScoresFull() {
        assertEquals(listOf("20 / 20"), draw("B" + "A".repeat(19)).texts)
        assertEquals(listOf("20 / 20"), draw("C" + "A".repeat(19)).texts)
    }

    @Test
    fun anItemThatIsRightWithOneOfTwoAnswersStillShowsBothInGreen() {
        val painter = draw("B" + "A".repeat(19))

        assertTrue(greenAt(painter, question = 1, choiceIndex = 1), "B, what the student shaded")
        assertTrue(greenAt(painter, question = 1, choiceIndex = 2), "C, the other right answer")
        assertTrue(!greenAt(painter, question = 1, choiceIndex = 0) && !greenAt(painter, question = 1, choiceIndex = 3), "and no other bubble of the item")
    }
}
