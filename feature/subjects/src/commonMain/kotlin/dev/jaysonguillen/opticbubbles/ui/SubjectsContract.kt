package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// MVI for the faculty home: the overview, the analytics and the chips that narrow them.

data class SubjectsState(
    /** Null until the subjects have been read. */
    val overview: SubjectsOverview? = null,
    /** How the teacher's classes are doing; empty until the scores have been read. */
    val analytics: HomeAnalytics = HomeAnalytics(),
    /** Which classes the pass and fail figures are about. */
    val filter: HomeFilter = HomeFilter(),
) {
    val subjects: List<SubjectSummary>? get() = overview?.subjects
}

sealed interface SubjectsIntent {
    data object Start : SubjectsIntent
    /** A subject chip (null = all); the class choice is cleared. */
    data class PickSubject(val subjectId: Long?) : SubjectsIntent
    /** A class chip within the chosen subject (null = every class of it). */
    data class PickClass(val classId: Long?) : SubjectsIntent
    /** The latest exam, every exam together or one exam of the chosen subject. */
    data class PickExam(val choice: HomeExamChoice) : SubjectsIntent
}

sealed interface SubjectsResult {
    data class Loaded(val overview: SubjectsOverview) : SubjectsResult
    data class AnalyticsLoaded(val analytics: HomeAnalytics) : SubjectsResult
    data class FilterChosen(val filter: HomeFilter) : SubjectsResult
}

fun reduceSubjects(state: SubjectsState, result: SubjectsResult): SubjectsState = when (result) {
    is SubjectsResult.Loaded -> state.copy(overview = result.overview)
    is SubjectsResult.AnalyticsLoaded -> state.copy(analytics = result.analytics)
    is SubjectsResult.FilterChosen -> state.copy(filter = result.filter)
}

class SubjectsStore(
    private val observeOverview: ObserveSubjectsOverview,
    private val observeAnalytics: ObserveHomeAnalytics,
    scope: CoroutineScope,
) : MviStore<SubjectsState, SubjectsIntent, SubjectsResult, Nothing>(SubjectsState(), scope) {
    private var observing: Job? = null
    private var observingAnalytics: Job? = null

    override fun reduce(state: SubjectsState, result: SubjectsResult) = reduceSubjects(state, result)

    override fun onIntent(intent: SubjectsIntent) {
        when (intent) {
            // Shown again after another screen was on top: the counts are already being watched, so nothing is blanked or reloaded.
            SubjectsIntent.Start -> {
                if (observing == null) observing = scope.launch { observeOverview().collect { overview -> dispatch(SubjectsResult.Loaded(overview)) } }
                if (observingAnalytics == null) observingAnalytics = scope.launch { observeAnalytics().collect { analytics -> dispatch(SubjectsResult.AnalyticsLoaded(analytics)) } }
            }
            is SubjectsIntent.PickSubject -> dispatch(SubjectsResult.FilterChosen(HomeFilter(subjectId = intent.subjectId)))
            is SubjectsIntent.PickExam -> dispatch(SubjectsResult.FilterChosen(state.value.filter.copy(exam = intent.choice)))
            is SubjectsIntent.PickClass -> dispatch(SubjectsResult.FilterChosen(state.value.filter.copy(classId = intent.classId)))
        }
    }
}
