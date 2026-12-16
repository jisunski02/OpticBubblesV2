package dev.jaysonguillen.opticbubbles.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the class ranking screen.

data class ClassRankingState(
    val data: HomeClassData? = null,
    val size: HomeRankingSize = HomeRankingSize.Top10,
) {
    private val analytics: HomeAnalytics? get() = data?.let { homeAnalyticsOf(listOf(it)) }
    val ranking: HomeClassRanking? get() = analytics?.rankings?.firstOrNull()
    val summary: HomeClassSummary? get() = analytics?.classSummaries?.firstOrNull()
    val recentExams: List<HomeExamRow> get() = analytics?.recentExams.orEmpty()
}

sealed interface ClassRankingIntent {
    data object Start : ClassRankingIntent
    data class PickSize(val size: HomeRankingSize) : ClassRankingIntent
}

sealed interface ClassRankingResult {
    data class Loaded(val data: HomeClassData) : ClassRankingResult
    data class SizeChosen(val size: HomeRankingSize) : ClassRankingResult
}

fun reduceClassRanking(state: ClassRankingState, result: ClassRankingResult): ClassRankingState = when (result) {
    is ClassRankingResult.Loaded -> state.copy(data = result.data)
    is ClassRankingResult.SizeChosen -> state.copy(size = result.size)
}

class ClassRankingStore(
    private val subjectId: Long, private val subjectName: String, private val classId: Long, private val className: String,
    initialSize: HomeRankingSize,
    private val observe: ObserveClassRanking,
    scope: CoroutineScope,
) : MviStore<ClassRankingState, ClassRankingIntent, ClassRankingResult, Nothing>(ClassRankingState(size = initialSize), scope) {
    private var observing: Job? = null

    override fun reduce(state: ClassRankingState, result: ClassRankingResult) = reduceClassRanking(state, result)

    override fun onIntent(intent: ClassRankingIntent) {
        when (intent) {
            ClassRankingIntent.Start -> if (observing == null) observing = scope.launch { observe(subjectId, subjectName, classId, className).collect { dispatch(ClassRankingResult.Loaded(it)) } }
            is ClassRankingIntent.PickSize -> dispatch(ClassRankingResult.SizeChosen(intent.size))
        }
    }
}
