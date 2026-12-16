package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.Student
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// Domain of the review screen: the score of one scan, corrected item by item, then saved.

interface ScanReviewRepository {
    fun student(studentId: Long): Flow<Student?>
    fun key(keyId: Long): Flow<AnswerKey?>
    /** The class's scores, to see whether the student already has one for the exam. */
    fun results(classId: Long): Flow<List<ScanResult>>
    fun saveScore(classId: Long, studentId: Long, key: AnswerKey, answers: String, markedImage: ByteArray?, nameImage: ByteArray?, source: ScanSource)
}

class LoadScanReviewStudent(private val repository: ScanReviewRepository) {
    suspend operator fun invoke(studentId: Long): SchoolOutcome<Student?> = scanOutcomeOf { repository.student(studentId).first() }
}

class LoadScanReviewKey(private val repository: ScanReviewRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<AnswerKey?> = scanOutcomeOf { repository.key(keyId).first() }
}

/**
 * Marks the sheet up and saves the score. A sheet that can't be drawn on still saves its score. One score per student per exam: a student who
 * already has one is refused with the sentence naming it, and nothing is saved. [fromFiles] words a camera score as "Scan" on a computer.
 */
class SaveScanScore(private val repository: ScanReviewRepository, private val annotator: ResultAnnotator, private val fromFiles: Boolean = false) {
    suspend operator fun invoke(classId: Long, student: Student, key: AnswerKey, answers: String, capture: ScanCapture): SchoolOutcome<Unit> = scanOutcomeOf {
        val studentId = student.id
        val taken = scanTakenRefusal(repository.results(classId).first(), key.id, studentId, student.name, fromFiles)
        if (taken != null) throw ScanStudentAlreadyTaken(taken)
        val markedImage = runCatching { annotator.annotate(key, answers, capture.pages, capture.doubtful) }.getOrNull()
        repository.saveScore(classId, studentId, key, answers, markedImage, capture.nameImage, capture.source)
    }
}

/** Thrown inside [SaveScanScore] so the refusal reaches the screen as a [SchoolOutcome.Failure] carrying the sentence. */
class ScanStudentAlreadyTaken(message: String) : Exception(message)

/** What one item looks like on the review list. */
enum class ScanReviewItemState { Correct, Wrong, Blank, Multiple, Partial }

fun scanReviewItemState(key: AnswerKey, answers: String, itemIndex: Int): ScanReviewItemState {
    val answer = answers[itemIndex]
    return when {
        answer == ScanResult.BLANK -> ScanReviewItemState.Blank
        answer == ScanResult.MULTIPLE -> ScanReviewItemState.Multiple
        answer == ScanResult.PARTIAL -> ScanReviewItemState.Partial
        key.accepts(itemIndex, answer) -> ScanReviewItemState.Correct
        else -> ScanReviewItemState.Wrong
    }
}

/** Tapping a letter sets the answer; tapping the chosen one again marks the item blank. */
fun toggleScanAnswer(answers: String, itemIndex: Int, letter: Char): String =
    answers.replaceRange(itemIndex, itemIndex + 1, (if (answers[itemIndex] == letter) ScanResult.BLANK else letter).toString())

/** The items the key doesn't accept in the first reading: the ones to look at. */
fun itemsToCheck(key: AnswerKey, detected: String): List<Int> = detected.indices.filter { !key.accepts(it, detected[it]) }

class ScanReviewDataRepository(private val repository: Repository) : ScanReviewRepository {
    override fun student(studentId: Long) = repository.student(studentId)
    override fun key(keyId: Long) = repository.key(keyId)
    override fun results(classId: Long) = repository.results(classId)
    override fun saveScore(classId: Long, studentId: Long, key: AnswerKey, answers: String, markedImage: ByteArray?, nameImage: ByteArray?, source: ScanSource) {
        repository.saveResult(classId, studentId, key, answers, markedImage, nameImage, source = source)
    }
}
