package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.sheet.Java2DPainter
import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.ResultMarks
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * Marks a scanned sheet: green rings on correct answers, red on wrong ones with the right answer ringed in green, and
 * the score filled into the header. The student's name is left off on purpose.
 */
object DesktopResultImage {
    /** Kept small, as on the phone, so a saved result stays light in the database. */
    private const val MAX_BYTES = 900_000
    private val QUALITIES = floatArrayOf(0.85f, 0.70f, 0.55f, 0.40f)

    /** [pages] are JPEGs of the flattened pages, in order. Pages are stacked top to bottom in the result. */
    fun render(layout: SheetLayout, pages: List<ByteArray>, key: AnswerKey, answers: String, doubtful: List<Int> = emptyList()): ByteArray {
        require(pages.size == layout.pages.size) { "expected ${layout.pages.size} page images, got ${pages.size}" }
        val drawn = pages.mapIndexed { index, jpeg -> drawPage(layout, layout.pages[index], jpeg, key, answers, doubtful) }
        return compress(if (drawn.size == 1) drawn[0] else stack(drawn))
    }

    private fun drawPage(layout: SheetLayout, page: PageLayout, jpeg: ByteArray, key: AnswerKey, answers: String, doubtful: List<Int>): BufferedImage {
        val decoded = ImageIO.read(ByteArrayInputStream(jpeg)) ?: error("page image could not be decoded")
        // Drawn on a colour copy, because the stored page picture is grayscale and the marks are not.
        val image = BufferedImage(decoded.width, decoded.height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        try {
            graphics.drawImage(decoded, 0, 0, null)
            ResultMarks.draw(Java2DPainter(graphics, image.width / layout.pageWidth), layout, page, key, answers, doubtful)
        } finally {
            graphics.dispose()
        }
        return cutToPaper(image, PaperNote.read(jpeg))
    }

    /** Keeps only the paper: what the scanner noted as the page's real edges, so nothing around the sheet is saved. */
    private fun cutToPaper(image: BufferedImage, box: PaperBox?): BufferedImage {
        if (box == null || !box.cutsInto(image.width, image.height)) return image
        val cut = BufferedImage(box.width, box.height, BufferedImage.TYPE_INT_RGB)
        val graphics = cut.createGraphics()
        try { graphics.drawImage(image, -box.left, -box.top, null) } finally { graphics.dispose() }
        return cut
    }

    private fun stack(pages: List<BufferedImage>): BufferedImage {
        val out = BufferedImage(pages.maxOf { it.width }, pages.sumOf { it.height }, BufferedImage.TYPE_INT_RGB)
        val graphics = out.createGraphics()
        try {
            var top = 0
            for (page in pages) { graphics.drawImage(page, 0, top, null); top += page.height }
        } finally {
            graphics.dispose()
        }
        return out
    }

    private fun compress(image: BufferedImage): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        var last = ByteArray(0)
        try {
            for (quality in QUALITIES) {
                val out = ByteArrayOutputStream()
                val params = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality
                }
                ImageIO.createImageOutputStream(out).use { target ->
                    writer.output = target
                    writer.write(null, IIOImage(image, null, null), params)
                }
                last = out.toByteArray()
                if (last.size <= MAX_BYTES) break
            }
        } finally {
            writer.dispose()
        }
        return last
    }
}

/** The desktop's [ResultAnnotator]: null if a sheet can't be drawn on, in which case its score is still saved. */
val DesktopResultAnnotator = ResultAnnotator { key, answers, pages, doubtful ->
    runCatching { DesktopResultImage.render(SheetLayout.build(key.spec), pages, key, answers, doubtful) }.getOrNull()
}
