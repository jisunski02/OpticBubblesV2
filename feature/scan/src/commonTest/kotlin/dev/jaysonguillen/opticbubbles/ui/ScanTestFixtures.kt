package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.Student
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec

/** A 20-item, 4-choice key whose answers are all A. */
internal fun scanTestKey(id: Long = 1, answers: String = "A".repeat(20)) = AnswerKey(id, 1, "Quiz $id", SheetSpec(20, 4), answers)

internal fun scanTestStudent(id: Long, name: String = "Student $id") = Student(id, 1, name, classId = 1)

internal fun scanTestResult(id: Long, studentId: Long?, keyId: Long = 1, scannedAt: Long = id, source: ScanSource = ScanSource.Camera) =
    ScanResult(id, studentId, studentId?.let { "Student $it" }, keyId, "Quiz $keyId", 10, 20, "A".repeat(20), scannedAt, source = source)
