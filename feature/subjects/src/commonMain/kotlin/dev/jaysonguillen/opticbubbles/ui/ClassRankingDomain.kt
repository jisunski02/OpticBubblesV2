package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.Repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// Domain of the class ranking screen: one class's scores, worked out into its ranking, its average and its latest exams with the same rules the home uses.

interface ClassRankingRepository {
    fun classData(subjectId: Long, subjectName: String, classId: Long, className: String): Flow<HomeClassData>
}

class ObserveClassRanking(private val repository: ClassRankingRepository) {
    operator fun invoke(subjectId: Long, subjectName: String, classId: Long, className: String): Flow<HomeClassData> = repository.classData(subjectId, subjectName, classId, className)
}

class ClassRankingLocalRepository(private val repository: Repository) : ClassRankingRepository {
    override fun classData(subjectId: Long, subjectName: String, classId: Long, className: String): Flow<HomeClassData> =
        combine(repository.students(classId), repository.results(classId)) { students, results -> HomeClassData(subjectId, subjectName, classId, className, students.size, results) }
}

/** A file name for one class's ranking: "Science-7-Tulip-ranking.csv". */
fun classRankingFileName(subjectName: String, className: String): String {
    fun clean(text: String) = text.trim().replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
    return listOf(clean(subjectName), clean(className)).filter { it.isNotEmpty() }.joinToString("-") + "-ranking.csv"
}
