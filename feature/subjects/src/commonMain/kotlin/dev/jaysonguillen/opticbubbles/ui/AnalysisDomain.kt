package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.ExamAnalysis
import dev.jaysonguillen.opticbubbles.data.ItemAnalysis
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.ScanResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

// Item analysis: how a class (or a whole subject) did on one exam.

/** The passing mark of the exam, from its answer key, the subject or the app; [appMark] is used until the key is read. */
fun analysisPassingMark(key: AnswerKey?, appMark: Int): Int = key?.effectivePassingMark ?: appMark

fun analysisMarkNote(key: AnswerKey?): String = key?.passingMarkSource?.note ?: "the app default"

/** Null until the key is read. */
fun analysisOf(key: AnswerKey?, results: List<ScanResult>, appMark: Int): ExamAnalysis? = key?.let { ItemAnalysis.build(it, results, analysisPassingMark(it, appMark)) }

interface AnalysisRepository {
    suspend fun key(keyId: Long): AnswerKey?
    fun resultsOfClass(classId: Long): Flow<List<ScanResult>>
    fun resultsOfSubject(subjectId: Long): Flow<List<ScanResult>>
}

class LoadAnalysisKey(private val repository: AnalysisRepository) {
    suspend operator fun invoke(keyId: Long): SchoolOutcome<AnswerKey?> = subjectsOutcomeOf { repository.key(keyId) }
}

/** [classId] narrows to one class; null reads every class of the subject together. */
class ObserveAnalysisResults(private val repository: AnalysisRepository) {
    operator fun invoke(subjectId: Long, classId: Long?): Flow<List<ScanResult>> =
        if (classId != null) repository.resultsOfClass(classId) else repository.resultsOfSubject(subjectId)
}

/** The analysis repository over the device's database. */
class AnalysisLocalRepository(private val repository: Repository) : AnalysisRepository {
    override suspend fun key(keyId: Long): AnswerKey? = repository.key(keyId).first()
    override fun resultsOfClass(classId: Long) = repository.results(classId)
    override fun resultsOfSubject(subjectId: Long) = repository.resultsOfSubject(subjectId)
}
