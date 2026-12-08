package dev.jaysonguillen.opticbubbles.data

import kotlin.math.roundToInt

/** One score of a student, set against how the whole class did on the same exam. */
data class ProgressPoint(
    val result: ScanResult,
    val percent: Int,
    val passed: Boolean,
    /** The class's average on this exam (each student's latest score counted once), or null if nobody else has one. */
    val classAverage: Int?,
) {
    /** Percentage points above (+) or below (-) the class average. */
    val versusClass: Int? get() = classAverage?.let { percent - it }
}

enum class Trend { NONE, UP, DOWN, STEADY }

/** A student's scores across exams, oldest first, with the numbers that show whether they are improving. */
data class StudentProgress(
    val points: List<ProgressPoint>,
    val averagePercent: Int,
    val passedCount: Int,
    val best: ProgressPoint?,
    val trend: Trend,
    /** Points gained or lost since the score before the latest one; 0 with fewer than two scores. */
    val change: Int,
) {
    companion object {
        /** A change smaller than this many points is "steady", not a real rise or fall. */
        const val STEADY_BAND = 3

        /** Each score passes against its own exam's mark, or against [passingMark] when one is given. */
        fun build(studentId: Long, subjectResults: List<ScanResult>, passingMark: Int? = null): StudentProgress {
            fun percent(r: ScanResult) = if (r.total == 0) 0 else (r.score * 100.0 / r.total).roundToInt()

            // The class average per exam counts each named student's latest sheet once, so a retake doesn't count twice.
            val classAverage: Map<Long, Int> = subjectResults
                .filter { it.studentId != null }
                .groupBy { it.keyId }
                .mapValues { (_, rows) ->
                    val latest = rows.groupBy { it.studentId }.map { (_, mine) -> mine.maxWith(compareBy({ it.scannedAt }, { it.id })) }
                    latest.map { percent(it).toDouble() }.average().roundToInt()
                }
            val mine = subjectResults.filter { it.studentId == studentId }.sortedWith(compareBy({ it.scannedAt }, { it.id }))
            val points = mine.map { r ->
                // "Versus class" only means something when someone else was scored on the exam.
                val others = subjectResults.any { it.keyId == r.keyId && it.studentId != null && it.studentId != studentId }
                ProgressPoint(r, percent(r), Grading.passed(r.score, r.total, passingMark ?: r.passingMark), classAverage[r.keyId]?.takeIf { others })
            }
            val change = if (points.size >= 2) points.last().percent - points[points.size - 2].percent else 0
            val trend = when {
                points.size < 2 -> Trend.NONE
                change >= STEADY_BAND -> Trend.UP
                change <= -STEADY_BAND -> Trend.DOWN
                else -> Trend.STEADY
            }
            return StudentProgress(
                points = points,
                averagePercent = if (points.isEmpty()) 0 else points.map { it.percent }.average().roundToInt(),
                passedCount = points.count { it.passed },
                best = points.maxByOrNull { it.percent },
                trend = trend,
                change = change,
            )
        }
    }
}
