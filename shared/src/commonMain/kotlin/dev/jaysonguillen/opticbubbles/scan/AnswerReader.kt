package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.data.ScanResult

/** Turns the measured darkness of each bubble in one row into a single answer character. */
object AnswerReader {
    /** A mark lighter than this is just noise or a faint smudge; darker but not solid is "partly shaded". */
    const val DOUBT_FROM = 0.12f

    /**
     * A bubble is shaded properly only past this fraction of ink. The sheet says to shade the circle completely, so a
     * half-filled bubble, a tick, a cross or a speck is not an answer.
     */
    const val SOLID_FILL = 0.6f

    /** ...and a solid bubble must also be at least this fraction of the darkest one in the row. */
    const val RELATIVE_FILL = 0.7f

    /**
     * Reads one row. [fills] holds one 0..1 ink fraction per choice.
     *
     * - a letter: exactly one bubble is shaded solidly and nothing else in the row is marked;
     * - [ScanResult.MULTIPLE]: two or more bubbles are shaded solidly;
     * - [ScanResult.PARTIAL]: at least one bubble is marked but not solidly, whether or not another one is fully shaded.
     *   An item with a partly shaded bubble is never right;
     * - [ScanResult.BLANK]: nothing but noise.
     */
    fun read(fills: FloatArray): Char {
        val darkest = fills.max()
        if (darkest < DOUBT_FROM) return ScanResult.BLANK
        val solidFrom = maxOf(SOLID_FILL, darkest * RELATIVE_FILL)
        val solid = fills.indices.filter { fills[it] >= solidFrom }
        if (solid.size >= 2) return ScanResult.MULTIPLE
        // Anything marked beyond noise that isn't one of the solid bubbles is a partly shaded one.
        val partlyShaded = fills.indices.any { it !in solid && fills[it] >= DOUBT_FROM }
        if (solid.isEmpty() || partlyShaded) return ScanResult.PARTIAL
        return 'A' + solid.single()
    }

    /** True when a row has a partly shaded bubble: the item is read as [ScanResult.PARTIAL] and the teacher is told. */
    fun isDoubtful(fills: FloatArray): Boolean = read(fills) == ScanResult.PARTIAL
}
