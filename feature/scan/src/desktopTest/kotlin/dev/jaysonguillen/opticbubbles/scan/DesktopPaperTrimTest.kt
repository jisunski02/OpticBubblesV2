package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A photo of a sheet with table around the paper: the saved marked sheet is cut to the paper and still marked in the right places. */
class DesktopPaperTrimTest {
    private val spec = SheetSpec(20, 4)
    private val layout = SheetLayout.build(spec)
    private val shaded: Map<Int, Set<Int>> = (1..spec.questions).associateWith { setOf((it * 7) % spec.choices) }
    private val shadedLetters = (1..spec.questions).map { 'A' + shaded.getValue(it).single() }.joinToString("")

    /** The printed sheet, with everything below 291 mm and right of 203 mm turned into table: as if the paper ended just outside the corner squares. */
    private fun photoOnShorterPaper(): ByteArray {
        val page = AnswerSheetPdf.render(layout, SheetHeader(), widthPx = 1800, shadedAnswers = shaded).single()
        val picture = BufferedImage(page.width, page.height, BufferedImage.TYPE_INT_RGB)
        val graphics = picture.createGraphics()
        graphics.drawImage(page, 0, 0, null)
        graphics.color = Color(70, 70, 70)
        val pixelsPerMm = page.width / 210.0
        graphics.fillRect(0, (291 * pixelsPerMm).toInt(), page.width, page.height)
        graphics.fillRect((203 * pixelsPerMm).toInt(), 0, page.width, page.height)
        graphics.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(picture, "jpg", it) }.toByteArray()
    }

    @Test
    fun theMarkedSheetKeepsOnlyThePaperAndStillMarksTheRightBubbles() {
        val outcome = assertIs<DesktopPhotoScan.Outcome.Read>(DesktopPhotoScan.read(photoOnShorterPaper(), layout))
        assertTrue(outcome.capture.answers == shadedLetters, "the sheet is still read answer for answer")
        val box = assertNotNull(PaperNote.read(outcome.capture.pages[0]), "the scan notes where the paper ends")
        assertTrue(abs(box.bottom - 291 * 5) <= 5 && abs(box.right - 203 * 5) <= 5, "the box ends where the paper does: $box")

        val key = AnswerKey(id = 1, subjectId = 1, name = "Quiz", spec = spec, answers = shadedLetters)
        val marked = DesktopResultImage.render(layout, outcome.capture.pages, key, outcome.capture.answers, outcome.capture.doubtful)
        val image = assertNotNull(ImageIO.read(ByteArrayInputStream(marked)))

        assertTrue(abs(image.width - box.width) <= 2 && abs(image.height - box.height) <= 2, "the picture is the paper only: ${image.width}x${image.height} for $box")
        assertTrue(image.width < 1050 && image.height < 1485, "smaller than the whole frame")
        var green = 0
        var table = 0
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val rgb = image.getRGB(x, y)
            val r = (rgb shr 16) and 0xFF; val g = (rgb shr 8) and 0xFF; val b = rgb and 0xFF
            if (g > 120 && r < 90 && b < 110) green++
            if (r in 60..85 && g in 60..85 && b in 60..85 && x > image.width - 40) table++
        }
        assertTrue(green > 200, "the marks are drawn on the right bubbles ($green green pixels)")
        assertTrue(table < 50, "no table is left along the right edge ($table dark pixels)")
    }
}
