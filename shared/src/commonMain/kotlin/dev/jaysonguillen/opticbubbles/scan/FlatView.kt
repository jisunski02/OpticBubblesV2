package dev.jaysonguillen.opticbubbles.scan

import kotlin.math.max
import kotlin.math.min

/**
 * The straightened page seen through the camera picture: a pixel of the flat page is looked up in [frame] through the
 * perspective map [h], without building the whole flat picture.
 */
internal class FlatView(private val frame: GrayImage, private val h: DoubleArray, val width: Int, val height: Int) {
    /** Brightness at flat pixel ([x], [y]); black outside the picture. */
    fun at(x: Int, y: Int): Int = at(x.toDouble(), y.toDouble())

    fun at(x: Double, y: Double): Int {
        val wd = h[6] * x + h[7] * y + h[8]
        val sx = (h[0] * x + h[1] * y + h[2]) / wd
        val sy = (h[3] * x + h[4] * y + h[5]) / wd
        if (sx < 0 || sy < 0 || sx >= frame.width - 1 || sy >= frame.height - 1) return 0
        val x0 = sx.toInt(); val y0 = sy.toInt()
        val fx = sx - x0; val fy = sy - y0
        val i = y0 * frame.width + x0
        val p00 = frame.pixels[i].toInt() and 0xFF
        val p10 = frame.pixels[i + 1].toInt() and 0xFF
        val p01 = frame.pixels[i + frame.width].toInt() and 0xFF
        val p11 = frame.pixels[i + frame.width + 1].toInt() and 0xFF
        val top = p00 + (p10 - p00) * fx
        val bottom = p01 + (p11 - p01) * fx
        return (top + (bottom - top) * fy + 0.5).toInt()
    }

    /**
     * The paper's brightness everywhere: the page sampled on a coarse grid, a wide maximum filter to look past marks,
     * then a blur. Dividing the picture by this evens out uneven lighting.
     */
    fun background(kernelPx: Int): Background {
        val f = Background.STEP
        val gw = max(1, (width + f - 1) / f)
        val gh = max(1, (height + f - 1) / f)
        val grid = GrayImage(gw, gh)
        for (j in 0 until gh) for (i in 0 until gw) {
            // Four samples per cell stand in for averaging the whole block.
            val x0 = i * f; val y0 = j * f
            val sum = at(x0 + 0.25 * f, y0 + 0.25 * f) + at(x0 + 0.75 * f, y0 + 0.25 * f) + at(x0 + 0.25 * f, y0 + 0.75 * f) + at(x0 + 0.75 * f, y0 + 0.75 * f)
            grid.pixels[j * gw + i] = (sum / 4).toByte()
        }
        val k = max(3, kernelPx / f) or 1
        return Background(ImageOps.gaussianBlur(ImageOps.dilate(grid, k), k), f)
    }
}

/** Paper brightness on a coarse grid, looked up smoothly for any pixel of the flat page. */
internal class Background(private val grid: GrayImage, private val f: Int) {
    fun at(x: Int, y: Int): Int {
        val gx = ((x + 0.5) / f - 0.5).coerceIn(0.0, (grid.width - 1).toDouble())
        val gy = ((y + 0.5) / f - 0.5).coerceIn(0.0, (grid.height - 1).toDouble())
        val x0 = gx.toInt(); val y0 = gy.toInt()
        val x1 = min(x0 + 1, grid.width - 1); val y1 = min(y0 + 1, grid.height - 1)
        val fx = gx - x0; val fy = gy - y0
        val top = grid[x0, y0] + (grid[x1, y0] - grid[x0, y0]) * fx
        val bottom = grid[x0, y1] + (grid[x1, y1] - grid[x0, y1]) * fx
        return (top + (bottom - top) * fy + 0.5).toInt()
    }

    companion object {
        const val STEP = 4

        /** Paper maps to 255, darker marks to proportionally less. */
        fun normalised(gray: Int, background: Int): Int = if (background == 0) 0 else min(255, (gray * 255 + background / 2) / background)
    }
}
