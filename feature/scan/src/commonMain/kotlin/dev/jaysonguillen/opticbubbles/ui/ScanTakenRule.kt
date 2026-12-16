package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Dates
import dev.jaysonguillen.opticbubbles.data.ScanResult

// One score per student per exam, however it was made (camera, picture, online assessment): no retakes for now.

/** True when the student already has a score for the exam, so a second one must not be made. [existing] is their latest score for it, if any. */
fun scanStudentAlreadyHasScore(existing: ScanResult?): Boolean = existing != null

/** "Online · Dec 9": how and when the score was made. [fromFiles] says a camera scan is a "Scan" (a computer has no camera). */
fun scanTakenWhere(existing: ScanResult, fromFiles: Boolean, offsetMillis: Long? = null): String {
    val day = if (offsetMillis == null) Dates.shortDay(existing.scannedAt) else Dates.shortDay(existing.scannedAt, offsetMillis)
    return "${scanSourceChipText(existing.source, fromFiles)} · $day"
}

/** The short line on a student who cannot be picked: "Taken · Online · Dec 9". */
fun scanTakenBadge(existing: ScanResult, fromFiles: Boolean, offsetMillis: Long? = null): String = "Taken · ${scanTakenWhere(existing, fromFiles, offsetMillis)}"

/** The sentence shown where a student is refused: "Ana Cruz already has a score for this exam (Online, Dec 9). A student can only take an exam once." */
fun scanTakenLine(studentName: String, existing: ScanResult, fromFiles: Boolean, offsetMillis: Long? = null): String =
    "$studentName already has a score for this exam (${scanTakenWhere(existing, fromFiles, offsetMillis).replace(" · ", ", ")}). A student can only take an exam once."

/** The refusal for naming [student] on a sheet of exam [keyId], or null when they have no score for it yet. [results] are the class's scores. */
fun scanTakenRefusal(results: List<ScanResult>, keyId: Long, studentId: Long, studentName: String, fromFiles: Boolean): String? =
    latestScores(results, keyId)[studentId]?.takeIf(::scanStudentAlreadyHasScore)?.let { scanTakenLine(studentName, it, fromFiles) }

/** The one line under the student picker. */
const val SCAN_TAKEN_PICKER_NOTE = "Students who already took this exam can't be picked again."
