package dev.jaysonguillen.opticbubbles.scan

/** A point in a picture, in pixels. */
class Pt(val x: Double, val y: Double)

/** Perspective maps between two planes, as nine numbers row by row (the last is 1). */
object Homography {
    /** The map that takes each [src] point to the matching [dst] point; four pairs, no three in a line. Null if they are degenerate. */
    fun fromPoints(src: List<Pt>, dst: List<Pt>): DoubleArray? {
        require(src.size == 4 && dst.size == 4)
        // Unknowns h0..h7 with h8 = 1:  x' = (h0 x + h1 y + h2) / (h6 x + h7 y + 1), and likewise for y'.
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = src[i].x; val y = src[i].y; val u = dst[i].x; val v = dst[i].y
            a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
            a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
        }
        for (col in 0 until 8) {
            var pivot = col
            for (r in col + 1 until 8) if (kotlin.math.abs(a[r][col]) > kotlin.math.abs(a[pivot][col])) pivot = r
            if (kotlin.math.abs(a[pivot][col]) < 1e-12) return null
            val swap = a[col]; a[col] = a[pivot]; a[pivot] = swap
            for (r in 0 until 8) {
                if (r == col) continue
                val f = a[r][col] / a[col][col]
                if (f == 0.0) continue
                for (c in col until 9) a[r][c] -= f * a[col][c]
            }
        }
        return DoubleArray(9) { if (it < 8) a[it][8] / a[it][it] else 1.0 }
    }

    /** Where [h] sends the point ([x], [y]). */
    fun map(h: DoubleArray, x: Double, y: Double): Pt {
        val w = h[6] * x + h[7] * y + h[8]
        return Pt((h[0] * x + h[1] * y + h[2]) / w, (h[3] * x + h[4] * y + h[5]) / w)
    }
}
