package dev.jaysonguillen.opticbubbles.data

object Grading {
    /** A score passes when it reaches [passingMark] percent of the total. Whole numbers only, so 15 of 20 passes at 75. */
    fun passed(score: Int, total: Int, passingMark: Int): Boolean = total > 0 && score * 100 >= passingMark * total
}
