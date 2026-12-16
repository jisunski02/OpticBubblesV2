package dev.jaysonguillen.opticbubbles.data

import kotlin.math.roundToInt

/** Scores as a spreadsheet file: one row per score, opens in Excel, Google Sheets and Numbers. */
object ScoreCsv {
    const val HEADER = "Student,Exam,Score,Total,Percent,Result,Date,Checked by"

    /**
     * Each row says Passed or Failed against its own exam's passing mark, or against [passingMark] if one is given. Rows are ordered by exam, then student name, then date. A sheet nobody has been named for shows as "(unassigned)".
     * Starts with a byte-order mark so Excel reads accented names correctly.
     */
    fun build(results: List<ScanResult>, passingMark: Int? = null, offsetFor: (Long) -> Long = ::localOffsetMillis): String {
        val rows = results.sortedWith(
            compareBy({ it.keyName.lowercase() }, { it.studentName?.lowercase() ?: "￿" }, { it.scannedAt }),
        )
        return buildString {
            append('﻿')
            append(HEADER).append("\r\n")
            for (r in rows) {
                append(field(r.studentName ?: "(unassigned)")).append(',')
                append(field(r.keyName)).append(',')
                append(r.score).append(',')
                append(r.total).append(',')
                append(percent(r.score, r.total)).append(',')
                append(if (Grading.passed(r.score, r.total, passingMark ?: r.passingMark)) "Passed" else "Failed").append(',')
                append(Dates.iso(r.scannedAt, offsetFor(r.scannedAt))).append(',')
                append(r.source.label).append("\r\n")
            }
        }
    }

    /** 17 of 20 -> "85.0". */
    fun percent(score: Int, total: Int): String {
        if (total == 0) return "0.0"
        val tenths = (score * 1000.0 / total).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }

    /** Fields containing a comma, quote or line break are quoted, with inner quotes doubled. */
    fun field(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value

    /** A file name for an export: "Math-Long-quiz-scores.csv". */
    fun fileName(subject: String, exam: String?): String {
        fun clean(s: String) = s.trim().replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
        return listOf(clean(subject), exam?.let(::clean)).filterNotNull().filter { it.isNotEmpty() }.joinToString("-") + "-scores.csv"
    }
}
