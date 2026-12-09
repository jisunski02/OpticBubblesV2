package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The desktop's whole sheet loop: print the PDF, read it back as a picture, mark the result. */
class DesktopSheetPipelineTest {
    private val spec = SheetSpec(20, 4)
    private val layout = SheetLayout.build(spec)

    /** What the teacher shaded: question number (from 1) -> choice index. */
    private val shaded: Map<Int, Set<Int>> = (1..spec.questions).associateWith { setOf((it * 7) % spec.choices) }
    private val shadedLetters = (1..spec.questions).map { 'A' + shaded.getValue(it).single() }.joinToString("")

    private fun printedPicture(): ByteArray {
        val page = AnswerSheetPdf.render(layout, SheetHeader(), widthPx = 1800, shadedAnswers = shaded).single()
        val jpeg = ByteArrayOutputStream().also { ImageIO.write(page.asRgb(), "jpg", it) }
        return jpeg.toByteArray()
    }

    private fun BufferedImage.asRgb(): BufferedImage = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB).also { copy ->
        copy.createGraphics().apply { drawImage(this@asRgb, 0, 0, null); dispose() }
    }

    @Test
    fun aPrintedAndShadedSheetIsReadBackAnswerForAnswer() {
        val outcome = DesktopPhotoScan.read(printedPicture(), layout)

        assertIs<DesktopPhotoScan.Outcome.Read>(outcome)
        assertEquals(shadedLetters, outcome.capture.answers)
    }

    @Test
    fun theMarkedResultShowsGreenForRightAndRedForWrongAnswers() {
        val outcome = assertIs<DesktopPhotoScan.Outcome.Read>(DesktopPhotoScan.read(printedPicture(), layout))
        // A key that agrees with the first half of the sheet and not the second.
        val answerKey = shadedLetters.mapIndexed { index, letter -> if (index < 10) letter else 'A' + ((letter - 'A' + 1) % spec.choices) }.joinToString("")
        val key = AnswerKey(id = 1, subjectId = 1, name = "Quiz", spec = spec, answers = answerKey)

        val marked = DesktopResultImage.render(layout, outcome.capture.pages, key, outcome.capture.answers, outcome.capture.doubtful)
        val image = assertNotNull(ImageIO.read(ByteArrayInputStream(marked)))

        var green = 0
        var red = 0
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val rgb = image.getRGB(x, y)
            val r = (rgb shr 16) and 0xFF; val g = (rgb shr 8) and 0xFF; val b = rgb and 0xFF
            if (g > 120 && r < 90 && b < 110) green++
            if (r > 170 && g < 80 && b < 80) red++
        }
        assertTrue(green > 200, "green marks drawn on the right answers ($green pixels)")
        assertTrue(red > 200, "red marks drawn on the wrong answers ($red pixels)")
    }

    @Test
    fun theAnnotatorHandsBackNullInsteadOfThrowingWhenAPageCannotBeDrawn() {
        val key = AnswerKey(id = 1, subjectId = 1, name = "Quiz", spec = spec, answers = "A".repeat(spec.questions))

        val marked = DesktopResultAnnotator.annotate(key, key.answers, listOf("not a jpeg".encodeToByteArray()), emptyList())

        assertEquals(null, marked)
    }
}
