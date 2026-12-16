package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.KIND_BOARD
import dev.jaysonguillen.opticbubbles.data.SubjectSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The faculty home: the pure rules, the reducer and the store against a fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class SubjectsMviTest {
    private fun summary(id: Long, name: String, students: Int = 0, scans: Int = 0, kind: String = "class") = SubjectSummary(id, name, "", students, 0, scans, 0, kind)

    private class FakeSubjects : SubjectsRepository {
        val subjects = MutableStateFlow(listOf<SubjectSummary>())
        val students = MutableStateFlow(0)
        var reads = 0
        override fun subjectSummaries() = subjects.also { reads++ }
        override fun distinctStudentCount() = students
    }

    private class FakeHome : HomeAnalyticsRepository {
        val classes = MutableStateFlow(listOf<HomeClassData>())
        override fun classes() = classes
    }

    @Test
    fun boardExamsAreCountedApartFromTheSubjects() {
        val overview = subjectsOverviewOf(listOf(summary(1, "Math"), summary(2, "Board", kind = KIND_BOARD)), 7)
        assertEquals(listOf("Math"), overview.subjects.map { it.name })
        assertEquals(1, overview.boardExamCount)
        assertEquals(7, overview.studentCount)
    }

    @Test
    fun theStoreWatchesOnceAndFollowsChanges() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeSubjects()
        val home = FakeHome()
        val store = SubjectsStore(ObserveSubjectsOverview(fake), ObserveHomeAnalytics(home), backgroundScope)
        assertNull(store.state.value.overview)
        store.onIntent(SubjectsIntent.Start)
        store.onIntent(SubjectsIntent.Start)
        assertEquals(1, fake.reads, "shown again, it is not read again")
        fake.subjects.value = listOf(summary(1, "Math", students = 4))
        fake.students.value = 4
        assertEquals(listOf("Math"), store.state.value.subjects?.map { it.name })
        assertEquals(4, store.state.value.overview?.studentCount)
    }

    @Test
    fun pickingASubjectThenAClassNarrowsTheFilterAndPickingASubjectAgainClearsTheClass() = runTest(UnconfinedTestDispatcher()) {
        val store = SubjectsStore(ObserveSubjectsOverview(FakeSubjects()), ObserveHomeAnalytics(FakeHome()), backgroundScope)
        assertEquals(HomeFilter(), store.state.value.filter)
        store.onIntent(SubjectsIntent.PickSubject(1))
        store.onIntent(SubjectsIntent.PickClass(10))
        assertEquals(HomeFilter(subjectId = 1, classId = 10), store.state.value.filter)
        store.onIntent(SubjectsIntent.PickExam(HomeExamChoice.One(5)))
        assertEquals(HomeFilter(subjectId = 1, classId = 10, exam = HomeExamChoice.One(5)), store.state.value.filter)
        store.onIntent(SubjectsIntent.PickSubject(2))
        assertEquals(HomeFilter(subjectId = 2), store.state.value.filter, "a new subject starts again at the latest exam")
        store.onIntent(SubjectsIntent.PickSubject(null))
        assertEquals(HomeFilter(), store.state.value.filter)
    }
}
