package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import kotlin.math.max
import kotlin.math.roundToInt

/** The two small pictures kept with every scan, cut from the straightened page. */
object ScanImages {
    /** Resolution of the page picture kept with a saved score. */
    const val STORED_PX_PER_MM = 5

    /** The straightened page at [STORED_PX_PER_MM], the form the marked-up sheet is drawn on. The reader already works at that scale. */
    fun page(flattened: GrayImage, layout: SheetLayout): GrayImage {
        val w = (layout.pageWidth * STORED_PX_PER_MM).roundToInt(); val h = (layout.pageHeight * STORED_PX_PER_MM).roundToInt()
        return if (flattened.width == w && flattened.height == h) flattened else ImageOps.resizeDown(flattened, w, h)
    }

    /** The page picture's JPEG with the paper's real edges noted inside it ([PaperNote]), so the marked sheet can be cut to the paper. [encode] makes the JPEG of [page]. */
    fun pageJpeg(page: GrayImage, layout: SheetLayout, encode: (GrayImage) -> ByteArray?): ByteArray? =
        encode(page)?.let { PaperNote.embed(it, PaperTrim.bounds(page, layout)) }

    /**
     * The sheet's Name line, cut from the page with the lighting evened out. The teacher reads the handwriting from it later
     * to say whose sheet this is. Null if the page picture doesn't reach that far.
     */
    fun nameLine(flattened: GrayImage): GrayImage? {
        val s = SheetReader.PX_PER_MM
        val x = (SheetLayout.NAME_X * s).roundToInt(); val y = (SheetLayout.NAME_Y * s).roundToInt()
        val w = (SheetLayout.NAME_WIDTH * s).roundToInt(); val h = (SheetLayout.NAME_HEIGHT * s).roundToInt()
        if (x < 0 || y < 0 || x + w > flattened.width || y + h > flattened.height) return null
        val crop = GrayImage(w, h)
        for (row in 0 until h) flattened.pixels.copyInto(crop.pixels, row * w, (y + row) * flattened.width + x, (y + row) * flattened.width + x + w)
        return ImageOps.normalise(crop, kernelPx = max(3, (7.5 * s).roundToInt()))
    }
}
