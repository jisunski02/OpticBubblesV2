package dev.jaysonguillen.opticbubbles.data

import kotlin.math.roundToInt

/** How the class did on one item of an exam. */
data class ItemStat(
    /** 1-based item number. */
    val number: Int,
    val key: Char,
    val correct: Int,
    /** How many students chose each letter (the key's letter included). */
    val chosen: Map<Char, Int>,
    val blank: Int,
    val multiple: Int,
    val total: Int,
    /** Further correct letters when the item takes more than one. */
    val alsoAccepted: String = "",
) {
    /** Every letter that scored on this item. */
    val acceptedLetters: String get() = key + alsoAccepted

    val percentCorrect: Int get() = if (total == 0) 0 else (correct * 100.0 / total).roundToInt()

    /** The wrong letter the most students chose, or null if nobody chose a wrong letter. */
    val commonMistake: Char? get() = chosen.filterKeys { it !in acceptedLetters }.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key
}

/** The class's results on one exam, in numbers a teacher can act on. */
data class ExamAnalysis(
    val sheets: Int,
    val averagePercent: Int,
    val passed: Int,
    val highestPercent: Int,
    val lowestPercent: Int,
    /** Sheets per 10-point band of the score: index 0 is 0–9%, index 9 is 90–100%. */
    val histogram: List<Int>,
    val items: List<ItemStat>,
) {
    val hardestFirst: List<ItemStat> get() = items.sortedWith(compareBy({ it.percentCorrect }, { it.number }))
}

object ItemAnalysis {
    /**
     * Uses each student's latest sheet on this exam (a retake replaces the earlier try), plus every sheet still
     * waiting for a name. Sheets that don't match the key's size are ignored.
     */
    fun build(key: AnswerKey, results: List<ScanResult>, passingMark: Int): ExamAnalysis {
        val usable = results.filter { it.keyId == key.id && it.answers.length == key.spec.questions }
        val byStudent = usable.filter { it.studentId != null }.groupBy { it.studentId }.map { (_, rows) -> rows.maxBy { it.scannedAt } }
        val sheets = byStudent + usable.filter { it.studentId == null }

        val percents = sheets.map { if (it.total == 0) 0 else it.score * 100 / it.total }
        val histogram = IntArray(10).also { bins -> percents.forEach { bins[minOf(9, it / 10)]++ } }.toList()

        val items = key.answers.indices.map { i ->
            val keyLetter = key.answers[i]
            val also = key.accepted(i).drop(1)
            val chosen = HashMap<Char, Int>()
            var correct = 0; var blank = 0; var multiple = 0
            for (r in sheets) {
                when (val a = r.answers[i]) {
                    ScanResult.BLANK -> blank++
                    ScanResult.MULTIPLE, ScanResult.PARTIAL -> multiple++
                    else -> { chosen[a] = (chosen[a] ?: 0) + 1; if (key.accepts(i, a)) correct++ }
                }
            }
            ItemStat(i + 1, keyLetter, correct, chosen, blank, multiple, sheets.size, also)
        }
        val fractions = sheets.map { if (it.total == 0) 0.0 else it.score.toDouble() / it.total }
        return ExamAnalysis(
            sheets = sheets.size,
            averagePercent = if (fractions.isEmpty()) 0 else (fractions.average() * 100).roundToInt(),
            passed = sheets.count { Grading.passed(it.score, it.total, passingMark) },
            highestPercent = percents.maxOrNull() ?: 0,
            lowestPercent = percents.minOrNull() ?: 0,
            histogram = histogram,
            items = items,
        )
    }
}
