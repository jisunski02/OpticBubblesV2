package dev.jaysonguillen.opticbubbles.sheet

/**
 * A row of small squares in the page footer that says what the sheet is: how many items and how many choices. The scanner
 * reads it so it can tell a teacher "this sheet is 50 items, A-D" when they chose a key for something else.
 *
 * 15 squares, left to right: a dark start square (so a sheet without a code can't read as one), 8 bits for items - 20,
 * 2 bits for choices - 3, and 4 check bits (the 10 data bits as a number, modulo 15, which catches any single misread square). A dark square is a 1; a light one is drawn as a faint outline.
 */
object SheetCode {
    const val CELLS = 15
    internal const val CELL = 3.2f
    internal const val PITCH = 4f
    internal const val Y = 279.6f
    internal const val X0 = SheetLayout.HEADER_RIGHT - CELLS * PITCH + (PITCH - CELL) / 2
    /** Plain paper just above the code, to tell how bright "light" is in this picture. */
    private const val PAPER_X = 156f
    private const val PAPER_Y = 275.6f

    private const val BLACK = 0xFF000000.toInt()
    private const val FAINT = 0xFFB5B5C0.toInt()
    private const val MUTED = 0xFF5C5C6B.toInt()

    private fun check(items: Int, choices: Int) = (((items - SheetSpec.MIN_QUESTIONS) shl 2) or (choices - SheetSpec.MIN_CHOICES)) % 15

    /** The 13 squares for [spec]: true is dark. */
    fun cells(spec: SheetSpec): List<Boolean> {
        val items = spec.questions - SheetSpec.MIN_QUESTIONS
        val choices = spec.choices - SheetSpec.MIN_CHOICES
        val c = check(spec.questions, spec.choices)
        return buildList {
            add(true)
            for (i in 7 downTo 0) add((items shr i) and 1 == 1)
            for (i in 1 downTo 0) add((choices shr i) and 1 == 1)
            for (i in 3 downTo 0) add((c shr i) and 1 == 1)
        }
    }

    fun draw(p: Painter, spec: SheetSpec) {
        p.text("${spec.summary}  ·  OpticBubbles", SheetLayout.HEADER_LEFT, Y + 3.2f, 6.5f * MM_PER_PT, false, TextAlign.LEFT, MUTED)
        cells(spec).forEachIndexed { i, dark ->
            val x = X0 + i * PITCH
            if (dark) p.fillRect(x, Y, CELL, CELL, BLACK) else p.strokeRoundRect(x, Y, CELL, CELL, 0.4f, 0.2f, FAINT)
        }
    }

    /**
     * The sheet described by the code, or null if the picture has none (a sheet printed before codes existed, or one the
     * camera can't see well enough). [mean] is the average brightness, 0..255, of a small square of the straightened page
     * centred on ([xMm], [yMm]) with half-width [halfMm].
     */
    fun read(mean: (xMm: Float, yMm: Float, halfMm: Float) -> Float): SheetSpec? {
        val paper = mean(PAPER_X, PAPER_Y, 1.5f)
        val half = CELL * 0.3f
        val means = List(CELLS) { mean(X0 + it * PITCH + CELL / 2, Y + CELL / 2, half) }
        val start = means[0]
        if (paper - start < 70f) return null
        val threshold = (paper + start) / 2
        val bits = means.map { it < threshold }
        if (!bits[0]) return null
        fun value(from: Int, count: Int) = (from until from + count).fold(0) { acc, i -> acc * 2 + if (bits[i]) 1 else 0 }
        val items = value(1, 8) + SheetSpec.MIN_QUESTIONS
        val choices = value(9, 2) + SheetSpec.MIN_CHOICES
        if (items !in SheetSpec.MIN_QUESTIONS..SheetSpec.MAX_QUESTIONS || choices !in SheetSpec.MIN_CHOICES..SheetSpec.MAX_CHOICES) return null
        if (value(11, 4) != check(items, choices)) return null
        return SheetSpec(items, choices)
    }
}
