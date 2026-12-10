package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.ProgressPoint
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlinx.coroutines.flow.Flow

// One student's scores across every exam.

/** The line under the summary: which passing mark the chart's dashed line shows, and whether the exams differ. */
fun studentDetailMarkNote(points: List<ProgressPoint>, fallbackMark: Int): String {
    val marks = points.map { it.result.passingMark }.distinct().sorted()
    val latestMark = studentDetailLatestMark(points, fallbackMark)
    return if (marks.size <= 1) "Passing mark $latestMark%" else "Passing marks differ by exam (${marks.joinToString(", ") { "$it%" }}); the dashed line is the latest exam's"
}

/** Each exam has its own passing mark; the dashed line on the chart follows the latest one. */
fun studentDetailLatestMark(points: List<ProgressPoint>, fallbackMark: Int): Int = points.lastOrNull()?.result?.passingMark ?: fallbackMark

interface StudentDetailRepository {
    fun results(classId: Long): Flow<List<ScanResult>>
}

class ObserveStudentResults(private val repository: StudentDetailRepository) {
    operator fun invoke(classId: Long): Flow<List<ScanResult>> = repository.results(classId)
}

/** The student repository over the device's database. */
class StudentDetailLocalRepository(private val repository: Repository) : StudentDetailRepository {
    override fun results(classId: Long) = repository.results(classId)
}
