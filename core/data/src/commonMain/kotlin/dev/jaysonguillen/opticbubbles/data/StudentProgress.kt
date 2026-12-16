package dev.jaysonguillen.opticbubbles.data

import kotlin.math.roundToInt

/** One score of a student, with where it stands among the class on the same exam. */
data class ProgressPoint(
    val result: ScanResult,
    val percent: Int,
    val passed: Boolean,
    /** The student's place on this exam among the class (1 is the best score; the same score shares a place), or null if nobody else has a score for it. */
    val rank: Int? = null,
    /** How many students have a score for this exam (each student's latest score counted once), or null with [rank]. */
    val scoredCount: Int? = null,
)

enum class Trend { NONE, UP, DOWN, STEADY }

/** A student's scores across exams, oldest first, with the numbers that show whether they are improving. */
data class StudentProgress(
    val points: List<ProgressPoint>,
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

            // Each named student's latest sheet of an exam counts once, so a retake doesn't count twice.
            val latestPerExam: Map<Long, List<ScanResult>> = subjectResults
                .filter { it.studentId != null }
                .groupBy { it.keyId }
                .mapValues { (_, rows) -> rows.groupBy { it.studentId }.map { (_, mine) -> mine.maxWith(compareBy({ it.scannedAt }, { it.id })) } }
            val mine = subjectResults.filter { it.studentId == studentId }.sortedWith(compareBy({ it.scannedAt }, { it.id }))
            val points = mine.map { r ->
                // A place only means something when someone else was scored on the exam.
                val scored = latestPerExam[r.keyId].orEmpty()
                val others = scored.any { it.studentId != studentId }
                val mark = percent(r)
                ProgressPoint(
                    r, mark, Grading.passed(r.score, r.total, passingMark ?: r.passingMark),
                    rank = if (others) 1 + scored.count { percent(it) > mark } else null, scoredCount = if (others) scored.size else null,
                )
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
                passedCount = points.count { it.passed },
                best = points.maxByOrNull { it.percent },
                trend = trend,
                change = change,
            )
        }
    }
}
