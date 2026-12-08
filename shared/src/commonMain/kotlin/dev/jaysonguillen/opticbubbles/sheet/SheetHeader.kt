package dev.jaysonguillen.opticbubbles.sheet

/**
 * What the top of a printed sheet says, set by the teacher in Settings. The Name box is always printed because the scanner
 * keeps a photo of it; the other fields can be left off.
 */
data class SheetHeader(
    val title: String = DEFAULT_TITLE,
    /** A line under the title, e.g. the school or the teacher. */
    val subtitle: String = "",
    val instructions: String = DEFAULT_INSTRUCTIONS,
    val showDate: Boolean = true,
    val showSubject: Boolean = true,
    val showScore: Boolean = true,
    /** Examples of wrong shading and then the right way to shade, at the end of the instructions strip. */
    val showGuide: Boolean = true,
    /** The A B C D heading above each column of bubbles. Off on the printed sheet by default; the in-app sheet views always show it. */
    val showLetters: Boolean = false,
) {
    /** The same header with every text cut to what the printed layout has room for. */
    fun fitted() = copy(
        title = title.trim().take(MAX_TITLE),
        subtitle = subtitle.trim().take(MAX_SUBTITLE),
        instructions = instructions.trim().take(MAX_INSTRUCTIONS),
    )

    companion object {
        const val DEFAULT_TITLE = "OpticBubbles Sheet"
        const val DEFAULT_INSTRUCTIONS = "Shade the circle completely with a dark pen or pencil. One answer per item."
        const val MAX_TITLE = 36
        const val MAX_SUBTITLE = 70
        const val MAX_INSTRUCTIONS = 130
    }
}
