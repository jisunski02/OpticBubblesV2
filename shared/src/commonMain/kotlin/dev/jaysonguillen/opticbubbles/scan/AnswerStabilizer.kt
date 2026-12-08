package dev.jaysonguillen.opticbubbles.scan

/**
 * Keeps the live reading of each item steady. A mark near a threshold (a half-shaded bubble, a tick) can read one way in one
 * camera picture and another way in the next; shown as it comes, the green and red marks would flicker. An item's reading
 * only changes once the new reading has been seen in [hold] pictures in a row.
 */
class AnswerStabilizer(private val hold: Int = HOLD_FRAMES) {
    private var current: CharArray? = null
    private var streak = IntArray(0)

    /** Takes this picture's (averaged) ink fractions for every item and returns the steady reading, one char per item. */
    fun update(fills: List<FloatArray>): String {
        val reads = CharArray(fills.size) { AnswerReader.read(fills[it]) }
        val held = current
        if (held == null || held.size != reads.size) {
            current = reads.copyOf()
            streak = IntArray(reads.size)
            return reads.concatToString()
        }
        for (q in reads.indices) {
            if (reads[q] == held[q]) { streak[q] = 0; continue }
            streak[q]++
            if (streak[q] >= hold) { held[q] = reads[q]; streak[q] = 0 }
        }
        return held.concatToString()
    }

    /** A new sheet (or none) is in view: start from its first reading. */
    fun reset() { current = null }

    companion object {
        const val HOLD_FRAMES = 3
    }
}
