package dev.jaysonguillen.opticbubbles.data

data class Score(val correct: Int, val total: Int, val blank: Int, val multiple: Int) {
    val wrong: Int get() = total - correct - blank - multiple
}

object Scoring {
    /** Blank and multiple-shaded items score zero; an item still [AnswerKey.UNSET] in the key never matches. */
    fun score(key: AnswerKey, detected: String): Score {
        require(detected.length == key.spec.questions) { "detected length must equal questions" }
        var correct = 0
        var blank = 0
        var multiple = 0
        for (i in detected.indices) {
            when (val d = detected[i]) {
                ScanResult.BLANK -> blank++
                ScanResult.MULTIPLE -> multiple++
                else -> if (key.accepts(i, d)) correct++
            }
        }
        return Score(correct, key.spec.questions, blank, multiple)
    }
}
