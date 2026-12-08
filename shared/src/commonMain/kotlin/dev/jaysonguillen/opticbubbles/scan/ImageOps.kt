package dev.jaysonguillen.opticbubbles.scan

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** The picture-processing steps the sheet reader is built from, written in plain Kotlin so they run on every platform. */
internal object ImageOps {
    /** Each [factor] x [factor] block replaced by its average. */
    fun boxDownscale(src: GrayImage, factor: Int): GrayImage {
        if (factor <= 1) return src
        val w = max(1, src.width / factor)
        val h = max(1, src.height / factor)
        val out = GrayImage(w, h)
        val area = factor * factor
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                val base = y * factor * src.width + x * factor
                for (dy in 0 until factor) {
                    val row = base + dy * src.width
                    for (dx in 0 until factor) sum += src.pixels[row + dx].toInt() and 0xFF
                }
                out.pixels[y * w + x] = (sum / area).toByte()
            }
        }
        return out
    }

    fun resizeBilinear(src: GrayImage, w: Int, h: Int): GrayImage {
        if (w == src.width && h == src.height) return src
        val out = GrayImage(w, h)
        val sx = src.width.toDouble() / w
        val sy = src.height.toDouble() / h
        for (y in 0 until h) {
            val fy = ((y + 0.5) * sy - 0.5).coerceIn(0.0, (src.height - 1).toDouble())
            val y0 = fy.toInt(); val y1 = min(y0 + 1, src.height - 1); val wy = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5) * sx - 0.5).coerceIn(0.0, (src.width - 1).toDouble())
                val x0 = fx.toInt(); val x1 = min(x0 + 1, src.width - 1); val wx = fx - x0
                val top = src[x0, y0] * (1 - wx) + src[x1, y0] * wx
                val bottom = src[x0, y1] * (1 - wx) + src[x1, y1] * wx
                out.pixels[y * w + x] = (top * (1 - wy) + bottom * wy + 0.5).toInt().toByte()
            }
        }
        return out
    }

    /** Shrinks to [w] x [h], averaging whole blocks first so fine detail is blended rather than skipped. */
    fun resizeDown(src: GrayImage, w: Int, h: Int): GrayImage {
        val factor = min(src.width / max(1, w), src.height / max(1, h))
        return resizeBilinear(boxDownscale(src, max(1, factor)), w, h)
    }

    /** Square maximum filter, [k] wide (odd). */
    fun dilate(src: GrayImage, k: Int): GrayImage {
        val r = k / 2
        val w = src.width; val h = src.height
        val tmp = ByteArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var m = 0
                for (i in max(0, x - r)..min(w - 1, x + r)) {
                    val v = src.pixels[row + i].toInt() and 0xFF
                    if (v > m) m = v
                }
                tmp[row + x] = m.toByte()
            }
        }
        val out = GrayImage(w, h)
        for (x in 0 until w) {
            for (y in 0 until h) {
                var m = 0
                for (j in max(0, y - r)..min(h - 1, y + r)) {
                    val v = tmp[j * w + x].toInt() and 0xFF
                    if (v > m) m = v
                }
                out.pixels[y * w + x] = m.toByte()
            }
        }
        return out
    }

    /** Gaussian blur with a [k] x [k] window and the same sigma OpenCV picks for it. */
    fun gaussianBlur(src: GrayImage, k: Int): GrayImage {
        val weights = gaussianWeights(k)
        val r = k / 2
        val w = src.width; val h = src.height
        val tmp = FloatArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sum = 0f
                for (i in -r..r) sum += weights[i + r] * (src.pixels[row + (x + i).coerceIn(0, w - 1)].toInt() and 0xFF)
                tmp[row + x] = sum
            }
        }
        val out = GrayImage(w, h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0f
                for (j in -r..r) sum += weights[j + r] * tmp[(y + j).coerceIn(0, h - 1) * w + x]
                out.pixels[y * w + x] = (sum + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /** The 3 x 3 blur on a big picture, one row at a time so it needs no full-size scratch space. */
    fun blur3(src: GrayImage): GrayImage {
        val w = src.width; val h = src.height
        val wts = gaussianWeights(3)
        val out = GrayImage(w, h)
        val rows = Array(3) { FloatArray(w) }
        fun horizontal(y: Int, into: FloatArray) {
            val row = y.coerceIn(0, h - 1) * w
            for (x in 0 until w) {
                val a = src.pixels[row + max(0, x - 1)].toInt() and 0xFF
                val b = src.pixels[row + x].toInt() and 0xFF
                val c = src.pixels[row + min(w - 1, x + 1)].toInt() and 0xFF
                into[x] = wts[0] * a + wts[1] * b + wts[2] * c
            }
        }
        horizontal(-1, rows[0]); horizontal(0, rows[1]); horizontal(1, rows[2])
        var above = rows[0]; var mid = rows[1]; var below = rows[2]
        for (y in 0 until h) {
            val base = y * w
            for (x in 0 until w) out.pixels[base + x] = (wts[0] * above[x] + wts[1] * mid[x] + wts[2] * below[x] + 0.5f).toInt().coerceIn(0, 255).toByte()
            val recycled = above
            above = mid; mid = below; below = recycled
            horizontal(y + 2, below)
        }
        return out
    }

    private fun gaussianWeights(k: Int): FloatArray {
        val sigma = 0.3 * ((k - 1) * 0.5 - 1) + 0.8
        val r = k / 2
        val raw = DoubleArray(k) { exp(-((it - r) * (it - r)) / (2 * sigma * sigma)) }
        val total = raw.sum()
        return FloatArray(k) { (raw[it] / total).toFloat() }
    }

    /**
     * Divides out uneven lighting: the paper's brightness is estimated with a wide maximum filter on a quarter-size copy,
     * so paper maps to 255 and marks to proportionally less.
     */
    fun normalise(gray: GrayImage, kernelPx: Int, factor: Int = 4): GrayImage {
        val f = factor
        var small = boxDownscale(gray, f)
        val k = max(3, kernelPx / f) or 1
        small = dilate(small, k)
        small = gaussianBlur(small, k)
        val background = resizeBilinear(small, gray.width, gray.height)
        val out = GrayImage(gray.width, gray.height)
        for (i in gray.pixels.indices) {
            val b = background.pixels[i].toInt() and 0xFF
            val g = gray.pixels[i].toInt() and 0xFF
            out.pixels[i] = (if (b == 0) 0 else min(255, (g * 255 + b / 2) / b)).toByte()
        }
        return if (gray.width * gray.height > 400_000) blur3(out) else gaussianBlur(out, 3)
    }

    /** Takes [src] through the map [pageToFrame] (page pixel -> picture pixel) into a new [w] x [h] picture. */
    fun warp(src: GrayImage, pageToFrame: DoubleArray, w: Int, h: Int): GrayImage {
        val out = GrayImage(w, h)
        val h0 = pageToFrame[0]; val h1 = pageToFrame[1]; val h2 = pageToFrame[2]
        val h3 = pageToFrame[3]; val h4 = pageToFrame[4]; val h5 = pageToFrame[5]
        val h6 = pageToFrame[6]; val h7 = pageToFrame[7]; val h8 = pageToFrame[8]
        val maxX = src.width - 1; val maxY = src.height - 1
        for (y in 0 until h) {
            val rowU = h1 * y + h2; val rowV = h4 * y + h5; val rowW = h7 * y + h8
            val base = y * w
            for (x in 0 until w) {
                val wd = h6 * x + rowW
                val sx = (h0 * x + rowU) / wd
                val sy = (h3 * x + rowV) / wd
                if (sx < 0 || sy < 0 || sx >= maxX || sy >= maxY) continue   // outside the picture stays black
                val x0 = sx.toInt(); val y0 = sy.toInt()
                val fx = sx - x0; val fy = sy - y0
                val i = y0 * src.width + x0
                val p00 = src.pixels[i].toInt() and 0xFF
                val p10 = src.pixels[i + 1].toInt() and 0xFF
                val p01 = src.pixels[i + src.width].toInt() and 0xFF
                val p11 = src.pixels[i + src.width + 1].toInt() and 0xFF
                val top = p00 + (p10 - p00) * fx
                val bottom = p01 + (p11 - p01) * fx
                out.pixels[base + x] = (top + (bottom - top) * fy + 0.5).toInt().toByte()
            }
        }
        return out
    }
}
