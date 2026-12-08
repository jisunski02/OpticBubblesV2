package dev.jaysonguillen.opticbubbles.data

import kotlin.math.floor

/**
 * How a Philippine board exam is passed, as the PRC boards set it: the examinee's weighted general average must reach
 * [generalAverage], and no part may fall below its minimum rating. Setting [partMinimum] equal to [generalAverage] makes
 * it "pass every part". Both are percents.
 */
data class BoardRule(val generalAverage: Int = DEFAULT_GENERAL_AVERAGE, val partMinimum: Int = DEFAULT_PART_MINIMUM) {
    companion object {
        const val DEFAULT_GENERAL_AVERAGE = 75
        const val DEFAULT_PART_MINIMUM = 50
    }
}

/** One part (subject) of a board exam: an answer key with a [weight] in the general average and the [minimum] rating it must reach. */
data class BoardPart(val keyId: Long, val name: String, val weight: Int, val minimum: Int, val items: Int)

enum class BoardStatus {
    PASSED,

    /** The general average is short, though every part reached its minimum. */
    FAILED_AVERAGE,

    /** The general average is reached, but a part is below its minimum. Some boards treat this as a conditional result. */
    FAILED_PART,

    /** Both: the average is short and a part is below its minimum. */
    FAILED_BOTH,

    /** Not every part has been scanned yet, so there is no result. */
    INCOMPLETE,
}

/** One examinee's rating in one part; [percent] is null while that part hasn't been scanned. */
class PartRating(val part: BoardPart, val result: ScanResult?) {
    val percent: Double? get() = result?.let { if (it.total == 0) 0.0 else it.score * 100.0 / it.total }
    val belowMinimum: Boolean get() = percent?.let { it + BoardGrading.EPSILON < part.minimum } ?: false
}

class ExamineeOutcome(
    val student: Student,
    val className: String,
    val ratings: List<PartRating>,
    /** The weighted general average over all parts; over the scanned parts only while [status] is [BoardStatus.INCOMPLETE]. */
    val average: Double?,
    val status: BoardStatus,
) {
    val missingParts: List<BoardPart> get() = ratings.filter { it.percent == null }.map { it.part }
    val failedParts: List<PartRating> get() = ratings.filter { it.belowMinimum }
}

/** How a board exam went overall. */
class BoardSummary(
    val examinees: Int,
    /** Examinees with every part scanned. */
    val complete: Int,
    val passed: Int,
    val failedAverage: Int,
    val failedPart: Int,
    val failedBoth: Int,
    val incomplete: Int,
    /** Passed out of those with a complete result, as a percent; null when nobody has one yet. */
    val passRate: Double?,
    /** The mean general average of examinees with a complete result. */
    val meanAverage: Double?,
    val parts: List<PartStat>,
)

/** How everyone did in one part. */
class PartStat(val part: BoardPart, val scanned: Int, val meanPercent: Double?, val reachedMinimum: Int) {
    val partPassRate: Double? get() = if (scanned == 0) null else reachedMinimum * 100.0 / scanned
}

object BoardGrading {
    /**
     * Each weight as a whole percent of the total, adjusted so they always add up to exactly 100 (the biggest remainders get the extra
     * points), so what is shown for a set of parts totals 100 even when the weights don't divide evenly. Display only: grading uses the weights.
     */
    fun shares(weights: List<Int>): List<Int> {
        if (weights.isEmpty()) return emptyList()
        val w = weights.map { it.coerceAtLeast(1) }
        val total = w.sum()
        val exact = w.map { it * 100.0 / total }
        val out = exact.map { it.toInt() }.toMutableList()
        val order = exact.indices.sortedByDescending { exact[it] - out[it] }
        var left = 100 - out.sum()
        var k = 0
        while (left > 0) { out[order[k % order.size]]++; left--; k++ }
        return out
    }

    /** Ratings are compared with a hair of tolerance so 74.999999 from float arithmetic can't fail a clean 75. */
    const val EPSILON = 1e-9

    /** The latest scan of each part for each examinee: a retake replaces the earlier try. */
    fun latestByStudentAndPart(results: List<ScanResult>): Map<Pair<Long, Long>, ScanResult> =
        results.filter { it.studentId != null }
            .groupBy { it.studentId!! to it.keyId }
            .mapValues { (_, rows) -> rows.maxWith(compareBy({ it.scannedAt }, { it.id })) }

    fun weightedAverage(ratings: List<PartRating>): Double? {
        val scanned = ratings.filter { it.percent != null }
        if (scanned.isEmpty()) return null
        val weights = scanned.sumOf { it.part.weight.coerceAtLeast(1) }
        return scanned.sumOf { it.part.weight.coerceAtLeast(1) * it.percent!! } / weights
    }

    fun evaluate(rule: BoardRule, student: Student, className: String, parts: List<BoardPart>, latest: Map<Pair<Long, Long>, ScanResult>): ExamineeOutcome {
        val ratings = parts.map { PartRating(it, latest[student.id to it.keyId]) }
        val average = weightedAverage(ratings)
        val complete = parts.isNotEmpty() && ratings.all { it.percent != null }
        val status = when {
            !complete -> BoardStatus.INCOMPLETE
            else -> {
                val averageOk = average!! + EPSILON >= rule.generalAverage
                val partsOk = ratings.none { it.belowMinimum }
                when {
                    averageOk && partsOk -> BoardStatus.PASSED
                    partsOk -> BoardStatus.FAILED_AVERAGE
                    averageOk -> BoardStatus.FAILED_PART
                    else -> BoardStatus.FAILED_BOTH
                }
            }
        }
        return ExamineeOutcome(student, className, ratings, average, status)
    }

    /** A what-if: the same examinee with some parts given a different rating (a score still to come, or "what if they had got 70"). */
    class Simulation(val average: Double?, val status: BoardStatus, val ratings: List<Pair<BoardPart, Double?>>) {
        fun belowMinimum(part: BoardPart): Boolean = ratings.firstOrNull { it.first.keyId == part.keyId }?.second?.let { it + EPSILON < part.minimum } ?: false
    }

    /** [overrides] maps a part's key id to a rating in percent; every other part keeps what the examinee scored. */
    fun simulate(rule: BoardRule, parts: List<BoardPart>, outcome: ExamineeOutcome, overrides: Map<Long, Double>): Simulation {
        val ratings = parts.map { part -> part to (overrides[part.keyId] ?: outcome.ratings.firstOrNull { it.part.keyId == part.keyId }?.percent) }
        val scanned = ratings.filter { it.second != null }
        val weights = scanned.sumOf { it.first.weight.coerceAtLeast(1) }
        val average = if (scanned.isEmpty()) null else scanned.sumOf { it.first.weight.coerceAtLeast(1) * it.second!! } / weights
        val complete = parts.isNotEmpty() && ratings.all { it.second != null }
        val status = when {
            !complete -> BoardStatus.INCOMPLETE
            else -> {
                val averageOk = average!! + EPSILON >= rule.generalAverage
                val partsOk = ratings.none { (part, pct) -> pct!! + EPSILON < part.minimum }
                when {
                    averageOk && partsOk -> BoardStatus.PASSED
                    partsOk -> BoardStatus.FAILED_AVERAGE
                    averageOk -> BoardStatus.FAILED_PART
                    else -> BoardStatus.FAILED_BOTH
                }
            }
        }
        return Simulation(average, status, ratings)
    }

    /**
     * What the parts still to be scanned must average to pass: the rating (percent, weighted among those parts) that lifts the
     * general average to the rule's, but never below the highest minimum among them. Null when nothing is missing; above 100
     * means passing is no longer possible.
     */
    fun neededInMissingParts(rule: BoardRule, parts: List<BoardPart>, outcome: ExamineeOutcome): Double? =
        neededInMissingParts(rule, parts, outcome.ratings.map { it.part to it.percent })

    /** The same, from a list of ratings (a part with a null rating is still to come), so a what-if can ask it too. */
    fun neededInMissingParts(rule: BoardRule, parts: List<BoardPart>, ratings: List<Pair<BoardPart, Double?>>): Double? {
        val missing = parts.filter { part -> ratings.firstOrNull { it.first.keyId == part.keyId }?.second == null }
        if (missing.isEmpty()) return null
        val total = parts.sumOf { it.weight.coerceAtLeast(1) }
        val have = ratings.filter { it.second != null }.sumOf { it.first.weight.coerceAtLeast(1) * it.second!! }
        val missingWeight = missing.sumOf { it.weight.coerceAtLeast(1) }
        val forAverage = (rule.generalAverage * total - have) / missingWeight
        return maxOf(forAverage, missing.maxOf { it.minimum }.toDouble(), 0.0)
    }

    /** How many examinees with a complete result have a general average in each ten-point band: index 0 is 0-9.99, index 9 is 90-100. */
    fun histogram(outcomes: List<ExamineeOutcome>): IntArray {
        val bands = IntArray(10)
        for (o in outcomes) {
            val avg = o.average ?: continue
            if (o.status == BoardStatus.INCOMPLETE) continue
            bands[(avg / 10).toInt().coerceIn(0, 9)]++
        }
        return bands
    }

    /** Each batch's examinees, how many have a complete result and how many of those passed. */
    class BatchStat(val examinees: Int, val complete: Int, val passed: Int) {
        val passRate: Double? get() = if (complete == 0) null else passed * 100.0 / complete
    }

    fun byBatch(outcomes: List<ExamineeOutcome>): Map<Long, BatchStat> =
        outcomes.groupBy { it.student.classId }.mapValues { (_, rows) ->
            val complete = rows.filter { it.status != BoardStatus.INCOMPLETE }
            BatchStat(rows.size, complete.size, complete.count { it.status == BoardStatus.PASSED })
        }

    /** Everyone's outcome, best general average first among those with a complete result, then the incomplete ones by name. */
    fun outcomes(rule: BoardRule, parts: List<BoardPart>, students: List<Student>, classNames: Map<Long, String>, results: List<ScanResult>): List<ExamineeOutcome> {
        val latest = latestByStudentAndPart(results)
        return students.map { evaluate(rule, it, classNames[it.classId].orEmpty(), parts, latest) }
            .sortedWith(
                compareBy<ExamineeOutcome> { it.status == BoardStatus.INCOMPLETE }
                    .thenByDescending { it.average ?: -1.0 }
                    .thenBy { it.student.name.lowercase() },
            )
    }

    fun summarise(parts: List<BoardPart>, outcomes: List<ExamineeOutcome>): BoardSummary {
        val complete = outcomes.filter { it.status != BoardStatus.INCOMPLETE }
        val passed = complete.count { it.status == BoardStatus.PASSED }
        return BoardSummary(
            examinees = outcomes.size,
            complete = complete.size,
            passed = passed,
            failedAverage = complete.count { it.status == BoardStatus.FAILED_AVERAGE },
            failedPart = complete.count { it.status == BoardStatus.FAILED_PART },
            failedBoth = complete.count { it.status == BoardStatus.FAILED_BOTH },
            incomplete = outcomes.size - complete.size,
            passRate = if (complete.isEmpty()) null else passed * 100.0 / complete.size,
            meanAverage = complete.takeIf { it.isNotEmpty() }?.map { it.average!! }?.average(),
            parts = parts.map { part ->
                val rated = outcomes.mapNotNull { o -> o.ratings.firstOrNull { it.part.keyId == part.keyId }?.percent }
                PartStat(part, rated.size, rated.takeIf { it.isNotEmpty() }?.average(), rated.count { it + EPSILON >= part.minimum })
            },
        )
    }

    /** A sentence saying why an examinee passed, failed or has no result yet, with the numbers. */
    fun explain(rule: BoardRule, o: ExamineeOutcome): String {
        val avg = format(o.average)
        return when (o.status) {
            BoardStatus.PASSED -> "General average $avg% reached the required ${rule.generalAverage}%, and every part is at or above its minimum."
            BoardStatus.FAILED_AVERAGE -> "General average $avg% is below the required ${rule.generalAverage}%."
            BoardStatus.FAILED_PART -> "General average $avg% reached ${rule.generalAverage}%, but " + belowText(o) + "."
            BoardStatus.FAILED_BOTH -> "General average $avg% is below the required ${rule.generalAverage}%, and " + belowText(o) + "."
            BoardStatus.INCOMPLETE -> "Still to scan: " + o.missingParts.joinToString(", ") { it.name } + ". The result comes once every part has a score." +
                if (o.failedParts.isNotEmpty()) " Already below the minimum: " + o.failedParts.joinToString(", ") { it.part.name } + "." else ""
        }
    }

    private fun belowText(o: ExamineeOutcome): String =
        o.failedParts.joinToString(" and ") { "${it.part.name} (${format(it.percent)}%) is below its minimum of ${it.part.minimum}%" }

    /**
     * A rating for display: two decimals, cut off rather than rounded, so 74.996 reads "74.99" and is never shown as a
     * passing 75.00 when it isn't.
     */
    fun format(percent: Double?): String {
        if (percent == null) return "—"
        val cut = floor((percent + 1e-9) * 100) / 100
        val whole = cut.toLong()
        val cents = ((cut - whole) * 100 + 0.5).toInt().coerceIn(0, 99)
        return "$whole.${cents.toString().padStart(2, '0')}"
    }
}

/**
 * A reusable starting point for a board exam: its rule and parts. [id] is 0 for the built-in definitions below, which are
 * copied into the database the first time the app runs; after that presets are the database's and can be edited.
 */
data class BoardPreset(val id: Long, val name: String, val note: String, val rule: BoardRule, val parts: List<Pair<String, Int>>)

/** The presets the app ships with. Weights and minimums are starting points to check against the board's current resolution. */
object BoardPresets {
    private const val CHECK = "A starting point from published rules. Confirm the weights and minimums with the board's current resolution."

    private fun preset(name: String, note: String, rule: BoardRule, parts: List<Pair<String, Int>>) = BoardPreset(0, name, note, rule, parts)

    val all: List<BoardPreset> = listOf(
        preset("General (PRC default)", "A 75% general average with no part below 50%, the usual PRC rule. $CHECK", BoardRule(75, 50), listOf("Part 1" to 1)),
        preset(
            "Teachers (LET) – Elementary", "General Education 40%, Professional Education 60%; 75% average, no part below 50%. $CHECK",
            BoardRule(75, 50), listOf("General Education" to 40, "Professional Education" to 60),
        ),
        preset(
            "Teachers (LET) – Secondary", "General Education 20%, Professional Education 40%, Specialization 40%; 75% average, no part below 50%. $CHECK",
            BoardRule(75, 50), listOf("General Education" to 20, "Professional Education" to 40, "Specialization" to 40),
        ),
        preset(
            "Nursing (NLE)", "Five Nursing Practice parts; 75% average, no part below 60%. Equal weights are assumed. $CHECK",
            BoardRule(75, 60), listOf("Nursing Practice I" to 1, "Nursing Practice II" to 1, "Nursing Practice III" to 1, "Nursing Practice IV" to 1, "Nursing Practice V" to 1),
        ),
        preset(
            "Accountancy (CPALE)", "Six subjects; 75% average, no subject below 65%. Equal weights are assumed. $CHECK",
            BoardRule(75, 65), listOf("FAR" to 1, "AFAR" to 1, "MAS" to 1, "Auditing" to 1, "Taxation" to 1, "RFBT" to 1),
        ),
        preset(
            "Criminology (CLE)", "Six areas; 75% average, no area below 60% (older sources say 50%). Equal weights are assumed. $CHECK",
            BoardRule(75, 60),
            listOf("Criminal Jurisprudence and Procedure" to 1, "Law Enforcement Administration" to 1, "Crime Detection and Investigation" to 1, "Criminalistics" to 1, "Correctional Administration" to 1, "Criminal Sociology" to 1),
        ),
    )
}
