package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * A dev tool, not a test: draws the marked answer sheets of the demo school with the app's own code (the printed sheet with what each student shaded, then the same
 * marks the phone and the desktop draw), so the pictures the students' web page shows are the ones the app makes. It does nothing unless OPTICBUBBLES_MARKED_IN
 * (a tab-separated list: image id, items, choices, key, also-accept, the student's answers) and OPTICBUBBLES_MARKED_OUT (a folder) are set.
 */
class DemoMarkedSheets {
    @Test
    fun drawTheDemoSheets() {
        val input = System.getenv("OPTICBUBBLES_MARKED_IN") ?: return
        val outputFolder = File(System.getenv("OPTICBUBBLES_MARKED_OUT") ?: return).also { it.mkdirs() }
        for (line in File(input).readLines().filter { it.isNotBlank() }) {
            val fields = line.split('\t')
            val imageId = fields[0]
            val spec = SheetSpec(fields[1].toInt(), fields[2].toInt())
            val keyAnswers = fields[3]
            val alsoAccept = fields[4]
            val read = fields[5]
            val layout = SheetLayout.build(spec)
            // What was shaded: a letter is one bubble, a blank or "more than one" mark is left unshaded here.
            val shaded: Map<Int, Set<Int>> = read.withIndex().filter { it.value in 'A'..'E' }.associate { (it.index + 1) to setOf(it.value - 'A') }
            val page = AnswerSheetPdf.render(layout, SheetHeader(), widthPx = 1800, shadedAnswers = shaded).single()
            val rgb = BufferedImage(page.width, page.height, BufferedImage.TYPE_INT_RGB).also { copy -> copy.createGraphics().apply { drawImage(page, 0, 0, null); dispose() } }
            val jpeg = ByteArrayOutputStream().also { ImageIO.write(rgb, "jpg", it) }.toByteArray()
            val key = AnswerKey(id = 1, subjectId = 1, name = "Demo", spec = spec, answers = keyAnswers, alsoAccept = alsoAccept)
            File(outputFolder, "$imageId.jpg").writeBytes(DesktopResultImage.render(layout, listOf(jpeg), key, read))
        }
    }
}
